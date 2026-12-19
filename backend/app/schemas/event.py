from typing import Optional, List, Dict, Any, Literal
from uuid import UUID
from pydantic import BaseModel, Field, field_validator


class GPSLocation(BaseModel):
    lat: float = Field(..., ge=-90.0, le=90.0, description="Latitude in decimal degrees")
    lon: float = Field(..., ge=-180.0, le=180.0, description="Longitude in decimal degrees")
    accuracy: float = Field(..., ge=0.0, description="GPS accuracy in metres")


EventType = Literal[
    "pothole", "crack", "water", "debris", "obstruction", "speed_hump",
    "speed_breaker", "road_damage", "accident", "incident",
    "near_miss_vehicle", "near_miss_pedestrian"
]

EventClassificationSource = Literal[
    "CAMERA_AI",
    "V2V",
    "USER_REPORTED",
    "SENSOR_DERIVED",
    "EXTERNAL_VERIFIED",
    "SIMULATOR",
    "DIAGNOSTIC"
]

EventSource = Literal[
    "CAMERA_AI", "V2V", "USER_REPORTED", "SENSOR_DERIVED", "EXTERNAL_VERIFIED",
    "SIMULATOR", "DIAGNOSTIC", "mobile", "backend", "diagnostic", "simulator"
]


class EventMetadata(BaseModel):
    bbox: Optional[List[float]] = Field(None, min_length=4, max_length=4, description="[x1, y1, x2, y2]")
    device_orientation: Optional[str] = None
    sensor_fusion_confidence: Optional[float] = Field(None, ge=0.0, le=1.0)
    track_id: Optional[int] = None
    trajectory: Optional[List[Dict[str, Any]]] = None
    ttc: Optional[float] = Field(None, ge=0.0, description="Time to collision in seconds")
    pet: Optional[float] = Field(None, ge=0.0, description="Post encroachment time in seconds")
    video_url: Optional[str] = None
    raw_video_snippet: Optional[str] = None
    severity: Optional[float] = Field(None, ge=0.0, le=1.0, description="Hazard severity s_h or s_n")


class RoadEventCreate(BaseModel):
    """
    Standard Road-Event Record (Deliverable 4 Schema v1.0)
    """
    event_id: Optional[UUID] = None
    client_event_id: Optional[str] = None
    source: EventSource = "mobile"
    type: EventType
    confidence: float = Field(..., ge=0.0, le=1.0)
    gps: GPSLocation
    bearing: Optional[float] = Field(None, ge=0.0, le=360.0)
    timestamp: Optional[int] = Field(None, description="UTC epoch milliseconds")
    schema_version: str = "v1.0"
    device_id: Optional[UUID] = None
    trip_id: Optional[UUID] = None
    classification_source: Optional[EventClassificationSource] = None
    is_diagnostic: Optional[bool] = None
    metadata: Optional[EventMetadata] = None


class UploadRequest(BaseModel):
    """
    Request upload endpoint payload (Deliverable 5 §3)
    """
    event_type: EventType
    client_event_id: Optional[str] = None
    device_id: Optional[UUID] = None
    trip_id: Optional[UUID] = None
    gps: GPSLocation
    confidence: float = Field(..., ge=0.0, le=1.0)
    bearing: Optional[float] = Field(None, ge=0.0, le=360.0)
    has_evidence: bool = True
    content_type: str = "video/mp4"
    metadata: Optional[Dict[str, Any]] = None


class UploadResponse(BaseModel):
    event_id: str
    upload_url: Optional[str] = None
    object_key: Optional[str] = None
    status: str = "PENDING_UPLOAD"
    expires_in_seconds: int = 300


class FinaliseResponse(BaseModel):
    event_id: str
    status: str = "queued"
    message: str = "Event accepted for processing"


class RoadEventResponse(BaseModel):
    event_id: str
    client_event_id: Optional[str] = None
    event_type: str
    confidence: float
    lat: float
    lon: float
    gps_accuracy_m: float
    bearing: Optional[float] = None
    status: str
    created_at: str
    payload: Optional[Dict[str, Any]] = None

    model_config = {"from_attributes": True}
