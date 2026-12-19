import math
import logging
from typing import Optional, Tuple, List, Dict, Any
from uuid import UUID
from datetime import datetime, timezone
import shapely.wkb
import shapely.wkt
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import select, func, text
from app.config import settings
from app.models.schema import Hazard, HazardReport, RoadEvent, NearMissCluster
from app.services.scoring_engine import is_hazard_verified

logger = logging.getLogger(__name__)


def extract_geometry_coordinates(geom: Any) -> Optional[Tuple[float, float]]:
    """
    Extracts (latitude, longitude) from WKBElement, GeoAlchemy2 geometry, or WKT string.
    Returns (lat, lon) or None.
    """
    if geom is None:
        return None
    try:
        if hasattr(geom, "data"):
            data = geom.data
            if isinstance(data, str):
                pt = shapely.wkb.loads(bytes.fromhex(data))
            else:
                pt = shapely.wkb.loads(bytes(data))
            return (float(pt.y), float(pt.x))
        if isinstance(geom, str) and "POINT" in geom.upper():
            clean = geom.split(";")[-1] if ";" in geom else geom
            pt = shapely.wkt.loads(clean)
            return (float(pt.y), float(pt.x))
    except Exception as e:
        logger.debug(f"Direct geometry parsing fallback: {e}")
    return None

# Haversine distance in metres between two (lat, lon) coordinates
def haversine_distance_m(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    R = 6371000.0  # Earth radius in metres
    phi1 = math.radians(lat1)
    phi2 = math.radians(lat2)
    delta_phi = math.radians(lat2 - lat1)
    delta_lambda = math.radians(lon2 - lon1)

    a = (math.sin(delta_phi / 2.0) ** 2 +
         math.cos(phi1) * math.cos(phi2) * (math.sin(delta_lambda / 2.0) ** 2))
    c = 2.0 * math.atan2(math.sqrt(a), math.sqrt(1.0 - a))
    return R * c


def bearing_difference_degrees(b1: Optional[float], b2: Optional[float]) -> float:
    if b1 is None or b2 is None:
        return 0.0
    diff = abs(b1 - b2) % 360.0
    return 360.0 - diff if diff > 180.0 else diff


async def associate_or_create_hazard(
    session: AsyncSession,
    event: RoadEvent,
    radius_m: Optional[float] = None,
    max_bearing_diff: Optional[float] = None
) -> Tuple[Hazard, bool]:
    """
    Associates an incoming physical-hazard event with an existing hazard within radius_m
    and compatible bearing, or creates a new hazard.
    Returns: (hazard, is_new)
    """
    effective_radius = radius_m if radius_m is not None else settings.CLUSTERING_RADIUS_M
    effective_max_bearing = max_bearing_diff if max_bearing_diff is not None else settings.CLUSTERING_MAX_BEARING_DIFF_DEG

    # Query candidate active hazards of the same type
    # Active statuses: NEW, UNVERIFIED, VERIFIED
    query = select(Hazard).where(
        Hazard.type == event.event_type,
        Hazard.status.in_(["NEW", "UNVERIFIED", "VERIFIED"])
    )
    result = await session.execute(query)
    candidates: List[Hazard] = list(result.scalars().all())

    # Extract event coordinates in memory or via SQL fallback
    event_coords = extract_geometry_coordinates(event.geom)
    if event_coords is not None:
        event_lat, event_lon = event_coords
    else:
        try:
            coord_query = select(
                func.ST_Y(event.geom.cast(text("geometry"))).label("lat"),
                func.ST_X(event.geom.cast(text("geometry"))).label("lon")
            )
            coord_res = await session.execute(coord_query)
            coord_row = coord_res.first()
            event_lat = float(coord_row.lat) if coord_row and coord_row.lat is not None else 0.0
            event_lon = float(coord_row.lon) if coord_row and coord_row.lon is not None else 0.0
        except Exception:
            event_lat, event_lon = 0.0, 0.0

    best_hazard: Optional[Hazard] = None
    min_dist = float("inf")

    for h in candidates:
        h_coords = extract_geometry_coordinates(h.geom)
        if h_coords is not None:
            h_lat, h_lon = h_coords
        else:
            try:
                h_coord_query = select(
                    func.ST_Y(h.geom.cast(text("geometry"))).label("lat"),
                    func.ST_X(h.geom.cast(text("geometry"))).label("lon")
                )
                h_coord_res = await session.execute(h_coord_query)
                h_row = h_coord_res.first()
                if not h_row or h_row.lat is None:
                    continue
                h_lat, h_lon = float(h_row.lat), float(h_row.lon)
            except Exception:
                continue

        dist = haversine_distance_m(event_lat, event_lon, h_lat, h_lon)
        if dist <= effective_radius:
            b_diff = bearing_difference_degrees(event.bearing, h.bearing)
            if b_diff <= effective_max_bearing:
                if dist < min_dist:
                    min_dist = dist
                    best_hazard = h

    is_new = False
    if best_hazard is None:
        # Create a new Hazard
        is_new = True
        status = "VERIFIED" if is_hazard_verified(event.confidence) else "NEW"
        best_hazard = Hazard(
            type=event.event_type,
            geom=event.geom,
            status=status,
            first_seen=event.timestamp,
            last_seen=event.timestamp,
            report_count=1,
            device_count=1 if event.device_id else 0,
            trip_count=1 if event.trip_id else 0,
            average_confidence=event.confidence,
            gps_uncertainty_m=event.gps_accuracy_m,
            bearing=event.bearing
        )
        session.add(best_hazard)
        await session.flush()
        logger.info(f"Created new hazard {best_hazard.hazard_id} for event {event.event_id}")
    else:
        # Update existing hazard
        old_count = best_hazard.report_count
        new_count = old_count + 1
        best_hazard.report_count = new_count
        best_hazard.last_seen = max(best_hazard.last_seen, event.timestamp)

        # Update running average confidence
        best_hazard.average_confidence = (
            (best_hazard.average_confidence * old_count + event.confidence) / new_count
        )

        # Update gps uncertainty
        if event.gps_accuracy_m is not None:
            curr_unc = best_hazard.gps_uncertainty_m or event.gps_accuracy_m
            best_hazard.gps_uncertainty_m = (curr_unc * old_count + event.gps_accuracy_m) / new_count

        # Check verification status
        if is_hazard_verified(best_hazard.average_confidence):
            if best_hazard.status in ["NEW", "UNVERIFIED"]:
                best_hazard.status = "VERIFIED"
        elif new_count >= 3 and best_hazard.status == "NEW":
            best_hazard.status = "UNVERIFIED"

        await session.flush()
        logger.info(f"Associated event {event.event_id} with hazard {best_hazard.hazard_id} (count={new_count}, status={best_hazard.status})")

    # Link event to hazard in hazard_reports
    report = HazardReport(
        hazard_id=best_hazard.hazard_id,
        event_id=event.event_id,
        report_order=best_hazard.report_count
    )
    session.add(report)
    await session.flush()

    return best_hazard, is_new
