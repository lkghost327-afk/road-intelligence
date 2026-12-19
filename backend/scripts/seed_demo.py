import asyncio
import httpx
import uuid
import logging

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s]: %(message)s")
logger = logging.getLogger("seed_demo")

API_URL = "http://localhost:8000/api/v1"

# Sample demonstration events (Bangalore Outer Ring Road & Tech Corridor)
SAMPLE_EVENTS = [
    # Cluster 1: Pothole on Outer Ring Road (Multiple reports -> VERIFIED Critical)
    {
        "type": "pothole",
        "confidence": 0.92,
        "gps": {"lat": 12.9352, "lon": 77.6944, "accuracy": 2.5},
        "bearing": 135.0,
        "source": "mobile",
        "metadata": {"severity": 0.90, "demo_sample": True}
    },
    {
        "type": "pothole",
        "confidence": 0.85,
        "gps": {"lat": 12.93525, "lon": 77.69442, "accuracy": 3.0},
        "bearing": 138.0,
        "source": "mobile",
        "metadata": {"severity": 0.85, "demo_sample": True}
    },
    {
        "type": "pothole",
        "confidence": 0.80,
        "gps": {"lat": 12.93522, "lon": 77.69438, "accuracy": 3.5},
        "bearing": 132.0,
        "source": "mobile",
        "metadata": {"severity": 0.80, "demo_sample": True}
    },

    # Cluster 2: Severe water pooling after rain
    {
        "type": "water",
        "confidence": 0.88,
        "gps": {"lat": 12.9279, "lon": 77.6835, "accuracy": 2.0},
        "bearing": 90.0,
        "source": "mobile",
        "metadata": {"severity": 0.75, "demo_sample": True}
    },
    {
        "type": "water",
        "confidence": 0.82,
        "gps": {"lat": 12.92792, "lon": 77.68355, "accuracy": 3.0},
        "bearing": 92.0,
        "source": "mobile",
        "metadata": {"severity": 0.70, "demo_sample": True}
    },

    # Cluster 3: Unmarked speed hump (Moderate)
    {
        "type": "speed_hump",
        "confidence": 0.65,
        "gps": {"lat": 12.9510, "lon": 77.7120, "accuracy": 4.0},
        "bearing": 45.0,
        "source": "mobile",
        "metadata": {"severity": 0.60, "demo_sample": True}
    },

    # Cluster 4: Debris on highway shoulder
    {
        "type": "debris",
        "confidence": 0.72,
        "gps": {"lat": 12.9150, "lon": 77.6700, "accuracy": 3.0},
        "bearing": 180.0,
        "source": "mobile",
        "metadata": {"severity": 0.55, "demo_sample": True}
    },

    # Near-miss event via CCTV adapter
    {
        "type": "near_miss_vehicle",
        "confidence": 0.91,
        "gps": {"lat": 12.9400, "lon": 77.7000, "accuracy": 1.5},
        "bearing": 270.0,
        "source": "backend",
        "metadata": {
            "severity": 0.85,
            "ttc": 1.2,
            "pet": 2.0,
            "conflict_type": "vehicle_vehicle",
            "demo_sample": True
        }
    }
]


async def seed_events():
    logger.info("Submitting sample demonstration events to Road Safety API...")
    async with httpx.AsyncClient(timeout=10.0) as client:
        for idx, ev in enumerate(SAMPLE_EVENTS, 1):
            try:
                res = await client.post(f"{API_URL}/events", json=ev)
                if res.status_code == 201:
                    data = res.json()
                    logger.info(f"[{idx}/{len(SAMPLE_EVENTS)}] Seeded {ev['type']} -> event_id: {data['event_id']}")
                else:
                    logger.warning(f"[{idx}/{len(SAMPLE_EVENTS)}] Failed to seed: {res.status_code} - {res.text}")
            except Exception as e:
                logger.error(f"Error connecting to backend API: {e}")


if __name__ == "__main__":
    asyncio.run(seed_events())
