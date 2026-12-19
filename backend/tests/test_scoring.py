import pytest
import math
from app.services.scoring_engine import (
    calculate_gps_quality,
    calculate_physical_hazard_event_score,
    calculate_near_miss_event_score,
    classify_hazard_score,
    aggregate_hazard_score,
    is_hazard_verified,
    calculate_segment_score,
    calculate_segment_density_conversion
)


def test_gps_quality():
    # g = 1 / (1 + accuracy / 10)
    assert calculate_gps_quality(0.0) == 1.0
    assert round(calculate_gps_quality(10.0), 4) == 0.5
    # Missing or invalid accuracy defaults to 0
    assert calculate_gps_quality(None) == 0.0
    assert calculate_gps_quality(-5.0) == 0.0


def test_example_a():
    # Report 1: conf 0.92, sev 0.90, gps 0.95
    s1 = calculate_physical_hazard_event_score(0.92, 0.90, 0.95)
    assert s1 == 0.918

    # Report 2: conf 0.85, sev 0.85, gps 0.90
    s2 = calculate_physical_hazard_event_score(0.85, 0.85, 0.90)
    assert s2 == 0.860

    # Report 3: conf 0.40, sev 0.70, gps 0.80
    s3 = calculate_physical_hazard_event_score(0.40, 0.70, 0.80)
    assert s3 == 0.600

    # Average confidence
    avg_conf = (0.92 + 0.85 + 0.40) / 3.0
    assert round(avg_conf, 4) == 0.7233
    assert is_hazard_verified(avg_conf) is True

    # Hazard score
    h_score = aggregate_hazard_score([s1, s2, s3])
    assert h_score == 0.918
    display_score = round(h_score * 100.0, 1)
    assert display_score == 91.8
    assert classify_hazard_score(display_score) == "CRITICAL"


def test_example_b():
    # Single physical-hazard report: conf 0.55, sev 0.62, gps 0.80
    s = calculate_physical_hazard_event_score(0.55, 0.62, 0.80)
    assert s == 0.628

    display_score = round(s * 100.0, 1)
    assert display_score == 62.8
    assert classify_hazard_score(display_score) == "MODERATE"


def test_example_c():
    # Near-miss: TTC=1.2s, PET=2.0s, conf=0.78, c_traj=1.0, type_factor=1.0
    score = calculate_near_miss_event_score(
        confidence=0.78,
        ttc_seconds=1.2,
        pet_seconds=2.0,
        trajectory_confidence=1.0,
        type_severity_factor=1.0
    )
    # Expected approx 0.5544
    assert round(score, 4) == 0.5544


def test_near_miss_missing_metrics():
    # Only TTC
    score_ttc = calculate_near_miss_event_score(confidence=0.8, ttc_seconds=1.5, pet_seconds=None)
    assert score_ttc is not None
    # raw_base = 0.40*0.8 + 0.60*(1/(1+1.5)) = 0.32 + 0.60*(0.4) = 0.32 + 0.24 = 0.56
    assert round(score_ttc, 2) == 0.56

    # Only PET
    score_pet = calculate_near_miss_event_score(confidence=0.8, ttc_seconds=None, pet_seconds=1.0)
    assert score_pet is not None
    # raw_base = 0.40*0.8 + 0.60*(1/(1+1.0)) = 0.32 + 0.60*(0.5) = 0.32 + 0.30 = 0.62
    assert round(score_pet, 2) == 0.62

    # Neither
    score_none = calculate_near_miss_event_score(confidence=0.8, ttc_seconds=None, pet_seconds=None)
    assert score_none is None


def test_low_confidence_cap():
    # Physical hazard: c < 0.30 -> min(raw, 0.40 * s_h)
    # conf=0.20, sev=0.80, gps=0.90 -> raw = 0.4*0.2 + 0.4*0.8 + 0.2*0.9 = 0.08 + 0.32 + 0.18 = 0.58
    # cap = 0.40 * 0.80 = 0.32
    score = calculate_physical_hazard_event_score(0.20, 0.80, 0.90)
    assert score == 0.32

    # Near-miss: c < 0.30 -> min(event_score, 0.40 * pre_type_score)
    # conf=0.20, ttc=1.0, pet=1.0, c_traj=1.0, factor=1.0
    # raw_base = 0.4*0.2 + 0.35*(0.5) + 0.25*(0.5) = 0.08 + 0.175 + 0.125 = 0.38
    # cap = 0.40 * 0.38 = 0.152
    score_nm = calculate_near_miss_event_score(0.20, ttc_seconds=1.0, pet_seconds=1.0)
    assert round(score_nm, 4) == 0.152


def test_road_segment_a_and_b():
    # Road A: 5km, 5 hazards (density 1.0), 2 NM (density 0.4)
    conv_ha, conv_nma, score_a = calculate_segment_score(1.0, 0.4, lam=1.5)
    assert round(conv_ha, 4) == 0.7769
    assert round(conv_nma, 4) == 0.4512
    assert round(score_a, 4) == 0.6466
    assert round(score_a, 2) == 0.65

    # Road B: 3km, 8 hazards (density 8/3), 5 NM (density 5/3)
    conv_hb, conv_nmb, score_b = calculate_segment_score(8.0 / 3.0, 5.0 / 3.0, lam=1.5)
    assert round(conv_hb, 4) == 0.9817
    assert round(conv_nmb, 4) == 0.9179
    assert round(score_b, 4) == 0.9562
    assert round(score_b, 2) == 0.96


def test_input_validation():
    with pytest.raises(ValueError):
        calculate_physical_hazard_event_score(-0.1, 0.5, 0.5)
    with pytest.raises(ValueError):
        calculate_physical_hazard_event_score(0.5, 1.5, 0.5)
    with pytest.raises(ValueError):
        calculate_physical_hazard_event_score(0.5, 0.5, -0.1)
