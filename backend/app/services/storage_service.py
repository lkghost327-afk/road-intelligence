import logging
from datetime import timedelta
from typing import Optional, Tuple
import uuid

logger = logging.getLogger(__name__)


class StorageService:
    def __init__(self):
        self.client = None
        self._init_client()

    def _init_client(self):
        try:
            from minio import Minio
            from app.config import settings

            self.client = Minio(
                endpoint=settings.MINIO_ENDPOINT,
                access_key=settings.MINIO_ROOT_USER,
                secret_key=settings.MINIO_ROOT_PASSWORD,
                secure=settings.MINIO_SECURE
            )
            # Ensure bucket exists if connection succeeds
            try:
                if not self.client.bucket_exists(settings.MINIO_BUCKET_NAME):
                    self.client.make_bucket(settings.MINIO_BUCKET_NAME)
            except Exception as e:
                logger.warning(f"Could not verify/create MinIO bucket at startup: {e}")
        except Exception as e:
            logger.warning(f"MinIO client initialization failed (will use fallback mock URLs): {e}")
            self.client = None

    def generate_presigned_upload_url(
        self,
        event_id: str,
        content_type: str = "video/mp4",
        expires_seconds: int = 300
    ) -> Tuple[str, str]:
        """
        Generates a pre-signed PUT URL for uploading evidence video.
        Returns: (presigned_url, object_key)
        """
        from app.config import settings

        rand_suffix = uuid.uuid4().hex[:8]
        object_key = f"evidence/{event_id}/clip_{rand_suffix}.mp4"

        if self.client:
            try:
                url = self.client.get_presigned_url(
                    "PUT",
                    settings.MINIO_BUCKET_NAME,
                    object_key,
                    expires=timedelta(seconds=expires_seconds)
                )
                return url, object_key
            except Exception as e:
                logger.warning(f"Error generating presigned URL from MinIO: {e}")

        # Fallback URL if MinIO is not immediately reachable in local testing
        scheme = "https" if settings.MINIO_SECURE else "http"
        fallback_url = f"{scheme}://{settings.MINIO_ENDPOINT}/{settings.MINIO_BUCKET_NAME}/{object_key}?signature=mock_presigned_{uuid.uuid4().hex}"
        return fallback_url, object_key


storage_service = StorageService()
