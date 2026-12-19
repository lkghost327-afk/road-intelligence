import pytest
import uuid
from unittest.mock import AsyncMock, MagicMock
from httpx import AsyncClient, ASGITransport
from app.main import app
from app.db.session import get_db


@pytest.mark.asyncio
async def test_device_registration_endpoint():
    mock_db = AsyncMock()
    # Mock user query returning None, then get returning None (creates new)
    mock_result = MagicMock()
    mock_result.scalar_one_or_none.return_value = None
    mock_db.execute.return_value = mock_result
    mock_db.get.return_value = None

    app.dependency_overrides[get_db] = lambda: mock_db
    try:
        async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
            dev_id = str(uuid.uuid4())
            payload = {
                "device_id": dev_id,
                "platform": "android",
                "model": "SM-M307F",
                "os_version": "Android 11 / API 30"
            }
            res = await client.post("/api/v1/devices/register", json=payload)
            assert res.status_code == 201
            data = res.json()
            assert data["device_id"] == dev_id
            assert data["platform"] == "android"
            assert data["status"] == "registered"
    finally:
        app.dependency_overrides.clear()


@pytest.mark.asyncio
async def test_fcm_token_validation():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
        dev_id = str(uuid.uuid4())
        # Too short FCM token
        res_bad = await client.post(f"/api/v1/devices/{dev_id}/fcm-token", json={"fcm_token": "abc"})
        assert res_bad.status_code == 422
