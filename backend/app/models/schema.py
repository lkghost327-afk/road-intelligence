import uuid
from datetime import datetime
from typing import Optional, List
from sqlalchemy import (
    Column, String, Boolean, DateTime, ForeignKey, Integer, BigInteger,
    Float, CheckConstraint, UniqueConstraint, Index, func, text
)
from sqlalchemy.dialects.postgresql import UUID, JSONB
from sqlalchemy.orm import relationship
from geoalchemy2 import Geography
from app.db.session import Base


class User(Base):
    __tablename__ = "users"

    user_id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    email = Column(String, unique=True, nullable=False)
    display_name = Column(String, nullable=True)
    created_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now())
    updated_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now(), onupdate=func.now())
    is_active = Column(Boolean, nullable=False, default=True)
    auth_provider = Column(String, nullable=False)
    auth_subject = Column(String, nullable=False)

    __table_args__ = (
        UniqueConstraint("auth_provider", "auth_subject", name="uq_users_auth"),
        Index("idx_users_active", "is_active"),
    )

    devices = relationship("Device", back_populates="user", cascade="all, delete-orphan")


class Device(Base):
    __tablename__ = "devices"

    device_id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    user_id = Column(UUID(as_uuid=True), ForeignKey("users.user_id", ondelete="CASCADE"), nullable=False)
    platform = Column(String, nullable=False)
    model = Column(String, nullable=True)
    os_version = Column(String, nullable=True)
    created_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now())
    last_seen = Column(DateTime(timezone=True), nullable=True)

    user = relationship("User", back_populates="devices")
    sessions = relationship("DeviceSession", back_populates="device", cascade="all, delete-orphan")
    trips = relationship("Trip", back_populates="device", cascade="all, delete-orphan")

    __table_args__ = (
        Index("idx_devices_user", "user_id"),
    )


class DeviceSession(Base):
    __tablename__ = "device_sessions"

    session_id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    device_id = Column(UUID(as_uuid=True), ForeignKey("devices.device_id", ondelete="CASCADE"), nullable=False)
    geom = Column(Geography(geometry_type="POINT", srid=4326), nullable=False)
    bearing = Column(Float, nullable=True)
    heartbeat_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now())
    expires_at = Column(DateTime(timezone=True), nullable=False, server_default=text("now() + interval '30 minutes'"))

    device = relationship("Device", back_populates="sessions")

    __table_args__ = (
        Index("idx_session_device", "device_id"),
    )


class Trip(Base):
    __tablename__ = "trips"

    trip_id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    device_id = Column(UUID(as_uuid=True), ForeignKey("devices.device_id", ondelete="CASCADE"), nullable=False)
    start_time = Column(DateTime(timezone=True), nullable=False)
    end_time = Column(DateTime(timezone=True), nullable=True)
    start_geom = Column(Geography(geometry_type="POINT", srid=4326), nullable=False)
    end_geom = Column(Geography(geometry_type="POINT", srid=4326), nullable=True)
    distance_m = Column(Float, nullable=True)

    device = relationship("Device", back_populates="trips")

    __table_args__ = (
        CheckConstraint("end_time IS NULL OR end_time > start_time", name="chk_trips_time"),
        Index("idx_trips_device_time", "device_id", "start_time"),
    )


class RoadEvent(Base):
    __tablename__ = "road_events"

    event_id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    client_event_id = Column(String, nullable=True)
    event_type = Column(String, nullable=False)
    device_id = Column(UUID(as_uuid=True), ForeignKey("devices.device_id", ondelete="SET NULL"), nullable=True)
    trip_id = Column(UUID(as_uuid=True), ForeignKey("trips.trip_id", ondelete="SET NULL"), nullable=True)
    timestamp = Column(DateTime(timezone=True), nullable=False, server_default=func.now())
    geom = Column(Geography(geometry_type="POINT", srid=4326), nullable=False)
    gps_accuracy_m = Column(Float, nullable=False)
    bearing = Column(Float, nullable=True)
    confidence = Column(Float, nullable=False)
    payload = Column(JSONB, nullable=True)
    status = Column(String, nullable=False, default="PENDING_UPLOAD")
    created_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now())
    updated_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now(), onupdate=func.now())

    evidence = relationship("Evidence", back_populates="event", cascade="all, delete-orphan", uselist=False)
    video_upload = relationship("VideoUpload", back_populates="event", cascade="all, delete-orphan", uselist=False)
    outbox_entries = relationship("EventOutbox", back_populates="event", cascade="all, delete-orphan")
    hazard_reports = relationship("HazardReport", back_populates="event")
    assessments = relationship("EventAssessment", back_populates="event")

    __table_args__ = (
        CheckConstraint("confidence >= 0 AND confidence <= 1", name="chk_event_confidence"),
        Index("idx_events_type_time", "event_type", "timestamp"),
        Index("uq_events_client", "client_event_id", unique=True, postgresql_where=text("client_event_id IS NOT NULL")),
    )

    @property
    def classification_source(self) -> str:
        if self.payload and isinstance(self.payload, dict):
            src = self.payload.get("classification_source") or self.payload.get("source")
            if src:
                return str(src).upper()
        return "CAMERA_AI"

    @property
    def is_diagnostic(self) -> bool:
        if self.payload and isinstance(self.payload, dict):
            if self.payload.get("is_diagnostic") is True:
                return True
            src = str(self.payload.get("source", "")).upper()
            return src in ("DIAGNOSTIC", "SIMULATOR")
        return False

    @property
    def is_simulated(self) -> bool:
        if self.payload and isinstance(self.payload, dict):
            src = str(self.payload.get("source", "")).upper()
            return src == "SIMULATOR"
        return False


