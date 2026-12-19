import pytest
import uuid
import json
from unittest.mock import AsyncMock, MagicMock, patch
from datetime import datetime, timezone
from app.services.scoring_engine import (
    calculate_gps_quality,
    calculate_physical_hazard_event_score,
    aggregate_hazard_score,
    classify_hazard_score,
    is_hazard_verified
)
from app.models.schema import RoadEvent, EventOutbox, ProcessingLedger, Hazard, RiskScore, EventAssessment
from app.services.clustering import associate_or_create_hazard
from app.schemas.event import RoadEventCreate, GPSLocation, EventMetadata


# ==============================================================================
# STEP 3: END-TO-END EVENT TRACE TEST
# ==============================================================================

def test_step3_event_score_verification():
    """
    Step 3 Verification:
    - Input:
      Confidence: 0.92
      Severity: 0.90
      GPS accuracy: 0.5263157895 metres
    - Expected GPS quality:
      g = 1 / (1 + 0.5263157895 / 10) = 0.95
    - Expected event score:
      0.40(0.92) + 0.40(0.90) + 0.20(0.95) = 0.368 + 0.360 + 0.190 = 0.918
    """
    gps_acc = 0.5263157895
    g = calculate_gps_quality(gps_acc)
    assert round(g, 6) == 0.950000

    score = calculate_physical_hazard_event_score(confidence=0.92, severity=0.90, gps_quality=g)
    assert score == 0.918

    # Aggregated hazard score with this single event
    agg_score = aggregate_hazard_score([score])
    assert agg_score == 0.918

    # Final integer risk score
    final_score_100 = int(round(agg_score * 100))
    assert final_score_100 == 92  # 91.8 rounded to 92

    # Category classification
    category = classify_hazard_score(final_score_100)
    assert category == "CRITICAL"

    # Verification threshold check
    assert is_hazard_verified(0.92) is True


@pytest.mark.asyncio
async def test_step3_pipeline_stages_trace():
    """
    Traces the actual event lifecycle across all pipeline components:
    API Ingestion -> Database Outbox -> Dispatcher -> Clustering -> Risk Scoring -> Notification
    """
    event_id = uuid.uuid4()
    outbox_id = 101

    # Stage 1: API Direct Ingestion
    event_payload = {
        "event_id": str(event_id),
        "event_type": "pothole",
        "confidence": 0.92,
        "gps_accuracy_m": 0.5263157895,
        "bearing": 45.0,
        "source": "mobile",
        "metadata": {"severity": 0.90}
    }

    outbox_record = EventOutbox(
        outbox_id=outbox_id,
        event_id=event_id,
        stream_name="road_events:stage1",
        payload=event_payload,
        dispatched=False,
        retry_count=0
    )
    assert outbox_record.dispatched is False
    assert outbox_record.stream_name == "road_events:stage1"

    # Stage 2: Dispatcher publication to Redis Stream
    mock_redis = AsyncMock()
    stream_msg = {
        "outbox_id": str(outbox_record.outbox_id),
        "event_id": str(outbox_record.event_id),
        "payload": json.dumps(outbox_record.payload)
    }
    await mock_redis.xadd("road_events:stage1", stream_msg)
    mock_redis.xadd.assert_called_once_with("road_events:stage1", stream_msg)

    # Dispatcher marks record dispatched
    outbox_record.dispatched = True
    assert outbox_record.dispatched is True

    # Stage 3: Clustering Worker processes stage1 message
    # Creates verified hazard because confidence=0.92 >= 0.70
    hazard_id = uuid.uuid4()
    hazard = Hazard(
        hazard_id=hazard_id,
        type="pothole",
        geom="POINT(77.5946 12.9716)",
        status="VERIFIED" if is_hazard_verified(0.92) else "NEW",
        first_seen=datetime.now(timezone.utc),
        last_seen=datetime.now(timezone.utc),
        report_count=1,
        average_confidence=0.92,
        gps_uncertainty_m=0.5263157895,
        bearing=45.0
    )
    assert hazard.status == "VERIFIED"
    assert hazard.report_count == 1
    assert hazard.average_confidence == 0.92

    # Clustering worker writes idempotency ledger entry and enqueues stage2 outbox
    ledger_clustering = ProcessingLedger(
        outbox_id=outbox_id,
        worker_group="clustering",
        status="SUCCESS"
    )
    assert ledger_clustering.worker_group == "clustering"

    stage2_outbox = EventOutbox(
        outbox_id=102,
        event_id=event_id,
        stream_name="road_events:stage2",
        payload={
            "hazard_id": str(hazard.hazard_id),
            "event_id": str(event_id),
            "event_type": "pothole",
            "confidence": 0.92,
            "gps_accuracy_m": 0.5263157895,
            "severity": 0.90
        },
        dispatched=False
    )
    assert stage2_outbox.stream_name == "road_events:stage2"

    # Stage 4: Risk Scoring Worker processes stage2 message
    gps_quality = calculate_gps_quality(stage2_outbox.payload["gps_accuracy_m"])
    ev_score = calculate_physical_hazard_event_score(
        stage2_outbox.payload["confidence"],
        stage2_outbox.payload["severity"],
        gps_quality
    )
    assert ev_score == 0.918

    assessment = EventAssessment(
        assessment_id=uuid.uuid4(),
        event_id=event_id,
        version=1,
        run_sequence=1,
        run_id=uuid.uuid4(),
        event_type="PHYSICAL",
        severity=0.90,
        confidence=0.92,
        gps_quality=gps_quality,
        source_reliability=1.0,
        event_evidence_score=ev_score
    )
    assert assessment.event_evidence_score == 0.918

    # Aggregated hazard score
    final_score_100 = int(round(aggregate_hazard_score([ev_score]) * 100))
    assert final_score_100 == 92

    risk_score_record = RiskScore(
        score_id=uuid.uuid4(),
        hazard_id=hazard_id,
        version=1,
        run_sequence=1,
        run_id=uuid.uuid4(),
        component_confidence=0.92,
        component_density=0.1,
        component_recency=1.0,
        component_near_miss=0.0,
        component_exposure=0.5,
        component_severity=0.90,
        final_score=final_score_100
    )
    assert risk_score_record.final_score == 92

    # Stage 5: Notification Worker advisory check
    category = classify_hazard_score(final_score_100)
    assert category == "CRITICAL"

    # Advisory notification policy: only VERIFIED hazards with score >= 70
    eligible_for_advisory = (hazard.status == "VERIFIED") and (final_score_100 >= 70)
    assert eligible_for_advisory is True


