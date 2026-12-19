import asyncio
import json
import logging
import uuid
from datetime import datetime, timezone
from sqlalchemy import select, func, text
from sqlalchemy.ext.asyncio import AsyncSession
import redis.asyncio as aioredis

from app.config import settings
from app.db.session import AsyncSessionLocal
from app.models.schema import (
    Hazard, HazardReport, RoadEvent, RiskScore,
    EventAssessment, ProcessingLedger
)
from app.services.scoring_engine import (
    calculate_gps_quality,
    calculate_physical_hazard_event_score,
    aggregate_hazard_score,
    classify_hazard_score
)
from app.services.outbox_service import enqueue_outbox_record

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] [Worker-Risk]: %(message)s")
logger = logging.getLogger("worker_risk")

STREAM_NAME = "road_events:stage2"
CONSUMER_GROUP = "risk_scoring"
CONSUMER_NAME = f"risk_worker_{uuid.uuid4().hex[:6]}"


async def init_consumer_group(redis_client):
    try:
        await redis_client.xgroup_create(STREAM_NAME, CONSUMER_GROUP, id="0", mkstream=True)
        logger.info(f"Created consumer group '{CONSUMER_GROUP}' on '{STREAM_NAME}'")
    except Exception as e:
        if "BUSYGROUP" in str(e):
            logger.info(f"Consumer group '{CONSUMER_GROUP}' already exists.")
        else:
            logger.warning(f"Consumer group notice: {e}")


async def process_risk_message(session: AsyncSession, msg_data: dict) -> bool:
    outbox_id = int(msg_data["outbox_id"])
    payload = json.loads(msg_data["payload"])
    hazard_id = uuid.UUID(payload["hazard_id"])
    event_id = uuid.UUID(payload["event_id"])
    confidence = float(payload.get("confidence", 0.5))
    gps_acc = float(payload.get("gps_accuracy_m", 5.0))
    severity = float(payload.get("severity", 0.5))

    # 1. Idempotency check
    ledger_chk = await session.execute(
        select(ProcessingLedger).where(
            ProcessingLedger.outbox_id == outbox_id,
            ProcessingLedger.worker_group == CONSUMER_GROUP
        )
    )
    if ledger_chk.scalar_one_or_none():
        logger.info(f"Outbox ID {outbox_id} already scored by {CONSUMER_GROUP}. Skipping.")
        return True

    # 2. Allocate scoring run sequence and run_id (Deliverable 8)
    seq_val_res = await session.execute(text("SELECT nextval('scoring_run_seq');"))
    run_sequence = int(seq_val_res.scalar())
    run_id = uuid.uuid4()

    # 3. Compute event-level assessment
    gps_quality = calculate_gps_quality(gps_acc)
    ev_score = calculate_physical_hazard_event_score(confidence, severity, gps_quality)

    assessment = EventAssessment(
        event_id=event_id,
        version=settings.ALGORITHM_VERSION,
        run_sequence=run_sequence,
        run_id=run_id,
        event_type="PHYSICAL",
        severity=severity,
        confidence=confidence,
        gps_quality=gps_quality,
        source_reliability=1.0,
        event_evidence_score=ev_score,
        calculated_at=datetime.now(timezone.utc)
    )
    session.add(assessment)

    # 4. Fetch all event assessments for this hazard to compute aggregated hazard score
    reports_q = select(HazardReport.event_id).where(HazardReport.hazard_id == hazard_id)
    hazard_ev_ids = [row[0] for row in (await session.execute(reports_q)).all()]

    scores_q = (
        select(EventAssessment.event_evidence_score)
        .where(EventAssessment.event_id.in_(hazard_ev_ids))
    )
    all_scores = [row[0] for row in (await session.execute(scores_q)).all()]
    if ev_score not in all_scores:
        all_scores.append(ev_score)

    agg_score = aggregate_hazard_score(all_scores)
    final_score_100 = int(round(agg_score * 100))

    # 5. Insert new historical risk_scores record
    risk_record = RiskScore(
        hazard_id=hazard_id,
        version=settings.ALGORITHM_VERSION,
        run_sequence=run_sequence,
        run_id=run_id,
        component_confidence=confidence,
        component_density=min(1.0, len(all_scores) / 10.0),
        component_recency=1.0,
        component_near_miss=0.0,
        component_exposure=0.5,
        component_severity=severity,
        final_score=final_score_100,
        calculated_at=datetime.now(timezone.utc)
    )
    session.add(risk_record)

    # 6. Ledger entry
    ledger = ProcessingLedger(
        outbox_id=outbox_id,
        worker_group=CONSUMER_GROUP,
        status="SUCCESS"
    )
    session.add(ledger)

    # 7. Next-stage outbox entry for notifications
    await enqueue_outbox_record(
        session=session,
        event_id=event_id,
        stream_name="hazard_updates",
        payload={
            "hazard_id": str(hazard_id),
            "final_score": final_score_100,
            "category": classify_hazard_score(final_score_100),
            "event_id": str(event_id)
        }
    )

    await session.commit()
    logger.info(
        f"Calculated risk score={final_score_100}/100 for hazard {hazard_id} "
        f"(run_seq={run_sequence}, category={classify_hazard_score(final_score_100)})"
    )
    return True


async def run_risk_scoring_worker():
    logger.info(f"Starting Stage 2 Risk-Scoring Worker ({CONSUMER_NAME})...")
    redis_client = aioredis.from_url(settings.REDIS_URL, decode_responses=True)
    await init_consumer_group(redis_client)

    while True:
        try:
            response = await redis_client.xreadgroup(
                CONSUMER_GROUP,
                CONSUMER_NAME,
                {STREAM_NAME: ">"},
                count=10,
                block=settings.WORKER_BLOCK_MS
            )

            if response:
                for stream, messages in response:
                    for msg_id, msg_data in messages:
                        async with AsyncSessionLocal() as session:
                            try:
                                success = await process_risk_message(session, msg_data)
                                if success:
                                    await redis_client.xack(STREAM_NAME, CONSUMER_GROUP, msg_id)
                            except Exception as e:
                                await session.rollback()
                                logger.error(f"Error processing risk message {msg_id}: {e}")

        except asyncio.CancelledError:
            break
        except Exception as e:
            logger.error(f"Error in risk worker loop: {e}")
            await asyncio.sleep(1.0)

    await redis_client.close()


if __name__ == "__main__":
    asyncio.run(run_risk_scoring_worker())
