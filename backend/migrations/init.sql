-- Database Initialisation Schema for Road Safety Intelligence Platform
-- Compliant with Deliverables 6 & 8

CREATE EXTENSION IF NOT EXISTS "pgcrypto";
CREATE EXTENSION IF NOT EXISTS postgis;

-- 1. users
CREATE TABLE IF NOT EXISTS users (
    user_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    email text NOT NULL,
    display_name text,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    is_active boolean NOT NULL DEFAULT true,
    auth_provider text NOT NULL,
    auth_subject text NOT NULL,
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT uq_users_auth UNIQUE (auth_provider, auth_subject)
);
CREATE INDEX IF NOT EXISTS idx_users_active ON users(is_active);

-- 2. devices
CREATE TABLE IF NOT EXISTS devices (
    device_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    platform text NOT NULL,
    model text,
    os_version text,
    created_at timestamptz NOT NULL DEFAULT now(),
    last_seen timestamptz
);
CREATE INDEX IF NOT EXISTS idx_devices_user ON devices(user_id);

-- 3. device_sessions
CREATE TABLE IF NOT EXISTS device_sessions (
    session_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    device_id uuid NOT NULL REFERENCES devices(device_id) ON DELETE CASCADE,
    geom geography(Point,4326) NOT NULL,
    bearing double precision,
    heartbeat_at timestamptz NOT NULL DEFAULT now(),
    expires_at timestamptz NOT NULL DEFAULT (now() + interval '30 minutes')
);
CREATE INDEX IF NOT EXISTS idx_session_geom ON device_sessions USING GIST (geom);
CREATE INDEX IF NOT EXISTS idx_session_device ON device_sessions(device_id);

-- 4. trips
CREATE TABLE IF NOT EXISTS trips (
    trip_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    device_id uuid NOT NULL REFERENCES devices(device_id) ON DELETE CASCADE,
    start_time timestamptz NOT NULL,
    end_time timestamptz,
    start_geom geography(Point,4326) NOT NULL,
    end_geom geography(Point,4326),
    distance_m double precision,
    CONSTRAINT chk_trips_time CHECK (end_time IS NULL OR end_time > start_time)
);
CREATE INDEX IF NOT EXISTS idx_trips_device_time ON trips(device_id, start_time);

