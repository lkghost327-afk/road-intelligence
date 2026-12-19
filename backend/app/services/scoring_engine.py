import math
from typing import Optional, List, Dict, Any, Tuple


def calculate_gps_quality(gps_accuracy_m: Optional[float]) -> float:
    """
    g = 1 / (1 + gps_accuracy_m / 10)
    gps_accuracy_m in metres; if missing or invalid, treat as worst quality (g = 0).
    """
    if gps_accuracy_m is None or gps_accuracy_m < 0 or math.isnan(gps_accuracy_m):
        return 0.0
    return 1.0 / (1.0 + gps_accuracy_m / 10.0)


def calculate_physical_hazard_event_score(
    confidence: float,
    severity: float,
    gps_quality: float
) -> float:
    """
    event_evidence_score = 0.40*c + 0.40*s_h + 0.20*g
    If c < 0.30:
        event_evidence_score = min(raw_score, 0.40 * s_h)
    """
    if not (0.0 <= confidence <= 1.0):
        raise ValueError(f"Confidence must be in [0, 1], got {confidence}")
    if not (0.0 <= severity <= 1.0):
        raise ValueError(f"Severity must be in [0, 1], got {severity}")
    if not (0.0 <= gps_quality <= 1.0):
        raise ValueError(f"GPS quality must be in [0, 1], got {gps_quality}")

    w_conf = 0.40
    w_sev = 0.40
    w_gps = 0.20

    raw_score = w_conf * confidence + w_sev * severity + w_gps * gps_quality

    if confidence < 0.30:
        score = min(raw_score, 0.40 * severity)
    else:
        score = raw_score

    return round(score, 6)


def normalize_time_metric(t_seconds: float) -> float:
    """
    f(t) = 1 / (1 + t / 1s)
    """
    if t_seconds < 0:
        raise ValueError(f"Time metric cannot be negative: {t_seconds}")
    return 1.0 / (1.0 + t_seconds)


def calculate_near_miss_event_score(
    confidence: float,
    ttc_seconds: Optional[float] = None,
    pet_seconds: Optional[float] = None,
    trajectory_confidence: float = 1.0,
    type_severity_factor: float = 1.0
) -> Optional[float]:
    """
    Near-miss event assessment formula (Deliverable 8):
    w_conf = 0.40, w_ttc = 0.35, w_pet = 0.25
    TTC/PET block is 0.60.
    If only TTC available: w_ttc = 0.60
    If only PET available: w_pet = 0.60
    If neither: unscored (return None)
    """
    if not (0.0 <= confidence <= 1.0):
        raise ValueError(f"Confidence must be in [0, 1], got {confidence}")
    if not (0.0 <= trajectory_confidence <= 1.0):
        raise ValueError(f"Trajectory confidence must be in [0, 1], got {trajectory_confidence}")
    if not (0.0 <= type_severity_factor <= 1.0):
        raise ValueError(f"Type severity factor must be in [0, 1], got {type_severity_factor}")

    ttc_valid = ttc_seconds is not None and ttc_seconds >= 0 and not math.isnan(ttc_seconds)
    pet_valid = pet_seconds is not None and pet_seconds >= 0 and not math.isnan(pet_seconds)

    if not ttc_valid and not pet_valid:
        return None

    w_conf = 0.40
    if ttc_valid and pet_valid:
        raw_base = w_conf * confidence + 0.35 * normalize_time_metric(ttc_seconds) + 0.25 * normalize_time_metric(pet_seconds)
    elif ttc_valid:
        raw_base = w_conf * confidence + 0.60 * normalize_time_metric(ttc_seconds)
    else:
        raw_base = w_conf * confidence + 0.60 * normalize_time_metric(pet_seconds)

    pre_type_score = raw_base * trajectory_confidence
    event_evidence_score = pre_type_score * type_severity_factor

    if confidence < 0.30:
        event_evidence_score = min(event_evidence_score, 0.40 * pre_type_score)

    return round(event_evidence_score, 6)


def classify_hazard_score(score_0_to_100: float) -> str:
    """
    Physical-hazard display categories (Deliverable 8):
    - Critical: score >= 85
    - High: score >= 70 and < 85
    - Moderate: score >= 50 and < 70
    - Low: score < 50
    """
    if score_0_to_100 >= 85.0:
        return "CRITICAL"
    elif score_0_to_100 >= 70.0:
        return "HIGH"
    elif score_0_to_100 >= 50.0:
        return "MODERATE"
    else:
        return "LOW"


def aggregate_hazard_score(event_evidence_scores: List[float]) -> float:
    """
    hazard_score = MAX(event_evidence_score)
    Returns score in [0, 1] range.
    """
    if not event_evidence_scores:
        return 0.0
    return max(event_evidence_scores)


def is_hazard_verified(average_confidence: float, manual_verified: bool = False) -> bool:
    """
    Verification: a hazard is VERIFIED when the average calibrated confidence
    across its reports is >= 0.70 (or manually verified per Deliverable 6).
    """
    return manual_verified or (average_confidence >= 0.70)


def calculate_segment_density_conversion(density: float, lam: float = 1.5) -> float:
    """
    conv(x) = 1 - exp(-λ·x) where λ = 1.5
    """
    if density <= 0.0:
        return 0.0
    return 1.0 - math.exp(-lam * density)


def calculate_segment_score(
    hazard_density: float,
    near_miss_density: float,
    lam: float = 1.5
) -> Tuple[float, float, float]:
    """
    Returns (conv_hazard, conv_near_miss, segment_score)
    segment_score = 0.60·conv(hazard_density) + 0.40·conv(near_miss_density)
    """
    conv_h = calculate_segment_density_conversion(hazard_density, lam)
    conv_nm = calculate_segment_density_conversion(near_miss_density, lam)
    score = 0.60 * conv_h + 0.40 * conv_nm
    return (round(conv_h, 6), round(conv_nm, 6), round(score, 6))