class Evidence(Base):
    __tablename__ = "evidence"

    evidence_id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    event_id = Column(UUID(as_uuid=True), ForeignKey("road_events.event_id", ondelete="CASCADE"), nullable=False)
    object_key = Column(String, nullable=False)
    content_type = Column(String, nullable=False)
    size_bytes = Column(BigInteger, nullable=False)
    created_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now())

    event = relationship("RoadEvent", back_populates="evidence")

    __table_args__ = (
        Index("idx_evidence_event", "event_id"),
    )


class VideoUpload(Base):
    __tablename__ = "video_uploads"

    upload_id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    event_id = Column(UUID(as_uuid=True), ForeignKey("road_events.event_id", ondelete="CASCADE"), nullable=False, unique=True)
    object_key = Column(String, nullable=False)
    expires_at = Column(DateTime(timezone=True), nullable=False)
    uploaded_at = Column(DateTime(timezone=True), nullable=True)

    event = relationship("RoadEvent", back_populates="video_upload")


class EventOutbox(Base):
    __tablename__ = "event_outbox"

    outbox_id = Column(BigInteger, primary_key=True, autoincrement=True)
    event_id = Column(UUID(as_uuid=True), ForeignKey("road_events.event_id", ondelete="CASCADE"), nullable=False)
    stream_name = Column(String, nullable=False)
    payload = Column(JSONB, nullable=False)
    retry_count = Column(Integer, nullable=False, default=0)
    dispatched = Column(Boolean, nullable=False, default=False)
    created_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now())
    updated_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now(), onupdate=func.now())

    event = relationship("RoadEvent", back_populates="outbox_entries")
    ledger_entries = relationship("ProcessingLedger", back_populates="outbox")

    __table_args__ = (
        UniqueConstraint("stream_name", "event_id", name="uq_event_outbox_stream_event"),
        Index("idx_outbox_undispatched", "dispatched", postgresql_where=text("dispatched = false")),
    )


class ProcessingLedger(Base):
    __tablename__ = "processing_ledger"

    ledger_id = Column(BigInteger, primary_key=True, autoincrement=True)
    outbox_id = Column(BigInteger, ForeignKey("event_outbox.outbox_id", ondelete="CASCADE"), nullable=False)
    worker_group = Column(String, nullable=False)
    processed_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now())
    status = Column(String, nullable=False, default="SUCCESS")

    outbox = relationship("EventOutbox", back_populates="ledger_entries")

    __table_args__ = (
        UniqueConstraint("outbox_id", "worker_group", name="uq_processing_ledger"),
    )


class Hazard(Base):
    __tablename__ = "hazards"

    hazard_id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    type = Column(String, nullable=False)
    geom = Column(Geography(geometry_type="POINT", srid=4326), nullable=False)
    status = Column(String, nullable=False, default="NEW")
    first_seen = Column(DateTime(timezone=True), nullable=False, server_default=func.now())
    last_seen = Column(DateTime(timezone=True), nullable=False, server_default=func.now())
    report_count = Column(Integer, nullable=False, default=0)
    device_count = Column(Integer, nullable=False, default=0)
    trip_count = Column(Integer, nullable=False, default=0)
    average_confidence = Column(Float, nullable=False, default=0.0)
    gps_uncertainty_m = Column(Float, nullable=True)
    bearing = Column(Float, nullable=True)
    created_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now())
    updated_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now(), onupdate=func.now())

    reports = relationship("HazardReport", back_populates="hazard", cascade="all, delete-orphan")
    risk_scores = relationship("RiskScore", back_populates="hazard", cascade="all, delete-orphan")
    notifications = relationship("Notification", back_populates="hazard", cascade="all, delete-orphan")

    __table_args__ = (
        CheckConstraint(
            "status IN ('NEW','UNVERIFIED','VERIFIED','OUTDATED','RESOLVED','ARCHIVED')",
            name="chk_hazards_status"
        ),
        CheckConstraint("average_confidence >= 0 AND average_confidence <= 1", name="chk_hazards_avg_confidence"),
        Index("idx_hazards_status", "status"),
        Index("idx_hazards_type_status", "type", "status"),
    )


