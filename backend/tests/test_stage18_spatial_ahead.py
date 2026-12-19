import pytest
import math
from app.api.v1.endpoints.hazards import (
    haversine_distance_m,
    initial_bearing_deg,
    signed_relative_bearing_deg,
    project_point_onto_segment,
    format_ahead_alert
)
from app.schemas.hazard import (
    AheadHazardItem, AheadHazardsResponse,
    GeoJsonFeatureCollection, GeoJsonFeature, GeoJsonGeometry,
    AccidentHotspotItem, RoadRiskHotspotItem
)


def test_haversine_accuracy():
    # Bangalore MG Road to Brigade Road junction (~500m)
    d = haversine_distance_m(12.9738, 77.6070, 12.9750, 77.6110)
    assert 400.0 < d < 600.0

    # Same point distance is zero
    assert haversine_distance_m(12.97, 77.59, 12.97, 77.59) == 0.0


def test_initial_bearing_cardinal_directions():
    # Due North: lat increases, lon constant
    b_north = initial_bearing_deg(12.0, 77.0, 13.0, 77.0)
    assert abs(b_north - 0.0) < 0.1 or abs(b_north - 360.0) < 0.1

    # Due East: lat constant, lon increases
    b_east = initial_bearing_deg(12.0, 77.0, 12.0, 78.0)
    assert abs(b_east - 90.0) < 1.0

    # Due South: lat decreases, lon constant
    b_south = initial_bearing_deg(13.0, 77.0, 12.0, 77.0)
    assert abs(b_south - 180.0) < 0.1

    # Due West: lat constant, lon decreases
    b_west = initial_bearing_deg(12.0, 78.0, 12.0, 77.0)
    assert abs(b_west - 270.0) < 1.0


def test_signed_relative_bearing():
    # Target straight ahead (both 90° East)
    assert signed_relative_bearing_deg(90.0, 90.0) == 0.0

    # Vehicle heading North (0°), target East (90°) -> 90° right
    assert signed_relative_bearing_deg(90.0, 0.0) == 90.0

    # Vehicle heading North (0°), target West (270°) -> -90° left
    assert signed_relative_bearing_deg(270.0, 0.0) == -90.0

    # Vehicle heading North (0°), target South (180°) -> 180° directly behind
    assert abs(signed_relative_bearing_deg(180.0, 0.0)) == 180.0

    # Boundary wrap test: vehicle heading 350°, target 10° -> +20° right
    assert abs(signed_relative_bearing_deg(10.0, 350.0) - 20.0) < 1e-4

    # Boundary wrap test: vehicle heading 10°, target 350° -> -20° left
    assert abs(signed_relative_bearing_deg(350.0, 10.0) - (-20.0)) < 1e-4


def test_ahead_vs_behind_classification():
    # Vehicle at (12.9700, 77.5900), heading North (0°)
    v_lat, v_lon = 12.9700, 77.5900
    heading = 0.0  # North

    # Hazard 1: 200m North (ahead)
    h_ahead_lat, h_ahead_lon = 12.9718, 77.5900
    b_ahead = initial_bearing_deg(v_lat, v_lon, h_ahead_lat, h_ahead_lon)
    rel_ahead = signed_relative_bearing_deg(b_ahead, heading)
    assert abs(rel_ahead) < 5.0  # directly ahead!
    assert math.cos(math.radians(rel_ahead)) > 0  # Ahead!

    # Hazard 2: 200m South (behind)
    h_behind_lat, h_behind_lon = 12.9682, 77.5900
    b_behind = initial_bearing_deg(v_lat, v_lon, h_behind_lat, h_behind_lon)
    rel_behind = signed_relative_bearing_deg(b_behind, heading)
    assert abs(rel_behind) > 175.0  # directly behind!
    assert math.cos(math.radians(rel_behind)) <= 0  # SUPPRESSED!

    # Hazard 3: Parallel road 150m East, 100m North
    # Vehicle heading North. Lateral cross-track offset is ~150m.
    h_parallel_lat, h_parallel_lon = 12.9709, 77.5914
    dist = haversine_distance_m(v_lat, v_lon, h_parallel_lat, h_parallel_lon)
    b_parallel = initial_bearing_deg(v_lat, v_lon, h_parallel_lat, h_parallel_lon)
    rel_parallel = signed_relative_bearing_deg(b_parallel, heading)
    d_cross = dist * abs(math.sin(math.radians(rel_parallel)))
    assert d_cross > 100.0  # Beyond standard 25m corridor -> SUPPRESSED!


def test_segment_projection_and_along_track():
    # Route from (12.9700, 77.5900) to (12.9750, 77.5900) (Straight North)
    a_lat, a_lon = 12.9700, 77.5900
    b_lat, b_lon = 12.9750, 77.5900

    # Point on line at 50%
    p_lat, p_lon = 12.9725, 77.5900
    t, cross_m, along_m = project_point_onto_segment(p_lat, p_lon, a_lat, a_lon, b_lat, b_lon)
    assert abs(t - 0.5) < 0.05
    assert cross_m < 2.0  # Virtually 0m cross-track

    # Point 20m East of line at 50%
    # 0.00018 degrees lon ~ 20m at Bangalore latitude
    p_off_lat, p_off_lon = 12.9725, 77.59018
    t2, cross_m2, along_m2 = project_point_onto_segment(p_off_lat, p_off_lon, a_lat, a_lon, b_lat, b_lon)
    assert abs(t2 - 0.5) < 0.05
    assert 15.0 < cross_m2 < 25.0


def test_alert_messages_and_formatting():
    title, msg = format_ahead_alert("pothole", 185.4)
    assert "POTHOLE" in title
    assert "185m" in msg

    title2, msg2 = format_ahead_alert("speed_breaker", 92.1)
    assert "SPEED BREAKER" in title2
    assert "92m" in msg2

    title3, msg3 = format_ahead_alert("accident", 450.0)
    assert "ACCIDENT" in title3
    assert "450m" in msg3


def test_geojson_schema_validation():
    pt = GeoJsonFeature(
        id="h-1",
        geometry=GeoJsonGeometry(type="Point", coordinates=[77.5946, 12.9716]),
        properties={"type": "pothole", "risk_score": 88, "marker_color": "#EF4444"}
    )
    fc = GeoJsonFeatureCollection(features=[pt], metadata={"count": 1})
    assert fc.type == "FeatureCollection"
    assert len(fc.features) == 1
    assert fc.features[0].properties["marker_color"] == "#EF4444"


def test_hotspots_statistical_separation():
    # Verified Accident Hotspot requires empirical accident records
    acc_item = AccidentHotspotItem(
        hotspot_id="acc-1",
        latitude=12.9716,
        longitude=77.5946,
        observation_window_days=30,
        verified_accident_count=3,
        total_reports=3,
        independent_devices=2,
        severity_index=0.9,
        last_accident_at="2026-11-04T12:00:00Z",
        confidence=0.95
    )
    assert acc_item.label == "VERIFIED ACCIDENT HOTSPOT"
    assert acc_item.verified_accident_count == 3

    # Experimental Road-Risk Hotspot carries explicit disclaimer
    risk_item = RoadRiskHotspotItem(
        hotspot_id="risk-1",
        latitude=12.9720,
        longitude=77.5950,
        risk_level="HIGH",
        experimental_risk_score=78,
        hazard_count=5,
        near_miss_count=2,
        observation_window_days=30,
        independent_contributing_devices=3,
        last_observed_at="2026-11-04T12:30:00Z",
        data_quality_index=0.88
    )
    assert "EXPERIMENTAL" in risk_item.label
    assert "Experimental" in risk_item.disclaimer
