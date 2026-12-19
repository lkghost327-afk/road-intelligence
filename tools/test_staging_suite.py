import sys
import uuid
import time
import httpx

BASE_URL = "http://[fd7a:115c:a1e0::8001:5fe1]:8088"
API_V1 = f"{BASE_URL}/api/v1"

results = []

def record(name: str, passed: bool, detail: str = ""):
    status_str = "PASSED" if passed else "FAILED"
    results.append((name, status_str, detail))
    print(f"[{status_str}] {name}: {detail}")

print("=== STARTING BUILDX STAGING END-TO-END VERIFICATION SUITE ===")
client = httpx.Client(timeout=10.0)

# 1. Health check
try:
    r = client.get(f"{BASE_URL}/health")
    data = r.json()
    record("1. Backend Health Check", r.status_code == 200 and data.get("status") == "ok", f"Status: {r.status_code}, env={data.get('environment')}, db={data.get('database')}")
except Exception as e:
    record("1. Backend Health Check", False, str(e))

# 2. React / Vite Dashboard HTML
try:
    r = client.get(f"{BASE_URL}/")
    has_html = "<div id=\"root\">" in r.text
    record("2. Web Dashboard UI", r.status_code == 200 and has_html, f"Status: {r.status_code}, HTML length={len(r.text)}")
except Exception as e:
    record("2. Web Dashboard UI", False, str(e))

# 3. OpenAPI Docs
try:
    r = client.get(f"{BASE_URL}/docs")
    record("3. Swagger / OpenAPI Docs", r.status_code == 200, f"Status: {r.status_code}")
except Exception as e:
    record("3. Swagger / OpenAPI Docs", False, str(e))

# 4. Device Registration
test_device_id = str(uuid.uuid4())
try:
    payload = {
        "device_id": test_device_id,
        "platform": "android",
        "model": "Samsung SM-M307F",
        "os_version": "Android 11 / API 30"
    }
    r = client.post(f"{API_V1}/devices/register", json=payload)
    data = r.json()
    record("4. Device Registration", r.status_code == 201 and data.get("device_id") == test_device_id, f"Status: {r.status_code}, device_id={data.get('device_id')}")
except Exception as e:
    record("4. Device Registration", False, str(e))

# 5. FCM Token Registration
try:
    fcm_payload = {"fcm_token": "fcm_test_token_staging_device_buildx_auto_test_12345"}
    r = client.post(f"{API_V1}/devices/{test_device_id}/fcm-token", json=fcm_payload)
    record("5. FCM Token Registration", r.status_code == 200, f"Status: {r.status_code}, response={r.text.strip()}")
except Exception as e:
    record("5. FCM Token Registration", False, str(e))

# 6. Device Heartbeat
try:
    hb_payload = {"lat": 12.971598, "lon": 77.594562, "bearing": 85.5}
    r = client.post(f"{API_V1}/devices/{test_device_id}/heartbeat", json=hb_payload)
    data = r.json()
    record("6. Device Telemetry Heartbeat", r.status_code == 200 and data.get("status") == "active", f"Status: {r.status_code}, session={data.get('session_id')}")
except Exception as e:
    record("6. Device Telemetry Heartbeat", False, str(e))

# 7. Direct Event Ingestion (Pothole Hazard)
test_client_event_id = f"evt_staging_{int(time.time())}_{uuid.uuid4().hex[:6]}"
try:
    ev_payload = {
        "client_event_id": test_client_event_id,
        "source": "mobile",
        "type": "pothole",
        "confidence": 0.88,
        "gps": {"lat": 12.971650, "lon": 77.594620, "accuracy": 3.2},
        "bearing": 92.0,
        "metadata": {
            "severity": 0.75,
            "speed_mps": 11.2
        }
    }
    r = client.post(f"{API_V1}/events", json=ev_payload)
    data = r.json()
    created_server_event_id = data.get("event_id")
    record("7. Direct Hazard Event Ingestion", r.status_code == 201 and data.get("status") == "READY", f"Status: {r.status_code}, server_event_id={created_server_event_id}")
except Exception as e:
    record("7. Direct Hazard Event Ingestion", False, str(e))