class HazardReport(Base):
    __tablename__ = "hazard_reports"

    report_id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    hazard_id = Column(UUID(as_uuid=True), ForeignKey("hazards.hazard_id", ondelete="CASCADE"), nullable=False)
    event_id = Column(UUID(as_uuid=True), ForeignKey("road_events.event_id", ondelete="CASCADE"), nullable=False)
    report_order = Column(Integer, nullable=False)
    created_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now())

    hazard = relationship("Hazard", back_populates="reports")
    event = relationship("RoadEvent", back_populates="hazard_reports")

    __table_args__ = (
        Index("idx_hazard_reports_hazard", "hazard_id"),
        Index("idx_hazard_reports_event", "event_id"),
    )


class RiskScore(Base):
    __tablename__ = "risk_scores"

    score_id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    hazard_id = Column(UUID(as_uuid=True), ForeignKey("hazards.hazard_id", ondelete="CASCADE"), nullable=False)
    version = Column(Integer, nullable=False, default=1)
    run_sequence = Column(BigInteger, nullable=False)
    run_id = Column(UUID(as_uuid=True), nullable=False, default=uuid.uuid4)
    component_confidence = Column(Float, nullable=False)
    component_density = Column(Float, nullable=False)
    component_recency = Column(Float, nullable=False)
    component_near_miss = Column(Float, nullable=False)
    component_exposure = Column(Float, nullable=False)
    component_severity = Column(Float, nullable=False)
    final_score = Column(Integer, nullable=False)
    calculated_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now())

    hazard = relationship("Hazard", back_populates="risk_scores")

    __table_args__ = (
        UniqueConstraint("hazard_id", "version", "run_sequence", name="uq_risk_scores_hazard_version_run"),
        Index("idx_risk_hazard", "hazard_id"),
        Index("idx_risk_run_seq", "run_sequence"),
    )


class Notification(Base):
    __tablename__ = "notifications"

    notification_id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    hazard_id = Column(UUID(as_uuid=True), ForeignKey("hazards.hazard_id", ondelete="CASCADE"), nullable=False)
    device_id = Column(UUID(as_uuid=True), ForeignKey("devices.device_id", ondelete="CASCADE"), nullable=False)
    fcm_token = Column(String, nullable=False)
    payload = Column(JSONB, nullable=False)
    sent_at = Column(DateTime(timezone=True), nullable=True)
    status = Column(String, nullable=False, default="PENDING")
    retry_count = Column(Integer, nullable=False, default=0)

    hazard = relationship("Hazard", back_populates="notifications")

    __table_args__ = (
        CheckConstraint("status IN ('PENDING','SENT','FAILED')", name="chk_notifications_status"),
        Index("idx_notifications_hazard", "hazard_id"),
        Index("idx_notifications_status", "status"),
    )


class NearMissCluster(Base):
    __tablename__ = "near_miss_clusters"

    cluster_id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    type = Column(String, nullable=False)
    geom = Column(Geography(geometry_type="POINT", srid=4326), nullable=False)
    first_seen = Column(DateTime(timezone=True), nullable=False, server_default=func.now())
    last_seen = Column(DateTime(timezone=True), nullable=False, server_default=func.now())
    event_count = Column(Integer, nullable=False, default=0)
    average_ttc = Column(Float, nullable=True)
    average_pet = Column(Float, nullable=True)
    confidence = Column(Float, nullable=True)

    __table_args__ = (
        CheckConstraint("confidence IS NULL OR (confidence >= 0 AND confidence <= 1)", name="chk_nm_confidence"),
    )


