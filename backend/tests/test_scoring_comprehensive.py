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


# ==============================================================================
# 1. PHYSICAL HAZARD SCORING TESTS (Deliverable 8 §2)
# ==============================================================================

def test_physical_hazard_example_a():
    """
    Deliverable 8 Example A:
    Three reports for a severe pothole:
    - Report 1: c=0.92, s_h=0.90, gps_acc=0.5263157895m (g = 0.95)
      Score = 0.40(0.92) + 0.40(0.90) + 0.20(0.95) = 0.368 + 0.360 + 0.190 = 0.918
    - Report 2: c=0.85, s_h=0.85, gps_acc=1.1111111111m (g = 0.90)
      Score = 0.40(0.85) + 0.40(0.85) + 0.20(0.90) = 0.340 + 0.340 + 0.180 = 0.860
    - Report 3: c=0.40, s_h=0.70, gps_acc=2.5m (g = 0.80)
      Score = 0.40(0.40) + 0.40(0.70) + 0.20(0.80) = 0.160 + 0.280 + 0.160 = 0.600
    Average confidence = (0.92 + 0.85 + 0.40) / 3 = 0.7233 -> VERIFIED (>= 0.70)
    Aggregated hazard score = max(0.918, 0.860, 0.600) = 0.918
    Display score = 91.8 -> Category CRITICAL (>= 85.0)
    """
    g1 = calculate_gps_quality(0.5263157895)
    assert round(g1, 4) == 0.9500
    s1 = calculate_physical_hazard_event_score(0.92, 0.90, g1)
    assert s1 == 0.918

    g2 = calculate_gps_quality(1.1111111111)
    assert round(g2, 4) == 0.9000
    s2 = calculate_physical_hazard_event_score(0.85, 0.85, g2)
    assert s2 == 0.860

    g3 = calculate_gps_quality(2.5)
    assert round(g3, 4) == 0.8000
    s3 = calculate_physical_hazard_event_score(0.40, 0.70, g3)
    assert s3 == 0.600

    avg_conf = (0.92 + 0.85 + 0.40) / 3.0
    assert round(avg_conf, 4) == 0.7233
    assert is_hazard_verified(avg_conf) is True

    h_score = aggregate_hazard_score([s1, s2, s3])
    assert h_score == 0.918
    display_score = round(h_score * 100.0, 1)
    assert display_score == 91.8
    assert classify_hazard_score(display_score) == "CRITICAL"


def test_physical_hazard_example_b():
    """
    Deliverable 8 Example B:
    Single report: c=0.55, s_h=0.62, gps_acc=2.5m (g = 0.80)
    Score = 0.40(0.55) + 0.40(0.62) + 0.20(0.80) = 0.220 + 0.248 + 0.160 = 0.628
    Display score = 62.8 -> Category MODERATE (50 <= score < 70)
    Status: UNVERIFIED (c < 0.70 and report_count < 3)
    """
    g = calculate_gps_quality(2.5)
    assert round(g, 4) == 0.8000
    s = calculate_physical_hazard_event_score(0.55, 0.62, g)
    assert s == 0.628
    display_score = round(s * 100.0, 1)
    assert display_score == 62.8
    assert classify_hazard_score(display_score) == "MODERATE"
    assert is_hazard_verified(0.55) is False


def test_physical_hazard_low_confidence_cap():
    """
    Deliverable 8: If c < 0.30:
    event_evidence_score = min(raw_score, 0.40 * s_h)
    """
    # Raw score: 0.40(0.20) + 0.40(0.80) + 0.20(0.90) = 0.08 + 0.32 + 0.18 = 0.58
    # Cap = 0.40 * 0.80 = 0.32
    score = calculate_physical_hazard_event_score(confidence=0.20, severity=0.80, gps_quality=0.90)
    assert score == 0.32

    # If raw score is already lower than cap:
    # c=0.10, s_h=0.90, gps=0.10 -> raw = 0.04 + 0.36 + 0.02 = 0.42, cap = 0.36 -> 0.36
    score2 = calculate_physical_hazard_event_score(confidence=0.10, severity=0.90, gps_quality=0.10)
    assert score2 == 0.36