-- 5. road_events
CREATE TABLE IF NOT EXISTS road_events (
    event_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    client_event_id text,
    event_type text NOT NULL,
    device_id uuid REFERENCES devices(device_id) ON DELETE SET NULL,
    trip_id uuid REFERENCES trips(trip_id) ON DELETE SET NULL,
    "timestamp" timestamptz NOT NULL DEFAULT now(),
    geom geography(Point,4326) NOT NULL,
    gps_accuracy_m double precision NOT NULL,
    bearing double precision,
    confidence double precision NOT NULL CHECK (confidence BETWEEN 0 AND 1),
    payload jsonb,
    status text NOT NULL DEFAULT 'PENDING_UPLOAD',
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_events_type_time ON road_events(event_type, "timestamp");
CREATE INDEX IF NOT EXISTS idx_events_geom ON road_events USING GIST (geom);
CREATE UNIQUE INDEX IF NOT EXISTS uq_events_client ON road_events(client_event_id) WHERE client_event_id IS NOT NULL;

-- 6. evidence
CREATE TABLE IF NOT EXISTS evidence (
    evidence_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id uuid NOT NULL REFERENCES road_events(event_id) ON DELETE CASCADE,
    object_key text NOT NULL,
    content_type text NOT NULL,
    size_bytes bigint NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_evidence_event ON evidence(event_id);

-- 7. video_uploads (metadata only)
CREATE TABLE IF NOT EXISTS video_uploads (
    upload_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id uuid NOT NULL REFERENCES road_events(event_id) ON DELETE CASCADE,
    object_key text NOT NULL,
    expires_at timestamptz NOT NULL,
    uploaded_at timestamptz,
    CONSTRAINT uq_video_uploads_event UNIQUE (event_id)
);

-- 8. event_outbox
CREATE TABLE IF NOT EXISTS event_outbox (
    outbox_id bigserial PRIMARY KEY,
    event_id uuid NOT NULL REFERENCES road_events(event_id) ON DELETE CASCADE,
    stream_name text NOT NULL,
    payload jsonb NOT NULL,
    retry_count int NOT NULL DEFAULT 0,
    dispatched boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_event_outbox_stream_event UNIQUE (stream_name, event_id)
);
CREATE INDEX IF NOT EXISTS idx_outbox_undispatched ON event_outbox(dispatched) WHERE dispatched = false;

-- 9. processing_ledger
CREATE TABLE IF NOT EXISTS processing_ledger (
    ledger_id bigserial PRIMARY KEY,
    outbox_id bigint NOT NULL REFERENCES event_outbox(outbox_id) ON DELETE CASCADE,
    worker_group text NOT NULL,
    processed_at timestamptz NOT NULL DEFAULT now(),
    status text NOT NULL DEFAULT 'SUCCESS',
    CONSTRAINT uq_processing_ledger UNIQUE (outbox_id, worker_group)
);

-- 10. hazards
CREATE TABLE IF NOT EXISTS hazards (
    hazard_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    type text NOT NULL,
    geom geography(Point,4326) NOT NULL,
    status text NOT NULL DEFAULT 'NEW',
    first_seen timestamptz NOT NULL DEFAULT now(),
    last_seen timestamptz NOT NULL DEFAULT now(),
    report_count int NOT NULL DEFAULT 0,
    device_count int NOT NULL DEFAULT 0,
    trip_count int NOT NULL DEFAULT 0,
    average_confidence double precision NOT NULL DEFAULT 0 CHECK (average_confidence BETWEEN 0 AND 1),
    gps_uncertainty_m double precision,
    bearing double precision,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT chk_hazards_status CHECK (status IN ('NEW','UNVERIFIED','VERIFIED','OUTDATED','RESOLVED','ARCHIVED'))
);
CREATE INDEX IF NOT EXISTS idx_hazards_geom ON hazards USING GIST (geom);
CREATE INDEX IF NOT EXISTS idx_hazards_status ON hazards(status);
CREATE INDEX IF NOT EXISTS idx_hazards_type_status ON hazards(type, status);

-- 11. hazard_reports
CREATE TABLE IF NOT EXISTS hazard_reports (
    report_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    hazard_id uuid NOT NULL REFERENCES hazards(hazard_id) ON DELETE CASCADE,
    event_id uuid NOT NULL REFERENCES road_events(event_id) ON DELETE CASCADE,
    report_order int NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_hazard_reports_hazard ON hazard_reports(hazard_id);
CREATE INDEX IF NOT EXISTS idx_hazard_reports_event ON hazard_reports(event_id);

-- Sequence for deterministic scoring runs (Deliverable 8)
CREATE SEQUENCE IF NOT EXISTS scoring_run_seq START 1;

-- 12. risk_scores (Includes run_sequence and run_id per Deliverable 8)
CREATE TABLE IF NOT EXISTS risk_scores (
    score_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    hazard_id uuid NOT NULL REFERENCES hazards(hazard_id) ON DELETE CASCADE,
    version int NOT NULL DEFAULT 1,
    run_sequence bigint NOT NULL,
    run_id uuid NOT NULL DEFAULT gen_random_uuid(),
    component_confidence double precision NOT NULL,
    component_density double precision NOT NULL,
    component_recency double precision NOT NULL,
    component_near_miss double precision NOT NULL,
    component_exposure double precision NOT NULL,
    component_severity double precision NOT NULL,
    final_score int NOT NULL,
    calculated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_risk_scores_hazard_version_run UNIQUE (hazard_id, version, run_sequence)
);
CREATE INDEX IF NOT EXISTS idx_risk_hazard ON risk_scores(hazard_id);
CREATE INDEX IF NOT EXISTS idx_risk_run_seq ON risk_scores(run_sequence);

-- 13. notifications
CREATE TABLE IF NOT EXISTS notifications (
    notification_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    hazard_id uuid NOT NULL REFERENCES hazards(hazard_id) ON DELETE CASCADE,
    device_id uuid NOT NULL REFERENCES devices(device_id) ON DELETE CASCADE,
    fcm_token text NOT NULL,
    payload jsonb NOT NULL,
    sent_at timestamptz,
    status text NOT NULL DEFAULT 'PENDING',
    retry_count int NOT NULL DEFAULT 0,
    CONSTRAINT chk_notifications_status CHECK (status IN ('PENDING','SENT','FAILED'))
);
CREATE INDEX IF NOT EXISTS idx_notifications_hazard ON notifications(hazard_id);
CREATE INDEX IF NOT EXISTS idx_notifications_status ON notifications(status);

-- 14. near_miss_clusters
CREATE TABLE IF NOT EXISTS near_miss_clusters (
    cluster_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    type text NOT NULL,
    geom geography(Point,4326) NOT NULL,
    first_seen timestamptz NOT NULL DEFAULT now(),
    last_seen timestamptz NOT NULL DEFAULT now(),
    event_count int NOT NULL DEFAULT 0,
    average_ttc double precision,
    average_pet double precision,
    confidence double precision CHECK (confidence BETWEEN 0 AND 1)
);
CREATE INDEX IF NOT EXISTS idx_nm_clusters_geom ON near_miss_clusters USING GIST (geom);

-- 15. audit_logs
CREATE TABLE IF NOT EXISTS audit_logs (
    log_id bigserial PRIMARY KEY,
    user_id uuid REFERENCES users(user_id),
    device_id uuid REFERENCES devices(device_id),
    action text NOT NULL,
    details jsonb,
    occurred_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_audit_occurred ON audit_logs(occurred_at);
CREATE INDEX IF NOT EXISTS idx_audit_user ON audit_logs(user_id);

-- 16. road_segments (Deliverable 8)
CREATE TABLE IF NOT EXISTS road_segments (
    segment_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    road_name text NOT NULL,
    length_km double precision NOT NULL CHECK (length_km > 0),
    geom geography(LineString,4326),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_road_segments_geom ON road_segments USING GIST (geom);

-- 17. segment_hazards (Deliverable 8)
CREATE TABLE IF NOT EXISTS segment_hazards (
    segment_id uuid NOT NULL REFERENCES road_segments(segment_id) ON DELETE CASCADE,
    hazard_id  uuid NOT NULL REFERENCES hazards(hazard_id) ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (segment_id, hazard_id)
);

-- 18. segment_nearmiss (Deliverable 8)
CREATE TABLE IF NOT EXISTS segment_nearmiss (
    segment_id uuid NOT NULL REFERENCES road_segments(segment_id) ON DELETE CASCADE,
    cluster_id uuid NOT NULL REFERENCES near_miss_clusters(cluster_id) ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (segment_id, cluster_id)
);

-- 19. road_segment_scores (Deliverable 8)
CREATE TABLE IF NOT EXISTS road_segment_scores (
    score_id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    segment_id uuid NOT NULL REFERENCES road_segments(segment_id) ON DELETE CASCADE,
    version int NOT NULL DEFAULT 1,
    run_sequence bigint NOT NULL,
    run_id uuid NOT NULL DEFAULT gen_random_uuid(),
    hazard_density double precision NOT NULL,
    near_miss_density double precision NOT NULL,
    conv_hazard double precision NOT NULL,
    conv_near_miss double precision NOT NULL,
    segment_score double precision NOT NULL,
    calculated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_road_seg_score_segment_version_run UNIQUE (segment_id, version, run_sequence)
);
CREATE INDEX IF NOT EXISTS idx_segment_scores_segment ON road_segment_scores(segment_id);

-- 20. event_assessments (Deliverable 8)
CREATE TABLE IF NOT EXISTS event_assessments (
    assessment_id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id               uuid NOT NULL REFERENCES road_events(event_id) ON DELETE CASCADE,
    version                int NOT NULL DEFAULT 1,
    run_sequence           bigint NOT NULL,
    run_id                 uuid NOT NULL DEFAULT gen_random_uuid(),
    event_type             text NOT NULL CHECK (event_type IN ('PHYSICAL', 'NEAR_MISS')),
    severity               double precision NOT NULL CHECK (severity BETWEEN 0 AND 1),
    confidence             double precision NOT NULL CHECK (confidence BETWEEN 0 AND 1),
    gps_quality            double precision NOT NULL CHECK (gps_quality BETWEEN 0 AND 1),
    source_reliability     double precision NOT NULL DEFAULT 1.0 CHECK (source_reliability BETWEEN 0 AND 1),
    ttc_seconds            double precision CHECK (ttc_seconds >= 0),
    pet_seconds            double precision CHECK (pet_seconds >= 0),
    trajectory_confidence  double precision CHECK (trajectory_confidence BETWEEN 0 AND 1),
    type_severity_factor   double precision CHECK (type_severity_factor BETWEEN 0 AND 1),
    event_evidence_score   double precision NOT NULL CHECK (event_evidence_score BETWEEN 0 AND 1),
    calculated_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_event_assessment_event_ver_run UNIQUE (event_id, version, run_sequence)
);
CREATE INDEX IF NOT EXISTS idx_event_assessments_event ON event_assessments(event_id);

-- Views (Deliverable 8)
CREATE OR REPLACE VIEW current_hazard_score AS
SELECT DISTINCT ON (hazard_id)
    hazard_id,
    final_score,
    calculated_at,
    run_id,
    run_sequence
FROM risk_scores
ORDER BY hazard_id, run_sequence DESC, calculated_at DESC;

CREATE OR REPLACE VIEW current_road_segment_score AS
SELECT DISTINCT ON (segment_id)
    segment_id,
    segment_score,
    calculated_at,
    run_id,
    run_sequence
FROM road_segment_scores
ORDER BY segment_id, run_sequence DESC, calculated_at DESC;
