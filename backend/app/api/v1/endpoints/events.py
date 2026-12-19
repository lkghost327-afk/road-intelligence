import logging
import uuid
from typing import Optional, List, Dict, Any
from datetime import datetime, timezone
from fastapi import APIRouter, Depends, HTTPException, status, Query
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import select, func, desc, text, cast
from geoalchemy2 import Geometry
from geoalchemy2.functions import ST_SetSRID, ST_MakePoint

from app.db.session import get_db
from app.models.schema import RoadEvent, VideoUpload, EventOutbox, Evidence
from app.schemas.event import (
    RoadEventCreate, UploadRequest, UploadResponse,
    FinaliseResponse, RoadEventResponse
)
from app.services.storage_service import storage_service
from app.services.outbox_service import enqueue_outbox_record

logger = logging.getLogger(__name__)
router = APIRouter()


@router.post("/upload-request", response_model=UploadResponse, status_code=status.HTTP_201_CREATED)
async def request_upload(
    payload: UploadRequest,
    db: AsyncSession = Depends(get_db)
):
    """
    Step 1 of 3-step evidence upload flow (Deliverable 5 §3).
    Creates a draft road_event row with status PENDING_UPLOAD and generates
    a short-lived pre-signed PUT URL for MinIO.
    """
    event_id = uuid.uuid4()
    upload_url, object_key = storage_service.generate_presigned_upload_url(
        str(event_id),
        content_type=payload.content_type,
        expires_seconds=300
    )

    # PostGIS geometry point: ST_SetSRID(ST_MakePoint(lon, lat), 4326)
    geom_expr = func.ST_SetSRID(func.ST_MakePoint(payload.gps.lon, payload.gps.lat), 4326)

    draft_event = RoadEvent(
        event_id=event_id,
        client_event_id=payload.client_event_id,
        event_type=payload.event_type,
        device_id=payload.device_id,
        trip_id=payload.trip_id,
        timestamp=datetime.now(timezone.utc),
        geom=geom_expr,
        gps_accuracy_m=payload.gps.accuracy,
        bearing=payload.bearing,
        confidence=payload.confidence,
        payload=payload.metadata or {},
        status="PENDING_UPLOAD"
    )
    db.add(draft_event)

    video_meta = VideoUpload(
        event_id=event_id,
        object_key=object_key,
        expires_at=datetime.now(timezone.utc),
    )
    db.add(video_meta)

    await db.commit()
    logger.info(f"Created draft event {event_id} with presigned URL")

    return UploadResponse(
        event_id=str(event_id),
        upload_url=upload_url,
        object_key=object_key,
        status="PENDING_UPLOAD",
        expires_in_seconds=300
    )


@router.post("/{event_id}/finalise", response_model=FinaliseResponse, status_code=status.HTTP_202_ACCEPTED)
async def finalise_event(
    event_id: uuid.UUID,
    payload: RoadEventCreate,
    db: AsyncSession = Depends(get_db)
):
    """
    Step 3 of 3-step evidence upload flow (Deliverable 5 §3).
    Finalises the event, marks it READY, and enqueues an outbox message inside
    the same database transaction.
    """
    query = select(RoadEvent).where(RoadEvent.event_id == event_id)
    result = await db.execute(query)
    event = result.scalar_one_or_none()

    if not event:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"Road event {event_id} not found."
        )

    # Idempotency check: if already READY or PROCESSED, return 200 OK
    if event.status in ["READY", "PROCESSED"]:
        return FinaliseResponse(
            event_id=str(event_id),
            status="queued",
            message="Event already finalized and queued."
        )

    # Update event details from final payload
    event.confidence = payload.confidence
    event.gps_accuracy_m = payload.gps.accuracy
    if payload.bearing is not None:
        event.bearing = payload.bearing
    if payload.metadata:
        current_meta = event.payload or {}
        current_meta.update(payload.metadata.model_dump(exclude_none=True))
        event.payload = current_meta

    event.status = "READY"
    event.updated_at = datetime.now(timezone.utc)

    # Enqueue into transactional outbox within the same transaction!
    await enqueue_outbox_record(
        session=db,
        event_id=event_id,
        stream_name="road_events:stage1",
        payload={
            "event_id": str(event_id),
            "event_type": event.event_type,
            "confidence": event.confidence,
            "gps_accuracy_m": event.gps_accuracy_m,
            "bearing": event.bearing,
            "source": payload.source,
            "metadata": event.payload or {}
        }
    )

    await db.commit()
    logger.info(f"Finalised event {event_id} and atomically created outbox record")

    return FinaliseResponse(
        event_id=str(event_id),
        status="queued",
        message="Event accepted for processing."
    )


