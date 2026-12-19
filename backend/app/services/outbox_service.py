import logging
from typing import Dict, Any
from uuid import UUID
from sqlalchemy.ext.asyncio import AsyncSession
from app.models.schema import EventOutbox

logger = logging.getLogger(__name__)


async def enqueue_outbox_record(
    session: AsyncSession,
    event_id: UUID,
    stream_name: str,
    payload: Dict[str, Any]
) -> EventOutbox:
    """
    Inserts a record into event_outbox table within the caller's active transaction.
    Guarantees atomic persistence of the business entity and outbox message.
    """
    outbox_entry = EventOutbox(
        event_id=event_id,
        stream_name=stream_name,
        payload=payload,
        dispatched=False,
        retry_count=0
    )
    session.add(outbox_entry)
    await session.flush()
    logger.info(f"Enqueued outbox entry {outbox_entry.outbox_id} for event {event_id} on stream {stream_name}")
    return outbox_entry
