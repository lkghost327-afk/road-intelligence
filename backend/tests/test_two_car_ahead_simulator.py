import pytest
import math
from app.api.v1.endpoints.hazards import (
    haversine_distance_m,
    initial_bearing_deg,
    signed_relative_bearing_deg,
    format_ahead_alert
)


class MockHazardRecord:
    def __init__(self, hazard_id, h_type, lat, lon, confidence=0.92, status="VERIFIED"):
        self.hazard_id = hazard_id
        self.type = h_type
        self.lat = lat
        self.lon = lon
        self.confidence = confidence
        self.status = status


def simulate_ahead_engine(
    car_lat: float,
    car_lon: float,
    car_heading: float,
    car_speed_mps: float,
    hazards: list,
    lookahead_m: float = 1000.0,
    corridor_half_width_m: float = 25.0,
    gps_accuracy_m: float = 5.0
):
    """Pure-logic simulator matching /api/v1/hazards/ahead algorithm."""
    results = []
    for h in hazards:
        dist = haversine_distance_m(car_lat, car_lon, h.lat, h.lon)
        if dist > lookahead_m + gps_accuracy_m + 30.0:
            continue

        bearing = initial_bearing_deg(car_lat, car_lon, h.lat, h.lon)
        rel_bearing = signed_relative_bearing_deg(bearing, car_heading)
        abs_rel = abs(rel_bearing)

        # Behind or perpendicular suppression
        if abs_rel >= 85.0:
            continue

        rad = math.radians(rel_bearing)
        d_ahead = dist * math.cos(rad)
        d_cross = dist * abs(math.sin(rad))

        effective_half_width = corridor_half_width_m + (gps_accuracy_m * 0.5)
        if 0.0 < d_ahead <= lookahead_m and (d_cross <= effective_half_width or (dist <= 80.0 and abs_rel <= 35.0)):
            eta_s = round(d_ahead / car_speed_mps, 1) if car_speed_mps >= 1.0 else None
            title, msg = format_ahead_alert(h.type, d_ahead)
            results.append({
                "hazard_id": h.hazard_id,
                "type": h.type,
                "distance_ahead_m": round(d_ahead, 1),
                "lateral_offset_m": round(d_cross, 1),
                "eta_seconds": eta_s,
                "title": title,
                "message": msg
            })

    results.sort(key=lambda x: x["distance_ahead_m"])
    return results


def test_two_car_simulation_workflow():
    # 1. Car A detects and logs a pothole at MG Road
    pothole_lat = 12.971600
    pothole_lon = 77.594600
    pothole_hazard = MockHazardRecord(
        hazard_id="pothole-car-a-001",
        h_type="pothole",
        lat=pothole_lat,
        lon=pothole_lon,
        confidence=0.94
    )
    all_hazards = [pothole_hazard]

    # 2. Car B starts 250m South of the pothole, driving North (heading 0.0°) at 50 km/h (~13.89 m/s)
    car_b_initial_lat = 12.969350  # ~250m South
    car_b_initial_lon = 77.594600
    car_b_heading = 0.0  # North
    car_b_speed = 13.89  # m/s

    # 3. Car B runs ahead detection: Pothole must be detected ahead!
    alerts_initial = simulate_ahead_engine(
        car_lat=car_b_initial_lat,
        car_lon=car_b_initial_lon,
        car_heading=car_b_heading,
        car_speed_mps=car_b_speed,
        hazards=all_hazards,
        lookahead_m=500.0
    )
    assert len(alerts_initial) == 1
    item = alerts_initial[0]
    assert item["hazard_id"] == "pothole-car-a-001"
    assert 240.0 < item["distance_ahead_m"] < 260.0
    assert item["lateral_offset_m"] < 5.0
    assert item["eta_seconds"] is not None
    assert 16.0 < item["eta_seconds"] < 19.0
    assert "POTHOLE" in item["title"]

    # 4. Car B moves forward: now 50m before the pothole
    car_b_mid_lat = 12.971150  # ~50m South
    alerts_mid = simulate_ahead_engine(
        car_lat=car_b_mid_lat,
        car_lon=car_b_initial_lon,
        car_heading=car_b_heading,
        car_speed_mps=car_b_speed,
        hazards=all_hazards,
        lookahead_m=500.0
    )
    assert len(alerts_mid) == 1
    assert 45.0 < alerts_mid[0]["distance_ahead_m"] < 55.0
    assert 3.0 < alerts_mid[0]["eta_seconds"] < 4.5

    # 5. Car B passes the pothole: now 60m North of it (heading still North)
    car_b_passed_lat = 12.972140  # ~60m North
    alerts_passed = simulate_ahead_engine(
        car_lat=car_b_passed_lat,
        car_lon=car_b_initial_lon,
        car_heading=car_b_heading,
        car_speed_mps=car_b_speed,
        hazards=all_hazards,
        lookahead_m=500.0
    )
    # The pothole is now behind Car B! Must be suppressed!
    assert len(alerts_passed) == 0, "Hazard behind vehicle must be suppressed!"

    # 6. Verify historical data is untouched
    assert len(all_hazards) == 1
    assert all_hazards[0].hazard_id == "pothole-car-a-001"
