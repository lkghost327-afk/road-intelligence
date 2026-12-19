import pytest
import uuid
from app.schemas.event import RoadEventCreate
from app.services.scoring_engine import calculate_near_miss_event_score


def test_near_miss_adapter_schema():
    # Construct a valid CCTV near-miss event per Deliverable 4 §7.3 & Deliverable 5 §12
    event_data = {
        "event_id": str(uuid.uuid4()),
        "source": "backend",
        "type": "near_miss_vehicle",
        "confidence": 0.91,
        "gps": {"lat": 12.9720, "lon": 77.5950, "accuracy": 1.0},
        "timestamp": 1700002234000,
        "schema_version": "v1.0",
        "metadata": {
            "track_id": 12,
            "trajectory": [
                {"x": 0.0, "y": 0.0, "t": 1700002233000},
                {"x": 1.2, "y": 0.3, "t": 1700002233500}
            ],
            "ttc": 1.4,
            "pet": 2.0,
            "severity": 0.85
        }
    }

    event = RoadEventCreate(**event_data)
    assert event.type == "near_miss_vehicle"
    assert event.source == "backend"
    assert event.confidence == 0.91
    assert event.metadata.ttc == 1.4
    assert event.metadata.pet == 2.0

    # Calculate near-miss score
    score = calculate_near_miss_event_score(
        confidence=event.confidence,
        ttc_seconds=event.metadata.ttc,
        pet_seconds=event.metadata.pet,
        trajectory_confidence=1.0,
        type_severity_factor=1.0
    )
    assert score is not None
    # w_conf=0.40*0.91 + 0.35*(1/2.4) + 0.25*(1/3.0) = 0.364 + 0.145833 + 0.083333 = 0.593166
    assert 0.59 <= score <= 0.60
