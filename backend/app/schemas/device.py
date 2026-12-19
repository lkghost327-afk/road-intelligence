import uuid
from typing import Optional
from pydantic import BaseModel, Field


class DeviceRegisterRequest(BaseModel):
    device_id: Optional[uuid.UUID] = Field(None, description="Optional client-provided device UUID")
    platform: str = Field("android", description="Operating system platform: android, ios, backend")
    model: Optional[str] = Field(None, description="Hardware model, e.g. SM-M307F")
    os_version: Optional[str] = Field(None, description="OS version or API level, e.g. Android 11 / API 30")
    user_id: Optional[uuid.UUID] = Field(None, description="Optional owning user ID")


class DeviceRegisterResponse(BaseModel):
    device_id: str
    user_id: str
    platform: str
    model: Optional[str] = None
    os_version: Optional[str] = None
    created_at: str
    status: str = "registered"


class FcmTokenRequest(BaseModel):
    fcm_token: str = Field(..., min_length=10, description="Firebase Cloud Messaging push token")


class DeviceHeartbeatRequest(BaseModel):
    lat: float = Field(..., ge=-90.0, le=90.0)
    lon: float = Field(..., ge=-180.0, le=180.0)
    bearing: Optional[float] = Field(None, ge=0.0, le=360.0)


class DeviceHeartbeatResponse(BaseModel):
    device_id: str
    status: str = "active"
    session_id: str
    updated_at: str
