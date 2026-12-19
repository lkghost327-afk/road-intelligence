import pytest
from app.services.clustering import (
    haversine_distance_m,
    bearing_difference_degrees,
    extract_geometry_coordinates
)
from app.config import settings
from geoalchemy2.elements import WKBElement


def test_spatial_threshold_15m():
    """
    Test spatial threshold boundary at 15.0 metres.
    Points within 15m must cluster; points beyond 15m must not.
    """
    lat0, lon0 = 12.9716, 77.5946

    # Offset of ~10 metres (within 15m)
    lat_10m = lat0 + (10.0 / 111139.0)
    d10 = haversine_distance_m(lat0, lon0, lat_10m, lon0)
    assert d10 <= 15.0
    assert 9.0 <= d10 <= 11.0

    # Offset of ~20 metres (exceeds 15m threshold)
    lat_20m = lat0 + (20.0 / 111139.0)
    d20 = haversine_distance_m(lat0, lon0, lat_20m, lon0)
    assert d20 > 15.0
    assert 19.0 <= d20 <= 21.0


def test_bearing_threshold_45_degrees():
    """
    Test 45-degree directional compatibility boundary.
    """
    # 0 deg vs 40 deg: within 45 deg threshold
    assert bearing_difference_degrees(0.0, 40.0) == 40.0
    assert bearing_difference_degrees(0.0, 40.0) <= 45.0

    # 0 deg vs 45 deg: exact threshold boundary
    assert bearing_difference_degrees(0.0, 45.0) == 45.0
    assert bearing_difference_degrees(0.0, 45.0) <= 45.0

    # 0 deg vs 50 deg: exceeds 45 deg threshold
    assert bearing_difference_degrees(0.0, 50.0) == 50.0
    assert bearing_difference_degrees(0.0, 50.0) > 45.0


def test_circular_bearing_wrap_around():
    """
    Test circular wrap-around at 360/0 degree boundary.
    """
    # 355 deg and 5 deg is 10 deg difference
    assert bearing_difference_degrees(355.0, 5.0) == 10.0
    assert bearing_difference_degrees(5.0, 355.0) == 10.0

    # 340 deg and 20 deg is 40 deg difference (within 45 deg)
    assert bearing_difference_degrees(340.0, 20.0) == 40.0
    assert bearing_difference_degrees(340.0, 20.0) <= 45.0

    # 330 deg and 30 deg is 60 deg difference (exceeds 45 deg)
    assert bearing_difference_degrees(330.0, 30.0) == 60.0
    assert bearing_difference_degrees(330.0, 30.0) > 45.0


def test_opposite_direction_traffic_rejection():
    """
    Opposite-direction traffic (divided carriageways, two-way streets)
    must produce 180° bearing difference and be rejected from clustering.
    """
    # North (0°) vs South (180°)
    diff_ns = bearing_difference_degrees(0.0, 180.0)
    assert diff_ns == 180.0
    assert diff_ns > 45.0

    # East (90°) vs West (270°)
    diff_ew = bearing_difference_degrees(90.0, 270.0)
    assert diff_ew == 180.0
    assert diff_ew > 45.0


def test_missing_or_unreliable_bearing():
    """
    When bearing is None (e.g. stationary vehicle or GPS heading lost),
    bearing difference returns 0.0 to allow spatial clustering without heading.
    """
    assert bearing_difference_degrees(None, 45.0) == 0.0
    assert bearing_difference_degrees(45.0, None) == 0.0
    assert bearing_difference_degrees(None, None) == 0.0


def test_geometry_coordinate_extraction():
    """
    Test extraction of (lat, lon) from various geometry representations.
    """
    # None
    assert extract_geometry_coordinates(None) is None

    # WKT Point (lon, lat)
    coords_wkt = extract_geometry_coordinates("SRID=4326;POINT(77.5946 12.9716)")
    assert coords_wkt is not None
    assert round(coords_wkt[0], 4) == 12.9716
    assert round(coords_wkt[1], 4) == 77.5946

    # Plain POINT(lon lat)
    coords_plain = extract_geometry_coordinates("POINT(77.5946 12.9716)")
    assert coords_plain is not None
    assert round(coords_plain[0], 4) == 12.9716
    assert round(coords_plain[1], 4) == 77.5946


def test_configurable_clustering_thresholds():
    """
    Verify that clustering thresholds are configurable via settings.
    """
    assert hasattr(settings, "CLUSTERING_RADIUS_M")
    assert settings.CLUSTERING_RADIUS_M == 15.0

    assert hasattr(settings, "CLUSTERING_MAX_BEARING_DIFF_DEG")
    assert settings.CLUSTERING_MAX_BEARING_DIFF_DEG == 45.0