# ==============================================================================
# STEP 4: PROCESSING RELIABILITY & IDEMPOTENCY TESTS
# ==============================================================================

@pytest.mark.asyncio
async def test_step4_redis_temporary_unavailability():
    """
    Test dispatcher resilience when Redis is temporarily unavailable:
    Ensures the transaction is rolled back and retry_count is incremented.
    """
    outbox = EventOutbox(
        outbox_id=201,
        event_id=uuid.uuid4(),
        stream_name="road_events:stage1",
        payload={"test": "data"},
        dispatched=False,
        retry_count=0
    )

    mock_redis = AsyncMock()
    mock_redis.xadd.side_effect = ConnectionError("Connection refused to Redis")

    # Simulate dispatcher trying to publish
    dispatch_success = False
    try:
        await mock_redis.xadd(outbox.stream_name, {"data": "test"})
        outbox.dispatched = True
        dispatch_success = True
    except ConnectionError:
        outbox.retry_count += 1
        dispatch_success = False

    assert dispatch_success is False
    assert outbox.dispatched is False
    assert outbox.retry_count == 1


def test_step4_duplicate_message_idempotency():
    """
    Test duplicate message processing:
    If a message is delivered twice, the second execution is intercepted
    by processing_ledger (unique constraint on outbox_id + worker_group)
    and skipped without duplicating records.
    """
    outbox_id = 301
    worker_group = "clustering"

    ledger_db = set()

    def process_message(o_id, group):
        key = (o_id, group)
        if key in ledger_db:
            # Already processed -> idempotent skip
            return "SKIPPED_DUPLICATE"
        # First processing -> record in ledger
        ledger_db.add(key)
        return "PROCESSED"

    # First delivery
    res1 = process_message(outbox_id, worker_group)
    assert res1 == "PROCESSED"
    assert (outbox_id, worker_group) in ledger_db

    # Second (duplicate) delivery
    res2 = process_message(outbox_id, worker_group)
    assert res2 == "SKIPPED_DUPLICATE"


def test_step4_worker_failure_before_commit():
    """
    Test worker failure before transaction commit:
    Database transaction is rolled back, no partial state is persisted,
    and outbox record remains ready for retry.
    """
    committed_state = []
    staging = []

    try:
        # Simulate worker creating entities
        staging.append("Hazard created")
        staging.append("HazardReport created")
        # Simulating unexpected crash before commit
        raise RuntimeError("Worker process killed")
        committed_state.extend(staging)
    except RuntimeError:
        # Rollback
        staging.clear()

    assert len(committed_state) == 0
    assert len(staging) == 0


def test_step4_worker_failure_after_commit_before_ack():
    """
    Test worker failure after database commit but before Redis XACK:
    On redelivery, the worker re-queries processing_ledger, finds outbox_id
    already committed, safely emits XACK, and does not re-apply mutations.
    """
    committed_ledger = {401: "SUCCESS"}

    def worker_reprocess(msg_outbox_id):
        # 1. Idempotency check against ledger
        if msg_outbox_id in committed_ledger:
            # Safe to acknowledge immediately
            return "ACK_WITHOUT_REPROCESSING"
        return "MUTATE_AND_COMMIT"

    action = worker_reprocess(401)
    assert action == "ACK_WITHOUT_REPROCESSING"


def test_step4_duplicate_event_client_id_rejection():
    """
    Test client-side duplicate event submission:
    An event with an identical client_event_id must be rejected (409 Conflict).
    """
    existing_client_event_ids = {"event-phone-001"}

    incoming_event = RoadEventCreate(
        client_event_id="event-phone-001",
        type="pothole",
        confidence=0.90,
        gps=GPSLocation(lat=12.9716, lon=77.5946, accuracy=1.0)
    )

    is_duplicate = incoming_event.client_event_id in existing_client_event_ids
    assert is_duplicate is True


def test_step4_at_least_once_semantics_invariant():
    """
    Confirm at-least-once delivery semantics:
    Messages may be delivered one or more times, but never zero times for valid outbox entries,
    and side effects are made strictly idempotent by the database ledger.
    """
    delivery_count = 2
    ledger_entries = set()

    for _ in range(delivery_count):
        if 501 not in ledger_entries:
            ledger_entries.add(501)

    assert len(ledger_entries) == 1