class AuditLog(Base):
    __tablename__ = "audit_logs"

    log_id = Column(BigInteger, primary_key=True, autoincrement=True)
    user_id = Column(UUID(as_uuid=True), ForeignKey("users.user_id"), nullable=True)
    device_id = Column(UUID(as_uuid=True), ForeignKey("devices.device_id"), nullable=True)
    action = Column(String, nullable=False)
    details = Column(JSONB, nullable=True)
    occurred_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now())

    __table_args__ = (
        Index("idx_audit_occurred", "occurred_at"),
        Index("idx_audit_user", "user_id"),
    )


class RoadSegment(Base):
    __tablename__ = "road_segments"

    segment_id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    road_name = Column(String, nullable=False)
    length_km = Column(Float, nullable=False)
    geom = Column(Geography(geometry_type="LINESTRING", srid=4326), nullable=True)
    created_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now())

    __table_args__ = (
        CheckConstraint("length_km > 0", name="chk_segment_length"),
    )


class SegmentHazard(Base):
    __tablename__ = "segment_hazards"

    segment_id = Column(UUID(as_uuid=True), ForeignKey("road_segments.segment_id", ondelete="CASCADE"), primary_key=True)
    hazard_id = Column(UUID(as_uuid=True), ForeignKey("hazards.hazard_id", ondelete="CASCADE"), primary_key=True)
    created_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now())


class SegmentNearMiss(Base):
    __tablename__ = "segment_nearmiss"

    segment_id = Column(UUID(as_uuid=True), ForeignKey("road_segments.segment_id", ondelete="CASCADE"), primary_key=True)
    cluster_id = Column(UUID(as_uuid=True), ForeignKey("near_miss_clusters.cluster_id", ondelete="CASCADE"), primary_key=True)
    created_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now())


class RoadSegmentScore(Base):
    __tablename__ = "road_segment_scores"

    score_id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    segment_id = Column(UUID(as_uuid=True), ForeignKey("road_segments.segment_id", ondelete="CASCADE"), nullable=False)
    version = Column(Integer, nullable=False, default=1)
    run_sequence = Column(BigInteger, nullable=False)
    run_id = Column(UUID(as_uuid=True), nullable=False, default=uuid.uuid4)
    hazard_density = Column(Float, nullable=False)
    near_miss_density = Column(Float, nullable=False)
    conv_hazard = Column(Float, nullable=False)
    conv_near_miss = Column(Float, nullable=False)
    segment_score = Column(Float, nullable=False)
    calculated_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now())

    __table_args__ = (
        UniqueConstraint("segment_id", "version", "run_sequence", name="uq_road_seg_score_segment_version_run"),
        Index("idx_segment_scores_segment", "segment_id"),
    )


class EventAssessment(Base):
    __tablename__ = "event_assessments"

    assessment_id = Column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    event_id = Column(UUID(as_uuid=True), ForeignKey("road_events.event_id", ondelete="CASCADE"), nullable=False)
    version = Column(Integer, nullable=False, default=1)
    run_sequence = Column(BigInteger, nullable=False)
    run_id = Column(UUID(as_uuid=True), nullable=False, default=uuid.uuid4)
    event_type = Column(String, nullable=False)
    severity = Column(Float, nullable=False)
    confidence = Column(Float, nullable=False)
    gps_quality = Column(Float, nullable=False)
    source_reliability = Column(Float, nullable=False, default=1.0)
    ttc_seconds = Column(Float, nullable=True)
    pet_seconds = Column(Float, nullable=True)
    trajectory_confidence = Column(Float, nullable=True)
    type_severity_factor = Column(Float, nullable=True)
    event_evidence_score = Column(Float, nullable=False)
    calculated_at = Column(DateTime(timezone=True), nullable=False, server_default=func.now())

    event = relationship("RoadEvent", back_populates="assessments")

    __table_args__ = (
        CheckConstraint("event_type IN ('PHYSICAL', 'NEAR_MISS')", name="chk_assessment_type"),
        CheckConstraint("severity >= 0 AND severity <= 1", name="chk_assessment_severity"),
        CheckConstraint("confidence >= 0 AND confidence <= 1", name="chk_assessment_confidence"),
        CheckConstraint("gps_quality >= 0 AND gps_quality <= 1", name="chk_assessment_gps_quality"),
        CheckConstraint("source_reliability >= 0 AND source_reliability <= 1", name="chk_assessment_source_reliability"),
        CheckConstraint("event_evidence_score >= 0 AND event_evidence_score <= 1", name="chk_assessment_score"),
        UniqueConstraint("event_id", "version", "run_sequence", name="uq_event_assessment_event_ver_run"),
        Index("idx_event_assessments_event", "event_id"),
    )
