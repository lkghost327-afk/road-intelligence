import pytest
import uuid
from httpx import AsyncClient, ASGITransport
from app.main import app
from app.db.session import get_db


@pytest.mark.asyncio
async def test_health_check():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
        response = await client.get("/health")
        assert response.status_code == 200
        data = response.json()
        assert "status" in data
        assert "algorithm_version" in data
        assert data["algorithm_version"] == 1


@pytest.mark.asyncio
async def test_invalid_event_input_rejection():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
        # 1. Invalid confidence > 1.0
        bad_payload = {
            "type": "pothole",
            "confidence": 1.5,
            "gps": {"lat": 12.9716, "lon": 77.5946, "accuracy": 3.0}
        }
        res1 = await client.post("/api/v1/events", json=bad_payload)
        assert res1.status_code == 422

        # 2. Invalid latitude > 90.0
        bad_lat = {
            "type": "pothole",
            "confidence": 0.8,
            "gps": {"lat": 120.0, "lon": 77.5946, "accuracy": 3.0}
        }
        res2 = await client.post("/api/v1/events", json=bad_lat)
        assert res2.status_code == 422

        # 3. Invalid event type
        bad_type = {
            "type": "flying_alien",
            "confidence": 0.8,
            "gps": {"lat": 12.9716, "lon": 77.5946, "accuracy": 3.0}
        }
        res3 = await client.post("/api/v1/events", json=bad_type)
        assert res3.status_code == 422


@pytest.mark.asyncio
async def test_upload_request_validation():
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
        # Missing gps
        bad_req = {
            "event_type": "pothole",
            "confidence": 0.85
        }
        res = await client.post("/api/v1/events/upload-request", json=bad_req)
        assert res.status_code == 422
