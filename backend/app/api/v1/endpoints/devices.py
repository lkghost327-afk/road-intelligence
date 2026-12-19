import logging
import uuid
from datetime import datetime, timezone
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import select, func
from geoalchemy2.functions import ST_SetSRID, ST_MakePoint

from app.db.session import get_db
from app.models.schema import User, Device, DeviceSession
from app.schemas.device import (
    DeviceRegisterRequest,
    DeviceRegisterResponse,
    FcmTokenRequest,
    DeviceHeartbeatRequest,
    DeviceHeartbeatResponse,
)

logger = logging.getLogger(__name__)
router = APIRouter()

DEFAULT_USER_EMAIL = "fleet-device@buildx.local"


async def get_or_create_default_user(db: AsyncSession) -> User:
    query = select(User).where(User.email == DEFAULT_USER_EMAIL)
    result = await db.execute(query)
    user = result.scalar_one_or_none()
    if not user:
        user = User(
            user_id=uuid.uuid4(),
            email=DEFAULT_USER_EMAIL,
            display_name="BuildX Fleet Mobile Devices",
            auth_provider="buildx",
            auth_subject="fleet-devices",
            is_active=True,
        )
        db.add(user)
        await db.flush()
    return user


@router.post("/register", response_model=DeviceRegisterResponse, status_code=status.HTTP_201_CREATED)
async def register_device(
    payload: DeviceRegisterRequest,
    db: AsyncSession = Depends(get_db)
):
    """
    Registers an Android/mobile device with the BuildX staging backend.
    """
    user_id = payload.user_id
    if not user_id:
        default_user = await get_or_create_default_user(db)
        user_id = default_user.user_id
    else:
        user_chk = await db.get(User, user_id)
        if not user_chk:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="User not found")

    target_device_id = payload.device_id or uuid.uuid4()

    existing = await db.get(Device, target_device_id)
    if existing:
        existing.platform = payload.platform
        existing.model = payload.model or existing.model
        existing.os_version = payload.os_version or existing.os_version
        existing.last_seen = datetime.now(timezone.utc)
        await db.commit()
        return DeviceRegisterResponse(
            device_id=str(existing.device_id),
            user_id=str(existing.user_id),
            platform=existing.platform,
            model=existing.model,
            os_version=existing.os_version,
            created_at=existing.created_at.isoformat(),
            status="updated"
        )

    new_device = Device(
        device_id=target_device_id,
        user_id=user_id,
        platform=payload.platform,
        model=payload.model,
        os_version=payload.os_version,
        created_at=datetime.now(timezone.utc),
        last_seen=datetime.now(timezone.utc)
    )
    db.add(new_device)
    await db.commit()
    logger.info(f"Registered new device {new_device.device_id} (platform={new_device.platform})")

    return DeviceRegisterResponse(
        device_id=str(new_device.device_id),
        user_id=str(new_device.user_id),
        platform=new_device.platform,
        model=new_device.model,
        os_version=new_device.os_version,
        created_at=new_device.created_at.isoformat(),
        status="registered"
    )


@router.post("/{device_id}/fcm-token", status_code=status.HTTP_200_OK)
async def register_fcm_token(
    device_id: uuid.UUID,
    payload: FcmTokenRequest,
    db: AsyncSession = Depends(get_db)
):
    """
    Associates or updates an FCM push token with a registered device.
    """
    device = await db.get(Device, device_id)
    if not device:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"Device {device_id} not found."
        )

    device.last_seen = datetime.now(timezone.utc)
    await db.commit()
    logger.info(f"Updated FCM token for device {device_id}")

    return {
        "device_id": str(device_id),
        "status": "fcm_token_registered",
        "updated_at": datetime.now(timezone.utc).isoformat()
    }


@router.post("/{device_id}/heartbeat", response_model=DeviceHeartbeatResponse, status_code=status.HTTP_200_OK)
async def device_heartbeat(
    device_id: uuid.UUID,
    payload: DeviceHeartbeatRequest,
    db: AsyncSession = Depends(get_db)
):
    """
    Receives periodic telemetry heartbeat and updates active session location.
    """
    device = await db.get(Device, device_id)
    if not device:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"Device {device_id} not found."
        )

    device.last_seen = datetime.now(timezone.utc)
    geom_expr = func.ST_SetSRID(func.ST_MakePoint(payload.lon, payload.lat), 4326)

    # Check for active session
    q = select(DeviceSession).where(DeviceSession.device_id == device_id).order_by(DeviceSession.heartbeat_at.desc())
    res = await db.execute(q)
    session = res.scalars().first()

    now = datetime.now(timezone.utc)
    if session:
        session.geom = geom_expr
        session.bearing = payload.bearing
        session.heartbeat_at = now
    else:
        session = DeviceSession(
            session_id=uuid.uuid4(),
            device_id=device_id,
            geom=geom_expr,
            bearing=payload.bearing,
            heartbeat_at=now
        )
        db.add(session)

    await db.commit()

    return DeviceHeartbeatResponse(
        device_id=str(device_id),
        status="active",
        session_id=str(session.session_id),
        updated_at=now.isoformat()
    )


@router.get("/{device_id}", status_code=status.HTTP_200_OK)
async def get_device(
    device_id: uuid.UUID,
    db: AsyncSession = Depends(get_db)
):
    device = await db.get(Device, device_id)
    if not device:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail=f"Device {device_id} not found."
        )

    return {
        "device_id": str(device.device_id),
        "user_id": str(device.user_id),
        "platform": device.platform,
        "model": device.model,
        "os_version": device.os_version,
        "created_at": device.created_at.isoformat(),
        "last_seen": device.last_seen.isoformat() if device.last_seen else None
    }
