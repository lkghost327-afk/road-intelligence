import asyncio
import json
import logging
import uuid
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
import redis.asyncio as aioredis

from app.config import settings
from app.db.session import AsyncSessionLocal
from app.models.schema import Hazard, Notification, DeviceSession, ProcessingLedger

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] [Worker-Notification]: %(message)s")
logger = logging.getLogger("worker_notify")

STREAM_NAME = "hazard_updates"
CONSUMER_GROUP = "notify"
CONSUMER_NAME = f"notify_worker_{uuid.uuid4().hex[:6]}"


async def init_consumer_group(redis_client):
    try:
        await redis_client.xgroup_create(STREAM_NAME, CONSUMER_GROUP, id="0", mkstream=True)
        logger.info(f"Created consumer group '{CONSUMER_GROUP}' on '{STREAM_NAME}'")
    except Exception as e:
        if "BUSYGROUP" in str(e):
            logger.info(f"Consumer group '{CONSUMER_GROUP}' already exists.")
        else:
            logger.warning(f"Consumer group notice: {e}")


async def process_notification_message(session: AsyncSession, redis_client, msg_data: dict) -> bool:
    outbox_id = int(msg_data["outbox_id"])
    payload = json.loads(msg_data["payload"])
    hazard_id = uuid.UUID(payload["hazard_id"])
    final_score = int(payload.get("final_score", 0))
    category = payload.get("category", "LOW")

    # 1. Idempotency check
    ledger_chk = await session.execute(
        select(ProcessingLedger).where(
            ProcessingLedger.outbox_id == outbox_id,
            ProcessingLedger.worker_group == CONSUMER_GROUP
        )
    )
    if ledger_chk.scalar_one_or_none():
        logger.info(f"Outbox ID {outbox_id} already handled by {CONSUMER_GROUP}. Skipping.")
        return True

    # 2. Check hazard verification status
    hazard = await session.get(Hazard, hazard_id)
    if not hazard:
        logger.error(f"Hazard {hazard_id} not found.")
        return False

    # Advisory notification policy: only VERIFIED hazards in Critical or High category (Deliverables 7 & 8)
    eligible_for_advisory = (hazard.status == "VERIFIED") and (final_score >= 70)

    if eligible_for_advisory:
        logger.info(
            f"Hazard {hazard_id} is VERIFIED with {category} score ({final_score}). "
            f"Queuing advisory notifications."
        )

    # 3. Record ledger entry
    ledger = ProcessingLedger(
        outbox_id=outbox_id,
        worker_group=CONSUMER_GROUP,
        status="SUCCESS"
    )
    session.add(ledger)
    await session.commit()

    # 4. Broadcast to WebSocket pubsub channel for real-time dashboard
    await redis_client.publish("hazard_updates_pubsub", json.dumps({
        "hazard_id": str(hazard_id),
        "type": hazard.type,
        "status": hazard.status,
        "score": final_score,
        "category": category,
        "report_count": hazard.report_count
    }))

    return True


async def run_notification_worker():
    logger.info(f"Starting Stage 3 Notification Worker ({CONSUMER_NAME})...")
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
                                success = await process_notification_message(session, redis_client, msg_data)
                                if success:
                                    await redis_client.xack(STREAM_NAME, CONSUMER_GROUP, msg_id)
                            except Exception as e:
                                await session.rollback()
                                logger.error(f"Error in notification processing {msg_id}: {e}")

        except asyncio.CancelledError:
            break
        except Exception as e:
            logger.error(f"Error in notification worker loop: {e}")
            await asyncio.sleep(1.0)

    await redis_client.close()


if __name__ == "__main__":
    asyncio.run(run_notification_worker())
