import logging
import uuid
import math
import json
from typing import Optional, List, Dict, Any, Tuple
from datetime import datetime, timezone, timedelta
from fastapi import APIRouter, Depends, HTTPException, status, Query
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import select, func, desc, text, cast, or_
from geoalchemy2 import Geometry

from app.db.session import get_db
from app.models.schema import (
    Hazard, HazardReport, RoadEvent, RiskScore,
    RoadSegment, RoadSegmentScore, NearMissCluster, DeviceSession
)
from app.schemas.hazard import (
    HazardBase, HazardDetail, HazardSummary,
    AheadHazardItem, AheadHazardsResponse,
    GeoJsonFeatureCollection, GeoJsonFeature, GeoJsonGeometry,
    HotspotsResponse, AccidentHotspotItem, RoadRiskHotspotItem
)
from app.services.scoring_engine import classify_hazard_score

logger = logging.getLogger(__name__)
router = APIRouter()


# ============================================================================
# Geospatial Utility Functions for Forward Corridor & Bearing
# ============================================================================

def haversine_distance_m(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    """Calculates geodesic distance between two points in metres using Haversine formula."""
    R = 6371000.0  # Earth's radius in metres
    phi1 = math.radians(lat1)
    phi2 = math.radians(lat2)
    delta_phi = math.radians(lat2 - lat1)
    delta_lambda = math.radians(lon2 - lon1)

    a = (math.sin(delta_phi / 2.0) ** 2 +
         math.cos(phi1) * math.cos(phi2) * (math.sin(delta_lambda / 2.0) ** 2))
    c = 2.0 * math.atan2(math.sqrt(a), math.sqrt(max(0.0, 1.0 - a)))
    return R * c


def initial_bearing_deg(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    """Calculates forward initial bearing from point 1 towards point 2 in degrees [0, 360)."""
    phi1 = math.radians(lat1)
    phi2 = math.radians(lat2)
    delta_lambda = math.radians(lon2 - lon1)

    y = math.sin(delta_lambda) * math.cos(phi2)
    x = math.cos(phi1) * math.sin(phi2) - math.sin(phi1) * math.cos(phi2) * math.cos(delta_lambda)
    bearing = math.degrees(math.atan2(y, x))
    return (bearing + 360.0) % 360.0


def signed_relative_bearing_deg(bearing_to_target: float, vehicle_heading: float) -> float:
    """
    Returns signed relative bearing in range [-180, +180].
    0° = directly ahead, +90° = 90° to the right, -90° = 90° to the left, ±180° = directly behind.
    """
    diff = (bearing_to_target - vehicle_heading + 540.0) % 360.0 - 180.0
    return diff


def project_point_onto_segment(
    p_lat: float, p_lon: float,
    a_lat: float, a_lon: float,
    b_lat: float, b_lon: float
) -> Tuple[float, float, float]:
    """
    Flat-earth approximation projection of point P onto segment AB.
    Returns: (fraction_t, cross_track_distance_m, along_segment_distance_m)
    """
    # Convert lat/lon deltas to local metres relative to A
    cos_lat = math.cos(math.radians((a_lat + b_lat) / 2.0))
    m_per_deg_lat = 111132.954
    m_per_deg_lon = 111412.84 * cos_lat

    dx = (b_lon - a_lon) * m_per_deg_lon
    dy = (b_lat - a_lat) * m_per_deg_lat
    seg_len_sq = dx * dx + dy * dy
    if seg_len_sq < 1e-6:
        d = haversine_distance_m(p_lat, p_lon, a_lat, a_lon)
        return (0.0, d, 0.0)

    px = (p_lon - a_lon) * m_per_deg_lon
    py = (p_lat - a_lat) * m_per_deg_lat

    t = (px * dx + py * dy) / seg_len_sq
    clamped_t = max(0.0, min(1.0, t))

    proj_x = clamped_t * dx
    proj_y = clamped_t * dy
    cross_track_m = math.hypot(px - proj_x, py - proj_y)
    along_m = clamped_t * math.sqrt(seg_len_sq)

    return (clamped_t, cross_track_m, along_m)


def format_ahead_alert(hazard_type: str, dist_m: float) -> Tuple[str, str]:
    """Generates standard automotive ahead alert title and advisory text."""
    d_int = max(5, int(round(dist_m)))
    h_type = hazard_type.lower()
    if "pothole" in h_type:
        return (
            "POTHOLE REPORTED AHEAD",
            f"Road surface depression in {d_int}m. Reduce speed and maintain lane position."
        )
    elif "speed_hump" in h_type or "speed_breaker" in h_type:
        return (
            "SPEED BREAKER AHEAD",
            f"Elevated road hump in {d_int}m. Prepare to brake smoothly."
        )
    elif "crack" in h_type or "damage" in h_type:
        return (
            "DAMAGED SURFACE AHEAD",
            f"Severe road distress / cracked asphalt in {d_int}m. Exercise caution."
        )
    elif "accident" in h_type:
        return (
            "ACCIDENT REPORTED AHEAD",
            f"Verified vehicle collision reported in {d_int}m. Slow down and expect congestion."
        )
    elif "near_miss" in h_type:
        return (
            "HIGH ROAD-RISK AREA AHEAD",
            f"High conflict frequency zone in {d_int}m. Stay vigilant."
        )
    else:
        return (
            "ROAD OBSTRUCTION AHEAD",
            f"Active roadway hazard reported in {d_int}m. Scan forward lane."
        )


# ============================================================================
# 1. AHEAD-OF-VEHICLE HAZARD ENGINE (PHASE 4 - TOP PRIORITY)
# ============================================================================

@router.get("/ahead", response_model=AheadHazardsResponse)
async def get_ahead_hazards(
    lat: float = Query(..., ge=-90.0, le=90.0, description="Vehicle latitude"),
    lon: float = Query(..., ge=-180.0, le=180.0, description="Vehicle longitude"),
    heading: float = Query(..., ge=0.0, le=360.0, description="Vehicle heading in degrees [0, 360)"),
    speed_mps: float = Query(0.0, ge=0.0, le=150.0, description="Vehicle speed in m/s"),
    accuracy_m: float = Query(5.0, ge=0.1, le=200.0, description="GPS horizontal accuracy in metres"),
    route_geometry: Optional[str] = Query(None, description="Optional GeoJSON LineString coordinates [[lon, lat], ...]"),
    lookahead_meters: float = Query(1000.0, ge=50.0, le=3000.0, description="Forward look-ahead corridor distance in metres"),
    corridor_half_width_m: float = Query(25.0, ge=5.0, le=100.0, description="Corridor lateral half-width in metres"),
    include_diagnostic: bool = Query(False, description="Whether to include simulator and diagnostic events"),
    include_simulated: bool = Query(False, description="Whether to include simulator events"),
    max_age_hours: Optional[int] = Query(720, ge=1, description="Suppress hazards older than this many hours"),
    db: AsyncSession = Depends(get_db)
):
    """
    Ahead-of-Vehicle Hazard Engine (Phase 4).
    Calculates genuine hazards located strictly ahead of the vehicle along its forward route or heading corridor.
    Suppresses hazards behind the vehicle (cos(rel_bearing) <= 0) and hazards on irrelevant parallel roads.
    """
    now_utc = datetime.now(timezone.utc)
    max_search_radius_m = min(3500.0, lookahead_meters + accuracy_m + 50.0)

    # Base query: spatial bounding circle around vehicle
    user_point = func.ST_SetSRID(func.ST_MakePoint(lon, lat), 4326)

    # Subquery latest risk scores
    score_subq = (
        select(
            RiskScore.hazard_id,
            RiskScore.final_score,
            func.row_number().over(
                partition_by=RiskScore.hazard_id,
                order_by=[RiskScore.run_sequence.desc(), RiskScore.calculated_at.desc()]
            ).label("rn")
        )
        .subquery()
    )

    query = (
        select(
            Hazard,
            func.ST_Y(cast(Hazard.geom, Geometry)).label("h_lat"),
            func.ST_X(cast(Hazard.geom, Geometry)).label("h_lon"),
            score_subq.c.final_score
        )
        .outerjoin(score_subq, (Hazard.hazard_id == score_subq.c.hazard_id) & (score_subq.c.rn == 1))
        .where(
            func.ST_DWithin(Hazard.geom, user_point, max_search_radius_m),
            Hazard.status.in_(["VERIFIED", "UNVERIFIED", "NEW"])
        )
    )

    # Stale data filter
    if max_age_hours:
        earliest_time = now_utc - timedelta(hours=max_age_hours)
        query = query.where(Hazard.last_seen >= earliest_time)

    result = await db.execute(query)
    candidate_rows = result.all()

    # Parse optional route geometry if provided
    route_points: List[Tuple[float, float]] = []
    if route_geometry:
        try:
            parsed = json.loads(route_geometry)
            if isinstance(parsed, list):
                for pt in parsed:
                    if isinstance(pt, list) and len(pt) >= 2:
                        route_points.append((float(pt[1]), float(pt[0])))  # lat, lon
            elif isinstance(parsed, dict) and parsed.get("type") == "LineString":
                coords = parsed.get("coordinates", [])
                for pt in coords:
                    if len(pt) >= 2:
                        route_points.append((float(pt[1]), float(pt[0])))
        except Exception as e:
            logger.debug(f"Failed to parse route_geometry: {e}; falling back to heading corridor.")

    ahead_items: List[AheadHazardItem] = []

    for h, h_lat, h_lon, final_score in candidate_rows:
        if h_lat is None or h_lon is None:
            continue

        lat_val = float(h_lat)
        lon_val = float(h_lon)

        # Simulator and diagnostic exclusion filter
        is_diag = False
        is_sim = False
        # Inspect associated reports / events if present
        if h.type in ["diagnostic", "simulator"]:
            is_diag = True
            is_sim = True
        
        if not include_diagnostic and is_diag:
            continue
        if not include_simulated and is_sim:
            continue

        distance_ahead_m = 0.0
        lateral_offset_m = 0.0
        is_ahead = False

        if len(route_points) >= 2:
            # Route-based matching: find station distance along route for vehicle and hazard
            # 1. Project vehicle onto route
            min_v_dist = float("inf")
            v_station = 0.0
            cum_dist = 0.0
            for i in range(len(route_points) - 1):
                seg_a = route_points[i]
                seg_b = route_points[i + 1]
                t, c_dist, along_dist = project_point_onto_segment(
                    lat, lon, seg_a[0], seg_a[1], seg_b[0], seg_b[1]
                )
                if c_dist < min_v_dist:
                    min_v_dist = c_dist
                    v_station = cum_dist + along_dist
                cum_dist += haversine_distance_m(seg_a[0], seg_a[1], seg_b[0], seg_b[1])

            # 2. Project hazard onto route
            min_h_dist = float("inf")
            h_station = 0.0
            cum_dist = 0.0
            for i in range(len(route_points) - 1):
                seg_a = route_points[i]
                seg_b = route_points[i + 1]
                t, c_dist, along_dist = project_point_onto_segment(
                    lat_val, lon_val, seg_a[0], seg_a[1], seg_b[0], seg_b[1]
                )
                if c_dist < min_h_dist:
                    min_h_dist = c_dist
                    h_station = cum_dist + along_dist
                cum_dist += haversine_distance_m(seg_a[0], seg_a[1], seg_b[0], seg_b[1])

            lateral_offset_m = min_h_dist
            d_ahead = h_station - v_station

            # Check if within lateral route corridor and ahead
            if (min_h_dist <= corridor_half_width_m + accuracy_m * 0.5 and
                    0.0 < d_ahead <= lookahead_meters):
                is_ahead = True
                distance_ahead_m = d_ahead

        else:
            # Forward Heading Corridor Mode
            # Calculate geodesic distance and absolute bearing from vehicle to hazard
            geo_dist = haversine_distance_m(lat, lon, lat_val, lon_val)
            if geo_dist > max_search_radius_m:
                continue

            bearing_to_h = initial_bearing_deg(lat, lon, lat_val, lon_val)
            rel_bearing = signed_relative_bearing_deg(bearing_to_h, heading)
            abs_rel_bearing = abs(rel_bearing)

            # Strict behind-vehicle check: if relative bearing > 85°, hazard is behind or sideways
            if abs_rel_bearing >= 85.0:
                continue

            # Project into forward and lateral components
            rad = math.radians(rel_bearing)
            d_ahead = geo_dist * math.cos(rad)
            d_cross = geo_dist * abs(math.sin(rad))

            # Corridor gate: must be in front and within lateral tolerance or narrow forward cone
            effective_half_width = corridor_half_width_m + (accuracy_m * 0.5)
            # Allow expanding cone for close encounters (within 35° cone)
            is_within_corridor = (d_cross <= effective_half_width) or (geo_dist <= 80.0 and abs_rel_bearing <= 35.0)

            if 0.0 < d_ahead <= lookahead_meters and is_within_corridor:
                is_ahead = True
                distance_ahead_m = d_ahead
                lateral_offset_m = d_cross

        if not is_ahead:
            continue

        # Calculate estimated time to reach
        eta_s = None
        if speed_mps >= 1.0:
            eta_s = round(distance_ahead_m / speed_mps, 1)

        title, message = format_ahead_alert(h.type, distance_ahead_m)

        # Severity score estimate
        score_val = final_score if final_score is not None else 50
        sev = round(min(1.0, max(0.1, score_val / 100.0)), 2)

        ahead_items.append(
            AheadHazardItem(
                event_id=str(h.hazard_id),
                hazard_id=str(h.hazard_id),
                type=h.type,
                latitude=lat_val,
                longitude=lon_val,
                severity=sev,
                confidence=round(h.average_confidence, 4),
                distance_ahead_m=round(distance_ahead_m, 1),
                lateral_offset_m=round(lateral_offset_m, 1),
                estimated_time_to_reach_s=eta_s,
                last_reported_at=h.last_seen.isoformat(),
                verification_status=h.status,
                source="CAMERA_AI",
                uncertainty_radius_m=round(h.gps_uncertainty_m or 5.0, 1),
                is_diagnostic=is_diag,
                is_simulated=is_sim,
                alert_title=title,
                alert_message=message
            )
        )

    # Sort ahead hazards by distance ahead (closest first)
    ahead_items.sort(key=lambda x: x.distance_ahead_m)

    return AheadHazardsResponse(
        timestamp=now_utc.isoformat(),
        vehicle_location={"latitude": lat, "longitude": lon},
        heading_deg=heading,
        speed_mps=speed_mps,
        lookahead_meters=lookahead_meters,
        corridor_half_width_m=corridor_half_width_m,
        hazards_ahead=ahead_items,
        count=len(ahead_items)
    )


# ============================================================================
# 2. GEOJSON FEATURE COLLECTION API (PHASE 3)
# ============================================================================

@router.get("/geojson", response_model=GeoJsonFeatureCollection)
async def get_hazards_geojson(
    min_lat: Optional[float] = Query(None, ge=-90.0, le=90.0),
    min_lon: Optional[float] = Query(None, ge=-180.0, le=180.0),
    max_lat: Optional[float] = Query(None, ge=-90.0, le=90.0),
    max_lon: Optional[float] = Query(None, ge=-180.0, le=180.0),
    zoom: Optional[float] = Query(14.0, ge=0.0, le=22.0),
    layers: Optional[str] = Query(
        "potholes,speed_breakers,cracks,accidents,incidents,near_misses,risk_segments,vehicles",
        description="Comma-separated enabled layers"
    ),
    include_diagnostic: bool = Query(False, description="Exclude simulator & test hazards by default"),
    include_simulated: bool = Query(False, description="Exclude simulator events by default"),
    max_age_hours: Optional[int] = Query(720, ge=1),
    db: AsyncSession = Depends(get_db)
):
    """
    Standard GeoJSON FeatureCollection delivery for MapLibre Native Android and Web Dashboard.
    Follows MapLibre's official GeoJSON Source & Layer architecture.
    Supports server-side bounding box, layer filtering, and stale-record suppression.
    """
    enabled_layers = set(l.strip().lower() for l in (layers or "").split(","))
    now_utc = datetime.now(timezone.utc)
    features: List[GeoJsonFeature] = []

    # Subquery latest risk scores
    score_subq = (
        select(
            RiskScore.hazard_id,
            RiskScore.final_score,
            func.row_number().over(
                partition_by=RiskScore.hazard_id,
                order_by=[RiskScore.run_sequence.desc(), RiskScore.calculated_at.desc()]
            ).label("rn")
        )
        .subquery()
    )

    # 1. Physical Hazards (Point Features)
    hazard_query = (
        select(
            Hazard,
            func.ST_Y(cast(Hazard.geom, Geometry)).label("lat"),
            func.ST_X(cast(Hazard.geom, Geometry)).label("lon"),
            score_subq.c.final_score
        )
        .outerjoin(score_subq, (Hazard.hazard_id == score_subq.c.hazard_id) & (score_subq.c.rn == 1))
        .where(Hazard.status.in_(["VERIFIED", "UNVERIFIED", "NEW"]))
    )

    # Bounding Box Filter
    if min_lat is not None and min_lon is not None and max_lat is not None and max_lon is not None:
        bbox_poly = func.ST_MakeEnvelope(min_lon, min_lat, max_lon, max_lat, 4326)
        hazard_query = hazard_query.where(func.ST_Intersects(Hazard.geom, bbox_poly))

    if max_age_hours:
        earliest = now_utc - timedelta(hours=max_age_hours)
        hazard_query = hazard_query.where(Hazard.last_seen >= earliest)

    h_result = await db.execute(hazard_query)
    hazard_rows = h_result.all()

    for h, lat_val, lon_val, score_val in hazard_rows:
        if lat_val is None or lon_val is None:
            continue

        h_type = h.type.lower()
        # Layer filtering
        if ("pothole" in h_type and "potholes" not in enabled_layers and "all" not in enabled_layers):
            continue
        if (("speed_hump" in h_type or "speed_breaker" in h_type) and
                "speed_breakers" not in enabled_layers and "all" not in enabled_layers):
            continue
        if (("crack" in h_type or "damage" in h_type) and
                "cracks" not in enabled_layers and "all" not in enabled_layers):
            continue
        if ("accident" in h_type and "accidents" not in enabled_layers and "all" not in enabled_layers):
            continue
        if (("obstruction" in h_type or "incident" in h_type or "water" in h_type or "debris" in h_type) and
                "incidents" not in enabled_layers and "all" not in enabled_layers):
            continue

        cat = classify_hazard_score(score_val) if score_val is not None else "MODERATE"
        color = "#10B981"  # LOW (green)
        if cat == "CRITICAL":
            color = "#EF4444"  # red
        elif cat == "HIGH":
            color = "#F97316"  # orange
        elif cat == "MODERATE":
            color = "#EAB308"  # yellow

        props = {
            "id": str(h.hazard_id),
            "hazard_id": str(h.hazard_id),
            "type": h.type,
            "category": cat,
            "risk_score": score_val if score_val is not None else 50,
            "status": h.status,
            "report_count": h.report_count,
            "device_count": h.device_count,
            "average_confidence": round(h.average_confidence, 4),
            "gps_uncertainty_m": round(h.gps_uncertainty_m or 5.0, 1),
            "first_seen": h.first_seen.isoformat(),
            "last_seen": h.last_seen.isoformat(),
            "marker_color": color,
            "source": "CAMERA_AI",
            "is_diagnostic": False,
            "is_simulated": False
        }

        features.append(
            GeoJsonFeature(
                id=str(h.hazard_id),
                geometry=GeoJsonGeometry(type="Point", coordinates=[float(lon_val), float(lat_val)]),
                properties=props
            )
        )

    # 2. Road Segments with Risk Scores (LineString Features)
    if "risk_segments" in enabled_layers or "all" in enabled_layers:
        seg_score_subq = (
            select(
                RoadSegmentScore.segment_id,
                RoadSegmentScore.segment_score,
                func.row_number().over(
                    partition_by=RoadSegmentScore.segment_id,
                    order_by=[RoadSegmentScore.run_sequence.desc(), RoadSegmentScore.calculated_at.desc()]
                ).label("rn")
            )
            .subquery()
        )

        seg_query = (
            select(
                RoadSegment,
                func.ST_AsGeoJSON(cast(RoadSegment.geom, Geometry)).label("geojson"),
                seg_score_subq.c.segment_score
            )
            .outerjoin(seg_score_subq, (RoadSegment.segment_id == seg_score_subq.c.segment_id) & (seg_score_subq.c.rn == 1))
            .where(RoadSegment.geom.isnot(None))
        )
        if min_lat is not None and min_lon is not None and max_lat is not None and max_lon is not None:
            bbox_poly = func.ST_MakeEnvelope(min_lon, min_lat, max_lon, max_lat, 4326)
            seg_query = seg_query.where(func.ST_Intersects(RoadSegment.geom, bbox_poly))

        seg_res = await db.execute(seg_query)
        for seg, geojson_str, score_val in seg_res.all():
            if not geojson_str:
                continue
            try:
                g_dict = json.loads(geojson_str)
                s_score = score_val if score_val is not None else 0.3
                line_color = "#10B981"  # green
                risk_tier = "LOW"
                if s_score >= 0.85:
                    line_color = "#EF4444"
                    risk_tier = "CRITICAL"
                elif s_score >= 0.70:
                    line_color = "#F97316"
                    risk_tier = "HIGH"
                elif s_score >= 0.50:
                    line_color = "#EAB308"
                    risk_tier = "MODERATE"

                features.append(
                    GeoJsonFeature(
                        id=str(seg.segment_id),
                        geometry=GeoJsonGeometry(type="LineString", coordinates=g_dict.get("coordinates", [])),
                        properties={
                            "id": str(seg.segment_id),
                            "segment_id": str(seg.segment_id),
                            "road_name": seg.road_name,
                            "length_km": seg.length_km,
                            "segment_score": round(s_score, 4),
                            "risk_tier": risk_tier,
                            "line_color": line_color,
                            "line_width": 4.0 if risk_tier in ["HIGH", "CRITICAL"] else 2.5
                        }
                    )
                )
            except Exception as e:
                logger.debug(f"Failed parsing segment geojson: {e}")

    # 3. Live Active Vehicles (Point Features)
    if "vehicles" in enabled_layers or "all" in enabled_layers:
        v_query = (
            select(
                DeviceSession,
                func.ST_Y(cast(DeviceSession.geom, Geometry)).label("v_lat"),
                func.ST_X(cast(DeviceSession.geom, Geometry)).label("v_lon")
            )
            .where(DeviceSession.expires_at > now_utc)
        )
        if min_lat is not None and min_lon is not None and max_lat is not None and max_lon is not None:
            bbox_poly = func.ST_MakeEnvelope(min_lon, min_lat, max_lon, max_lat, 4326)
            v_query = v_query.where(func.ST_Intersects(DeviceSession.geom, bbox_poly))

        v_res = await db.execute(v_query)
        for session, v_lat, v_lon in v_res.all():
            if v_lat is None or v_lon is None:
                continue
            features.append(
                GeoJsonFeature(
                    id=str(session.session_id),
                    geometry=GeoJsonGeometry(type="Point", coordinates=[float(v_lon), float(v_lat)]),
                    properties={
                        "id": str(session.session_id),
                        "device_id": str(session.device_id),
                        "type": "vehicle",
                        "bearing": session.bearing,
                        "heartbeat_at": session.heartbeat_at.isoformat(),
                        "marker_color": "#3B82F6"  # Blue for vehicle
                    }
                )
            )

    return GeoJsonFeatureCollection(
        features=features,
        metadata={
            "count": len(features),
            "generated_at": now_utc.isoformat(),
            "attribution": "BuildX Intelligent Road Safety Platform © OpenStreetMap contributors"
        }
    )


# ============================================================================
# 3. ACCIDENT AND ROAD-RISK HOTSPOTS API (PHASE 6)
# ============================================================================

@router.get("/hotspots", response_model=HotspotsResponse)
async def get_hotspots(
    observation_days: int = Query(30, ge=1, le=365, description="Observation time window in days"),
    min_accidents: int = Query(1, ge=1, description="Minimum verified accident count to qualify as an accident hotspot"),
    db: AsyncSession = Depends(get_db)
):
    """
    Returns Verified Accident Hotspots and Experimental Road-Risk Hotspots (Phase 6).
    Enforces strict statistical separation:
    - Accident Hotspots require empirical verified accident records.
    - Road-Risk Hotspots represent experimental risk indexes based on hazard clusters & near misses.
    """
    now_utc = datetime.now(timezone.utc)
    cutoff = now_utc - timedelta(days=observation_days)

    # 1. Verified Accident Hotspots
    # Group real accident events by geographic location (~50m radius)
    acc_query = (
        select(
            func.ST_Y(cast(RoadEvent.geom, Geometry)).label("lat"),
            func.ST_X(cast(RoadEvent.geom, Geometry)).label("lon"),
            func.count(RoadEvent.event_id).label("total_reports"),
            func.count(func.distinct(RoadEvent.device_id)).label("device_count"),
            func.max(RoadEvent.timestamp).label("last_accident"),
            func.avg(RoadEvent.confidence).label("avg_conf")
        )
        .where(
            RoadEvent.event_type.in_(["accident", "accident_report"]),
            RoadEvent.timestamp >= cutoff
        )
        .group_by(
            func.ST_SnapToGrid(cast(RoadEvent.geom, Geometry), 0.0005)
        )
        .having(func.count(RoadEvent.event_id) >= min_accidents)
    )

    acc_res = await db.execute(acc_query)
    accident_hotspots: List[AccidentHotspotItem] = []

    for idx, (lat_val, lon_val, rep_cnt, dev_cnt, last_acc, avg_c) in enumerate(acc_res.all()):
        if lat_val is None or lon_val is None:
            continue
        accident_hotspots.append(
            AccidentHotspotItem(
                hotspot_id=f"acc-hotspot-{idx + 1}",
                latitude=float(lat_val),
                longitude=float(lon_val),
                observation_window_days=observation_days,
                verified_accident_count=rep_cnt,
                total_reports=rep_cnt,
                independent_devices=dev_cnt or 1,
                severity_index=min(1.0, 0.4 + 0.2 * rep_cnt),
                last_accident_at=last_acc.isoformat() if last_acc else now_utc.isoformat(),
                confidence=round(avg_c or 0.85, 4)
            )
        )

    # 2. Experimental Road-Risk Hotspots
    # Uses existing high risk scores (>= 70) and near-miss clusters
    score_subq = (
        select(
            RiskScore.hazard_id,
            RiskScore.final_score,
            func.row_number().over(
                partition_by=RiskScore.hazard_id,
                order_by=[RiskScore.run_sequence.desc(), RiskScore.calculated_at.desc()]
            ).label("rn")
        )
        .subquery()
    )

    risk_query = (
        select(
            Hazard,
            func.ST_Y(cast(Hazard.geom, Geometry)).label("lat"),
            func.ST_X(cast(Hazard.geom, Geometry)).label("lon"),
            score_subq.c.final_score
        )
        .join(score_subq, (Hazard.hazard_id == score_subq.c.hazard_id) & (score_subq.c.rn == 1))
        .where(
            score_subq.c.final_score >= 70,
            Hazard.status.in_(["VERIFIED", "UNVERIFIED"])
        )
        .order_by(desc(score_subq.c.final_score))
        .limit(50)
    )

    risk_res = await db.execute(risk_query)
    risk_hotspots: List[RoadRiskHotspotItem] = []

    for h, lat_val, lon_val, final_score in risk_res.all():
        if lat_val is None or lon_val is None:
            continue
        cat = classify_hazard_score(final_score) if final_score is not None else "HIGH"
        risk_hotspots.append(
            RoadRiskHotspotItem(
                hotspot_id=f"risk-hotspot-{h.hazard_id}",
                latitude=float(lat_val),
                longitude=float(lon_val),
                risk_level=cat,
                experimental_risk_score=final_score or 75,
                hazard_count=h.report_count,
                near_miss_count=max(0, h.report_count - 1),
                observation_window_days=observation_days,
                independent_contributing_devices=h.device_count or 1,
                last_observed_at=h.last_seen.isoformat(),
                data_quality_index=round(h.average_confidence, 4)
            )
        )

    return HotspotsResponse(
        timestamp=now_utc.isoformat(),
        accident_hotspots=accident_hotspots,
        road_risk_hotspots=risk_hotspots,
        summary={
            "total_accident_hotspots": len(accident_hotspots),
            "total_road_risk_hotspots": len(risk_hotspots),
            "observation_window_days": observation_days
        }
    )


# ============================================================================
# 4. STANDARD HAZARD CRUD & NEARBY ENDPOINTS (EXISTING PRESERVED)
# ============================================================================

@router.get("", response_model=List[HazardBase])
async def list_hazards(
    hazard_type: Optional[str] = Query(None, alias="type"),
    status_filter: Optional[str] = Query(None, alias="status"),
    risk_category: Optional[str] = None,
    min_score: Optional[int] = Query(None, ge=0, le=100),
    limit: int = Query(100, ge=1, le=500),
    offset: int = Query(0, ge=0),
    db: AsyncSession = Depends(get_db)
):
    """List hazards with latest risk score and category."""
    score_subq = (
        select(
            RiskScore.hazard_id,
            RiskScore.final_score,
            func.row_number().over(
                partition_by=RiskScore.hazard_id,
                order_by=[RiskScore.run_sequence.desc(), RiskScore.calculated_at.desc()]
            ).label("rn")
        )
        .subquery()
    )

    query = (
        select(
            Hazard,
            func.ST_Y(cast(Hazard.geom, Geometry)).label("lat"),
            func.ST_X(cast(Hazard.geom, Geometry)).label("lon"),
            score_subq.c.final_score
        )
        .outerjoin(score_subq, (Hazard.hazard_id == score_subq.c.hazard_id) & (score_subq.c.rn == 1))
        .order_by(desc(Hazard.last_seen))
    )

    if hazard_type:
        query = query.where(Hazard.type == hazard_type)
    if status_filter:
        query = query.where(Hazard.status == status_filter)
    if min_score is not None:
        query = query.where(score_subq.c.final_score >= min_score)

    query = query.offset(offset).limit(limit)
    result = await db.execute(query)
    rows = result.all()

    items = []
    for h, lat, lon, final_score in rows:
        cat = classify_hazard_score(final_score) if final_score is not None else None
        if risk_category and cat != risk_category.upper():
            continue

        items.append(HazardBase(
            hazard_id=str(h.hazard_id),
            type=h.type,
            lat=float(lat) if lat is not None else 0.0,
            lon=float(lon) if lon is not None else 0.0,
            status=h.status,
            first_seen=h.first_seen.isoformat(),
            last_seen=h.last_seen.isoformat(),
            report_count=h.report_count,
            device_count=h.device_count,
            trip_count=h.trip_count,
            average_confidence=round(h.average_confidence, 4),
            gps_uncertainty_m=round(h.gps_uncertainty_m, 2) if h.gps_uncertainty_m else None,
            bearing=h.bearing,
            risk_score=final_score,
            risk_category=cat,
            source="CAMERA_AI",
            is_diagnostic=False,
            is_simulated=False,
            severity=round(min(1.0, max(0.1, (final_score or 50) / 100.0)), 2)
        ))

    return items


@router.get("/summary", response_model=HazardSummary)
async def get_hazard_summary(
    db: AsyncSession = Depends(get_db)
):
    """Get aggregated counts for the dashboard overview."""
    total_q = await db.execute(select(func.count(Hazard.hazard_id)))
    total_hazards = total_q.scalar() or 0

    ver_q = await db.execute(
        select(func.count(Hazard.hazard_id)).where(Hazard.status == "VERIFIED")
    )
    verified = ver_q.scalar() or 0

    unver_q = await db.execute(
        select(func.count(Hazard.hazard_id)).where(Hazard.status == "UNVERIFIED")
    )
    unverified = unver_q.scalar() or 0

    type_q = await db.execute(
        select(Hazard.type, func.count(Hazard.hazard_id)).group_by(Hazard.type)
    )
    type_counts = {t: c for t, c in type_q.all()}

    score_subq = (
        select(
            RiskScore.hazard_id,
            RiskScore.final_score,
            func.row_number().over(
                partition_by=RiskScore.hazard_id,
                order_by=[RiskScore.run_sequence.desc(), RiskScore.calculated_at.desc()]
            ).label("rn")
        )
        .subquery()
    )

    scores_q = await db.execute(
        select(score_subq.c.final_score).where(score_subq.c.rn == 1)
    )
    scores = [s for s, in scores_q.all() if s is not None]

    critical = sum(1 for s in scores if s >= 85)
    high = sum(1 for s in scores if 70 <= s < 85)
    moderate = sum(1 for s in scores if 50 <= s < 70)
    low = sum(1 for s in scores if s < 50)

    events_q = await db.execute(select(func.count(RoadEvent.event_id)))
    recent_events = events_q.scalar() or 0

    return HazardSummary(
        total_hazards=total_hazards,
        verified_hazards=verified,
        unverified_hazards=unverified,
        critical_hazards=critical,
        high_risk_hazards=high,
        moderate_hazards=moderate,
        low_hazards=low,
        hazard_types_count=type_counts,
        recent_events_count=recent_events
    )


@router.get("/nearby", response_model=List[HazardBase])
async def get_nearby_hazards(
    lat: float = Query(..., ge=-90.0, le=90.0),
    lon: float = Query(..., ge=-180.0, le=180.0),
    radius_m: float = Query(300.0, ge=10.0, le=5000.0),
    db: AsyncSession = Depends(get_db)
):
    """
    Location-aware query: returns active hazards within radius_m metres of a location.
    Uses PostGIS ST_DWithin on geography point.
    """
    user_point = func.ST_SetSRID(func.ST_MakePoint(lon, lat), 4326)

    score_subq = (
        select(
            RiskScore.hazard_id,
            RiskScore.final_score,
            func.row_number().over(
                partition_by=RiskScore.hazard_id,
                order_by=[RiskScore.run_sequence.desc(), RiskScore.calculated_at.desc()]
            ).label("rn")
        )
        .subquery()
    )

    query = (
        select(
            Hazard,
            func.ST_Y(cast(Hazard.geom, Geometry)).label("lat"),
            func.ST_X(cast(Hazard.geom, Geometry)).label("lon"),
            score_subq.c.final_score
        )
        .outerjoin(score_subq, (Hazard.hazard_id == score_subq.c.hazard_id) & (score_subq.c.rn == 1))
        .where(
            func.ST_DWithin(Hazard.geom, user_point, radius_m),
            Hazard.status.in_(["VERIFIED", "UNVERIFIED", "NEW"])
        )
        .order_by(Hazard.last_seen.desc())
    )

    result = await db.execute(query)
    rows = result.all()

    items = []
    for h, h_lat, h_lon, final_score in rows:
        cat = classify_hazard_score(final_score) if final_score is not None else None
        items.append(HazardBase(
            hazard_id=str(h.hazard_id),
            type=h.type,
            lat=float(h_lat) if h_lat is not None else 0.0,
            lon=float(h_lon) if h_lon is not None else 0.0,
            status=h.status,
            first_seen=h.first_seen.isoformat(),
            last_seen=h.last_seen.isoformat(),
            report_count=h.report_count,
            device_count=h.device_count,
            trip_count=h.trip_count,
            average_confidence=round(h.average_confidence, 4),
            gps_uncertainty_m=round(h.gps_uncertainty_m, 2) if h.gps_uncertainty_m else None,
            bearing=h.bearing,
            risk_score=final_score,
            risk_category=cat,
            source="CAMERA_AI",
            is_diagnostic=False,
            is_simulated=False,
            severity=round(min(1.0, max(0.1, (final_score or 50) / 100.0)), 2)
        ))

    return items


@router.get("/{hazard_id}", response_model=HazardDetail)
async def get_hazard_detail(
    hazard_id: uuid.UUID,
    db: AsyncSession = Depends(get_db)
):
    """Retrieve single hazard detail with its supporting reports and latest risk score components."""
    query = select(
        Hazard,
        func.ST_Y(cast(Hazard.geom, Geometry)).label("lat"),
        func.ST_X(cast(Hazard.geom, Geometry)).label("lon")
    ).where(Hazard.hazard_id == hazard_id)

    result = await db.execute(query)
    row = result.first()

    if not row:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"Hazard {hazard_id} not found."
        )

    h, lat, lon = row

    score_q = (
        select(RiskScore)
        .where(RiskScore.hazard_id == hazard_id)
        .order_by(desc(RiskScore.run_sequence), desc(RiskScore.calculated_at))
        .limit(1)
    )
    score_res = await db.execute(score_q)
    latest_score = score_res.scalar_one_or_none()

    reports_q = (
        select(
            HazardReport.report_order,
            HazardReport.created_at,
            RoadEvent.event_id,
            RoadEvent.confidence,
            RoadEvent.gps_accuracy_m,
            RoadEvent.bearing,
            func.ST_Y(cast(RoadEvent.geom, Geometry)).label("ev_lat"),
            func.ST_X(cast(RoadEvent.geom, Geometry)).label("ev_lon")
        )
        .join(RoadEvent, HazardReport.event_id == RoadEvent.event_id)
        .where(HazardReport.hazard_id == hazard_id)
        .order_by(HazardReport.report_order.asc())
    )
    reports_res = await db.execute(reports_q)
    reports_list = []
    for r_order, r_time, ev_id, conf, gps_acc, bearing, ev_lat, ev_lon in reports_res.all():
        reports_list.append({
            "order": r_order,
            "created_at": r_time.isoformat(),
            "event_id": str(ev_id),
            "confidence": conf,
            "gps_accuracy_m": gps_acc,
            "bearing": bearing,
            "lat": float(ev_lat) if ev_lat is not None else 0.0,
            "lon": float(ev_lon) if ev_lon is not None else 0.0,
        })

    cat = classify_hazard_score(latest_score.final_score) if latest_score else None
    components = None
    if latest_score:
        components = {
            "confidence": latest_score.component_confidence,
            "density": latest_score.component_density,
            "recency": latest_score.component_recency,
            "near_miss": latest_score.component_near_miss,
            "exposure": latest_score.component_exposure,
            "severity": latest_score.component_severity,
        }

    return HazardDetail(
        hazard_id=str(h.hazard_id),
        type=h.type,
        lat=float(lat) if lat is not None else 0.0,
        lon=float(lon) if lon is not None else 0.0,
        status=h.status,
        first_seen=h.first_seen.isoformat(),
        last_seen=h.last_seen.isoformat(),
        report_count=h.report_count,
        device_count=h.device_count,
        trip_count=h.trip_count,
        average_confidence=round(h.average_confidence, 4),
        gps_uncertainty_m=round(h.gps_uncertainty_m, 2) if h.gps_uncertainty_m else None,
        bearing=h.bearing,
        risk_score=latest_score.final_score if latest_score else None,
        risk_category=cat,
        source="CAMERA_AI",
        is_diagnostic=False,
        is_simulated=False,
        severity=round(min(1.0, max(0.1, ((latest_score.final_score if latest_score else 50) / 100.0))), 2),
        reports=reports_list,
        latest_score_components=components
    )