# 8. Event Deduplication / Idempotency Check
try:
    r_dup = client.post(f"{API_V1}/events", json=ev_payload)
    record("8. Event Deduplication (Idempotency)", r_dup.status_code == 409, f"Status: {r_dup.status_code} (Expected 409 Conflict)")
except Exception as e:
    record("8. Event Deduplication (Idempotency)", False, str(e))

# 9. Near-Miss Event Ingestion
try:
    nm_payload = {
        "client_event_id": f"nm_staging_{int(time.time())}_{uuid.uuid4().hex[:6]}",
        "source": "backend",
        "type": "near_miss_vehicle",
        "confidence": 0.94,
        "gps": {"lat": 12.971660, "lon": 77.594630, "accuracy": 1.5},
        "bearing": 90.0,
        "metadata": {
            "track_id": 101,
            "ttc": 1.3,
            "pet": 1.8,
            "severity": 0.82
        }
    }
    r_nm = client.post(f"{API_V1}/events", json=nm_payload)
    record("9. Near-Miss Event Ingestion", r_nm.status_code == 201, f"Status: {r_nm.status_code}, event_id={r_nm.json().get('event_id')}")
except Exception as e:
    record("9. Near-Miss Event Ingestion", False, str(e))

# 10. Wait 3 seconds for workers (Dispatcher, Clustering, Risk scoring) to process outbox
print("Waiting 3 seconds for asynchronous background workers...")
time.sleep(3)

# 11. List Events
try:
    r_evs = client.get(f"{API_V1}/events?limit=10")
    events_list = r_evs.json()
    record("10. Event Query API", r_evs.status_code == 200 and len(events_list) >= 2, f"Status: {r_evs.status_code}, retrieved={len(events_list)} events")
except Exception as e:
    record("10. Event Query API", False, str(e))

# 12. Spatial Query: Nearby Hazards (PostGIS ST_DWithin)
try:
    r_haz = client.get(f"{API_V1}/hazards/nearby?lat=12.9716&lon=77.5946&radius_m=1000")
    haz_list = r_haz.json()
    record("11. PostGIS Spatial Query (Nearby Hazards)", r_haz.status_code == 200, f"Status: {r_haz.status_code}, nearby_hazards={len(haz_list)}")
except Exception as e:
    record("11. PostGIS Spatial Query (Nearby Hazards)", False, str(e))

# 13. Dashboard Summary KPI
try:
    r_dash = client.get(f"{API_V1}/dashboard/summary")
    dash_data = r_dash.json()
    kpis = dash_data.get("kpis", {})
    record("12. Dashboard KPI Summary", r_dash.status_code == 200 and kpis.get("total_events", 0) >= 2, f"Status: {r_dash.status_code}, total_events={kpis.get('total_events')}, total_hazards={kpis.get('total_hazards')}")
except Exception as e:
    record("12. Dashboard KPI Summary", False, str(e))

# 14. Road Segments
try:
    r_seg = client.get(f"{API_V1}/segments")
    record("13. Road Segments Query", r_seg.status_code == 200, f"Status: {r_seg.status_code}, segments={len(r_seg.json())}")
except Exception as e:
    record("13. Road Segments Query", False, str(e))

# 15. Evidence Upload Pre-signed URL (MinIO flow)
try:
    upload_req = {
        "client_event_id": f"evt_media_{int(time.time())}",
        "event_type": "pothole",
        "confidence": 0.85,
        "content_type": "video/mp4",
        "gps": {"lat": 12.9716, "lon": 77.5946, "accuracy": 2.0}
    }
    r_up = client.post(f"{API_V1}/events/upload-request", json=upload_req)
    up_data = r_up.json()
    has_url = "upload_url" in up_data and up_data.get("status") == "PENDING_UPLOAD"
    record("14. MinIO Presigned Upload URL Generation", r_up.status_code == 201 and has_url, f"Status: {r_up.status_code}, object_key={up_data.get('object_key')}")
except Exception as e:
    record("14. MinIO Presigned Upload URL Generation", False, str(e))

print("\n=== SUMMARY MATRIX ===")
all_passed = True
for name, status, detail in results:
    if status != "PASSED":
        all_passed = False
    print(f"[{status}] {name}")

print(f"\nFinal Result: {'ALL TESTS PASSED' if all_passed else 'SOME TESTS FAILED'}")
sys.exit(0 if all_passed else 1)
