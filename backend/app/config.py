import os
from typing import List
from pydantic_settings import BaseSettings, SettingsConfigDict
from pydantic import Field


class Settings(BaseSettings):
    PROJECT_NAME: str = "Road Safety Intelligence Platform"
    API_V1_STR: str = "/api/v1"
    ENVIRONMENT: str = "development"

    # Database
    DATABASE_URL: str = Field(
        default="postgresql+asyncpg://road:secret@localhost:5432/roaddb",
        description="Async database connection string"
    )
    SYNC_DATABASE_URL: str = Field(
        default="postgresql://road:secret@localhost:5432/roaddb",
        description="Sync database connection string"
    )

    # Redis
    REDIS_URL: str = "redis://localhost:6379/0"

    # MinIO / S3
    MINIO_ENDPOINT: str = "localhost:9000"
    MINIO_ROOT_USER: str = "admin"
    MINIO_ROOT_PASSWORD: str = "secret"
    MINIO_BUCKET_NAME: str = "road-evidence"
    MINIO_SECURE: bool = False

    # CORS
    CORS_ORIGINS: List[str] = [
        "http://localhost:3000",
        "http://localhost:5173",
        "http://localhost:8000",
        "http://127.0.0.1:3000",
        "http://127.0.0.1:5173",
        "http://127.0.0.1:8000"
    ]

    # Algorithm configuration (Deliverables 5 & 8)
    ALGORITHM_VERSION: int = 1
    CONFIDENCE_THRESHOLD_VERIFIED: float = 0.70
    REPORT_COUNT_VERIFIED: int = 3
    OUTDATED_TTL_DAYS: int = 30
    NEAR_MISS_HALF_LIFE_DAYS: int = 7
    CLUSTERING_RADIUS_M: float = 15.0
    CLUSTERING_MAX_BEARING_DIFF_DEG: float = 45.0

    # Worker configuration
    OUTBOX_BATCH_SIZE: int = 50
    OUTBOX_POLL_INTERVAL_SECONDS: float = 1.0
    DISPATCHER_RETRY_LIMIT: int = 5
    WORKER_RETRY_LIMIT: int = 5
    WORKER_BLOCK_MS: int = 2000

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore"
    )


settings = Settings()