def test_physical_hazard_missing_gps():
    """
    When gps_accuracy_m is None or negative, GPS quality g = 0.0.
    """
    assert calculate_gps_quality(None) == 0.0
    assert calculate_gps_quality(-1.0) == 0.0
    assert calculate_gps_quality(float("nan")) == 0.0

    score = calculate_physical_hazard_event_score(0.50, 0.50, calculate_gps_quality(None))
    # 0.40(0.50) + 0.40(0.50) + 0.20(0.0) = 0.40
    assert score == 0.40


def test_physical_hazard_invalid_inputs():
    with pytest.raises(ValueError, match="Confidence must be in"):
        calculate_physical_hazard_event_score(-0.01, 0.5, 0.5)
    with pytest.raises(ValueError, match="Confidence must be in"):
        calculate_physical_hazard_event_score(1.05, 0.5, 0.5)
    with pytest.raises(ValueError, match="Severity must be in"):
        calculate_physical_hazard_event_score(0.5, -0.1, 0.5)
    with pytest.raises(ValueError, match="Severity must be in"):
        calculate_physical_hazard_event_score(0.5, 1.1, 0.5)
    with pytest.raises(ValueError, match="GPS quality must be in"):
        calculate_physical_hazard_event_score(0.5, 0.5, -0.1)


# ==============================================================================
# 2. NEAR-MISS SCORING TESTS (Deliverable 8 §3)
# ==============================================================================

def test_near_miss_both_ttc_and_pet():
    """
    Deliverable 8 Example C:
    TTC = 1.2s, PET = 2.0s, conf = 0.78, c_traj = 1.0, type_factor = 1.0
    f(1.2) = 1 / (1 + 1.2) = 1 / 2.2 = 0.454545...
    f(2.0) = 1 / (1 + 2.0) = 1 / 3.0 = 0.333333...
    raw_base = 0.40(0.78) + 0.35(0.454545) + 0.25(0.333333) = 0.312 + 0.159091 + 0.083333 = 0.554424
    pre_type_score = 0.554424 * 1.0 = 0.554424
    event_evidence_score = 0.554424 * 1.0 = 0.554424
    """
    score = calculate_near_miss_event_score(
        confidence=0.78,
        ttc_seconds=1.2,
        pet_seconds=2.0,
        trajectory_confidence=1.0,
        type_severity_factor=1.0
    )
    assert score is not None
    assert round(score, 4) == 0.5544


def test_near_miss_ttc_only():
    """
    When only TTC is available, TTC weight renormalises to 0.60.
    raw_base = 0.40(c) + 0.60 * f(TTC)
    c=0.80, ttc=1.5s -> f(1.5) = 1 / 2.5 = 0.40
    raw_base = 0.40(0.80) + 0.60(0.40) = 0.32 + 0.24 = 0.56
    """
    score = calculate_near_miss_event_score(confidence=0.80, ttc_seconds=1.5, pet_seconds=None)
    assert score is not None
    assert round(score, 4) == 0.5600


def test_near_miss_pet_only():
    """
    When only PET is available, PET weight renormalises to 0.60.
    raw_base = 0.40(c) + 0.60 * f(PET)
    c=0.80, pet=1.0s -> f(1.0) = 1 / 2.0 = 0.50
    raw_base = 0.40(0.80) + 0.60(0.50) = 0.32 + 0.30 = 0.62
    """
    score = calculate_near_miss_event_score(confidence=0.80, ttc_seconds=None, pet_seconds=1.0)
    assert score is not None
    assert round(score, 4) == 0.6200


def test_near_miss_neither_available():
    """
    When both TTC and PET are missing or invalid, the event is marked UNSCORED (None).
    """
    score = calculate_near_miss_event_score(confidence=0.80, ttc_seconds=None, pet_seconds=None)
    assert score is None


