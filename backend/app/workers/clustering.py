import asyncio
import json
import logging
import uuid
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
import redis.asyncio as aioredis

from app.config import settings
from app.db.session import AsyncSessionLocal
from app.models.schema import RoadEvent, ProcessingLedger, EventOutbox
from app.services.clustering import associate_or_create_hazard
from app.services.outbox_service import enqueue_outbox_record

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] [Worker-Clustering]: %(message)s")
logger = logging.getLogger("worker_clustering")

STREAM_NAME = "road_events:stage1"
CONSUMER_GROUP = "clustering"
CONSUMER_NAME = f"clustering_worker_{uuid.uuid4().hex[:6]}"


async def init_consumer_group(redis_client):
    try:
        await redis_client.xgroup_create(STREAM_NAME, CONSUMER_GROUP, id="0", mkstream=True)
        logger.info(f"Created consumer group '{CONSUMER_GROUP}' on '{STREAM_NAME}'")
    except Exception as e:
        if "BUSYGROUP" in str(e):
            logger.info(f"Consumer group '{CONSUMER_GROUP}' already exists.")
        else:
            logger.warning(f"Consumer group initialization notice: {e}")


async def process_clustering_message(session: AsyncSession, msg_data: dict) -> bool:
    outbox_id = int(msg_data["outbox_id"])
    event_id = uuid.UUID(msg_data["event_id"])
    payload = json.loads(msg_data["payload"])

    # 1. Idempotency check using processing_ledger
    ledger_chk = await session.execute(
        select(ProcessingLedger).where(
            ProcessingLedger.outbox_id == outbox_id,
            ProcessingLedger.worker_group == CONSUMER_GROUP
        )
    )
    if ledger_chk.scalar_one_or_none():
        logger.info(f"Outbox ID {outbox_id} already processed by {CONSUMER_GROUP}. Skipping.")
        return True

    # 2. Fetch the RoadEvent entity
    event = await session.get(RoadEvent, event_id)
    if not event:
        logger.error(f"RoadEvent {event_id} not found in database. Cannot cluster.")
        return False

    # 3. Associate with existing hazard or create new
    hazard, is_new = await associate_or_create_hazard(session, event)

    # 4. Record ledger entry
    ledger = ProcessingLedger(
        outbox_id=outbox_id,
        worker_group=CONSUMER_GROUP,
        status="SUCCESS"
    )
    session.add(ledger)

    # 5. Insert next stage outbox record in the SAME transaction (Deliverable 5 §5)
    await enqueue_outbox_record(
        session=session,
        event_id=event.event_id,
        stream_name="road_events:stage2",
        payload={
            "hazard_id": str(hazard.hazard_id),
            "event_id": str(event.event_id),
            "event_type": event.event_type,
            "confidence": event.confidence,
            "gps_accuracy_m": event.gps_accuracy_m,
            "severity": (event.payload or {}).get("severity", 0.5)
        }
    )

    await session.commit()
    logger.info(f"Successfully clustered event {event_id} -> hazard {hazard.hazard_id} (is_new={is_new})")
    return True


async def run_clustering_worker():
    logger.info(f"Starting Stage 1 Clustering Worker ({CONSUMER_NAME})...")
    redis_client = aioredis.from_url(settings.REDIS_URL, decode_responses=True)
    await init_consumer_group(redis_client)

    while True:
        try:
            # Read from group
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
                                success = await process_clustering_message(session, msg_data)
                                if success:
                                    await redis_client.xack(STREAM_NAME, CONSUMER_GROUP, msg_id)
                            except Exception as e:
                                await session.rollback()
                                logger.error(f"Error processing message {msg_id}: {e}")

            # Periodic XAUTOCLAIM recovery for pending messages (Deliverable 5 §5)
            try:
                autoclaim_res = await redis_client.xautoclaim(
                    STREAM_NAME,
                    CONSUMER_GROUP,
                    CONSUMER_NAME,
                    min_idle_time=300000,  # 5 minutes
                    count=10
                )
                if autoclaim_res and len(autoclaim_res) > 1 and autoclaim_res[1]:
                    logger.info(f"Auto-claimed {len(autoclaim_res[1])} pending messages.")
            except Exception as ac_err:
                pass

        except asyncio.CancelledError:
            break
        except Exception as e:
            logger.error(f"Error in clustering worker loop: {e}")
            await asyncio.sleep(1.0)

    await redis_client.close()


if __name__ == "__main__":
    asyncio.run(run_clustering_worker())
