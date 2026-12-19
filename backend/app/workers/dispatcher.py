import asyncio
import json
import logging
from sqlalchemy import select, update
from sqlalchemy.ext.asyncio import AsyncSession
import redis.asyncio as aioredis

from app.config import settings
from app.db.session import AsyncSessionLocal
from app.models.schema import EventOutbox

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] [Dispatcher]: %(message)s")
logger = logging.getLogger("dispatcher")


async def run_dispatcher():
    logger.info("Starting Transactional Outbox Dispatcher...")
    redis_client = aioredis.from_url(settings.REDIS_URL, decode_responses=True)

    while True:
        try:
            async with AsyncSessionLocal() as session:
                # Query undispatched outbox records
                query = (
                    select(EventOutbox)
                    .where(EventOutbox.dispatched == False)
                    .order_by(EventOutbox.created_at.asc())
                    .limit(settings.OUTBOX_BATCH_SIZE)
                )
                result = await session.execute(query)
                records = result.scalars().all()

                if records:
                    logger.info(f"Discovered {len(records)} undispatched outbox records.")

                for record in records:
                    try:
                        # Publish payload to Redis Stream
                        stream_msg = {
                            "outbox_id": str(record.outbox_id),
                            "event_id": str(record.event_id),
                            "payload": json.dumps(record.payload)
                        }
                        await redis_client.xadd(record.stream_name, stream_msg)

                        # Mark as dispatched
                        record.dispatched = True
                        await session.commit()
                        logger.info(f"Dispatched outbox_id={record.outbox_id} to stream={record.stream_name}")

                    except Exception as err:
                        logger.error(f"Failed to dispatch outbox_id={record.outbox_id}: {err}")
                        await session.rollback()
                        try:
                            await session.execute(
                                update(EventOutbox)
                                .where(EventOutbox.outbox_id == record.outbox_id)
                                .values(retry_count=EventOutbox.retry_count + 1)
                            )
                            await session.commit()
                        except Exception as update_err:
                            logger.error(f"Failed to increment retry count for outbox_id={record.outbox_id}: {update_err}")
                            await session.rollback()

            await asyncio.sleep(settings.OUTBOX_POLL_INTERVAL_SECONDS)

        except asyncio.CancelledError:
            logger.info("Dispatcher task cancelled. Shutting down...")
            break
        except Exception as e:
            logger.error(f"Unexpected error in dispatcher loop: {e}")
            await asyncio.sleep(settings.OUTBOX_POLL_INTERVAL_SECONDS * 2)

    await redis_client.close()


if __name__ == "__main__":
    asyncio.run(run_dispatcher())
