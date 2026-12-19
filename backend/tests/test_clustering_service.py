import pytest
from app.services.clustering import haversine_distance_m, bearing_difference_degrees
from app.services.scoring_engine import is_hazard_verified


def test_haversine_distance():
    # Distance from Bangalore center (12.9716, 77.5946) to same point is 0
    d0 = haversine_distance_m(12.9716, 77.5946, 12.9716, 77.5946)
    assert round(d0, 2) == 0.0

    # Approx 10 metres offset (~0.00009 deg lat)
    d10 = haversine_distance_m(12.9716, 77.5946, 12.97169, 77.5946)
    assert 9.0 <= d10 <= 11.0


def test_bearing_difference():
    # Same bearing
    assert bearing_difference_degrees(90.0, 90.0) == 0.0

    # 30 deg difference
    assert bearing_difference_degrees(90.0, 120.0) == 30.0
    assert bearing_difference_degrees(120.0, 90.0) == 30.0

    # Wrapping around 360: 350 deg and 10 deg is 20 deg diff
    assert bearing_difference_degrees(350.0, 10.0) == 20.0
    assert bearing_difference_degrees(10.0, 350.0) == 20.0

    # Opposite directions (180 deg diff)
    assert bearing_difference_degrees(0.0, 180.0) == 180.0
    assert bearing_difference_degrees(90.0, 270.0) == 180.0

    # Missing bearing
    assert bearing_difference_degrees(None, 90.0) == 0.0
    assert bearing_difference_degrees(90.0, None) == 0.0


def test_hazard_verification_logic():
    # Threshold is >= 0.70
    assert is_hazard_verified(0.69) is False
    assert is_hazard_verified(0.70) is True
    assert is_hazard_verified(0.85) is True

    # Manual verification overrides confidence
    assert is_hazard_verified(0.50, manual_verified=True) is True