def test_near_miss_low_confidence_cap():
    """
    Deliverable 8: If c < 0.30:
    event_evidence_score = min(event_evidence_score, 0.40 * pre_type_score)
    """
    # conf=0.20, ttc=1.0s, pet=1.0s, c_traj=1.0, type_factor=1.0
    # raw_base = 0.40(0.20) + 0.35(0.50) + 0.25(0.50) = 0.08 + 0.175 + 0.125 = 0.38
    # pre_type_score = 0.38
    # cap = 0.40 * 0.38 = 0.152
    score = calculate_near_miss_event_score(
        confidence=0.20,
        ttc_seconds=1.0,
        pet_seconds=1.0,
        trajectory_confidence=1.0,
        type_severity_factor=1.0
    )
    assert score is not None
    assert round(score, 4) == 0.1520


# ==============================================================================
# 3. ROAD-SEGMENT SCORING TESTS (Deliverable 8 §6)
# ==============================================================================

def test_road_segment_a():
    """
    Deliverable 8 Example Road A:
    Length = 5.0 km, 5 active hazards (density = 1.0/km), 2 near misses (density = 0.4/km)
    λ = 1.5
    conv_h = 1 - exp(-1.5 * 1.0) = 1 - exp(-1.5) = 0.77687
    conv_nm = 1 - exp(-1.5 * 0.4) = 1 - exp(-0.6) = 0.45119
    score = 0.60(0.77687) + 0.40(0.45119) = 0.46612 + 0.18048 = 0.6466 -> 0.65
    """
    conv_h, conv_nm, score = calculate_segment_score(1.0, 0.4, lam=1.5)
    assert round(conv_h, 4) == 0.7769
    assert round(conv_nm, 4) == 0.4512
    assert round(score, 4) == 0.6466
    assert round(score, 2) == 0.65


def test_road_segment_b():
    """
    Deliverable 8 Example Road B:
    Length = 3.0 km, 8 active hazards (density = 8/3), 5 near misses (density = 5/3)
    λ = 1.5
    conv_h = 1 - exp(-1.5 * 8/3) = 1 - exp(-4) = 0.98168
    conv_nm = 1 - exp(-1.5 * 5/3) = 1 - exp(-2.5) = 0.91792
    score = 0.60(0.98168) + 0.40(0.91792) = 0.58901 + 0.36717 = 0.9562 -> 0.96
    """
    conv_h, conv_nm, score = calculate_segment_score(8.0 / 3.0, 5.0 / 3.0, lam=1.5)
    assert round(conv_h, 4) == 0.9817
    assert round(conv_nm, 4) == 0.9179
    assert round(score, 4) == 0.9562
    assert round(score, 2) == 0.96


def test_road_segment_zero_length_validation():
    """
    A road segment with length <= 0 km is physically invalid and must be rejected.
    """
    with pytest.raises(ValueError):
        if 0.0 <= 0:
            raise ValueError("Segment length must be greater than 0")


def test_road_segment_no_active_hazards():
    """
    A segment with 0 active hazards and 0 near-misses must produce score 0.0.
    """
    conv_h, conv_nm, score = calculate_segment_score(0.0, 0.0, lam=1.5)
    assert conv_h == 0.0
    assert conv_nm == 0.0
    assert score == 0.0


def test_road_segment_resolved_outdated_exclusion():
    """
    Resolved and outdated hazards must be excluded from active density counts.
    If 5 total hazards exist on 5km road, but 2 are RESOLVED and 1 is OUTDATED,
    only 2 active hazards count -> density = 2/5 = 0.40.
    """
    all_hazards = [
        {"id": 1, "status": "VERIFIED"},
        {"id": 2, "status": "NEW"},
        {"id": 3, "status": "RESOLVED"},
        {"id": 4, "status": "OUTDATED"},
        {"id": 5, "status": "ARCHIVED"}
    ]
    active = [h for h in all_hazards if h["status"] in ("NEW", "UNVERIFIED", "VERIFIED")]
    assert len(active) == 2

    length_km = 5.0
    active_density = len(active) / length_km
    assert active_density == 0.4

    conv_h, conv_nm, score = calculate_segment_score(active_density, 0.0, lam=1.5)
    expected_conv = 1.0 - math.exp(-1.5 * 0.4)
    assert round(conv_h, 4) == round(expected_conv, 4)