@router.post("", response_model=RoadEventResponse, status_code=status.HTTP_201_CREATED)
async def create_event_direct(
    payload: RoadEventCreate,
    db: AsyncSession = Depends(get_db)
):
    """
    Direct single-step event creation for metadata-only events (Deliverable 4 & 5).
    Inserts event with status 'READY' and atomically enqueues transactional outbox message.
    """
    event_id = payload.event_id or uuid.uuid4()

    # Check client_event_id idempotency
    if payload.client_event_id:
        existing = await db.execute(
            select(RoadEvent).where(RoadEvent.client_event_id == payload.client_event_id)
        )
        if existing.scalar_one_or_none():
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail=f"Event with client_event_id {payload.client_event_id} already exists."
            )

    geom_expr = func.ST_SetSRID(func.ST_MakePoint(payload.gps.lon, payload.gps.lat), 4326)

    event_payload = payload.metadata.model_dump(exclude_none=True) if payload.metadata else {}
    event_payload["source"] = payload.classification_source or payload.source
    if payload.is_diagnostic is not None:
        event_payload["is_diagnostic"] = payload.is_diagnostic

    event_record = RoadEvent(
        event_id=event_id,
        client_event_id=payload.client_event_id,
        event_type=payload.type,
        device_id=payload.device_id,
        trip_id=payload.trip_id,
        timestamp=datetime.now(timezone.utc),
        geom=geom_expr,
        gps_accuracy_m=payload.gps.accuracy,
        bearing=payload.bearing,
        confidence=payload.confidence,
        payload=event_payload,
        status="READY"
    )
    db.add(event_record)
    await db.flush()

    # Atomic transactional outbox insertion
    await enqueue_outbox_record(
        session=db,
        event_id=event_id,
        stream_name="road_events:stage1",
        payload={
            "event_id": str(event_id),
            "event_type": payload.type,
            "confidence": payload.confidence,
            "gps_accuracy_m": payload.gps.accuracy,
            "bearing": payload.bearing,
            "source": payload.source,
            "metadata": payload.metadata.model_dump(exclude_none=True) if payload.metadata else {}
        }
    )

    await db.commit()
    logger.info(f"Directly ingested event {event_id} and enqueued outbox record")

    return RoadEventResponse(
        event_id=str(event_id),
        client_event_id=payload.client_event_id,
        event_type=payload.type,
        confidence=payload.confidence,
        lat=payload.gps.lat,
        lon=payload.gps.lon,
        gps_accuracy_m=payload.gps.accuracy,
        bearing=payload.bearing,
        status="READY",
        created_at=event_record.created_at.isoformat(),
        payload=event_record.payload
    )


@router.get("", response_model=List[RoadEventResponse])
async def list_events(
    event_type: Optional[str] = None,
    status_filter: Optional[str] = Query(None, alias="status"),
    limit: int = Query(50, ge=1, le=200),
    offset: int = Query(0, ge=0),
    db: AsyncSession = Depends(get_db)
):
    """
    List road events with optional type/status filters.
    """
    query = select(
        RoadEvent,
        func.ST_Y(cast(RoadEvent.geom, Geometry)).label("lat"),
        func.ST_X(cast(RoadEvent.geom, Geometry)).label("lon")
    ).order_by(desc(RoadEvent.created_at))

    if event_type:
        query = query.where(RoadEvent.event_type == event_type)
    if status_filter:
        query = query.where(RoadEvent.status == status_filter)

    query = query.offset(offset).limit(limit)
    result = await db.execute(query)
    rows = result.all()

    items = []
    for event, lat, lon in rows:
        items.append(RoadEventResponse(
            event_id=str(event.event_id),
            client_event_id=event.client_event_id,
            event_type=event.event_type,
            confidence=event.confidence,
            lat=float(lat) if lat is not None else 0.0,
            lon=float(lon) if lon is not None else 0.0,
            gps_accuracy_m=event.gps_accuracy_m,
            bearing=event.bearing,
            status=event.status,
            created_at=event.created_at.isoformat(),
            payload=event.payload
        ))

    return items


@router.get("/{event_id}", response_model=RoadEventResponse)
async def get_event_detail(
    event_id: uuid.UUID,
    db: AsyncSession = Depends(get_db)
):
    """
    Retrieve individual road event detail.
    """
    query = select(
        RoadEvent,
        func.ST_Y(cast(RoadEvent.geom, Geometry)).label("lat"),
        func.ST_X(cast(RoadEvent.geom, Geometry)).label("lon")
    ).where(RoadEvent.event_id == event_id)

    result = await db.execute(query)
    row = result.first()

    if not row:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"Event {event_id} not found."
        )

    event, lat, lon = row
    return RoadEventResponse(
        event_id=str(event.event_id),
        client_event_id=event.client_event_id,
        event_type=event.event_type,
        confidence=event.confidence,
        lat=float(lat) if lat is not None else 0.0,
        lon=float(lon) if lon is not None else 0.0,
        gps_accuracy_m=event.gps_accuracy_m,
        bearing=event.bearing,
        status=event.status,
        created_at=event.created_at.isoformat(),
        payload=event.payload
    )
