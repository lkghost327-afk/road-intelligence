import subprocess
import os
import sqlite3
import sys

adb = os.path.expandvars(r"%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe")
device_id = sys.argv[1] if len(sys.argv) > 1 else "938dd09a"
out_file = sys.argv[2] if len(sys.argv) > 2 else "phone_dump.db"

cmd = [adb, "-s", device_id, "exec-out", "run-as", "com.example.roadintelligence", "cat", "databases/road_intelligence.db"]
res = subprocess.run(cmd, capture_output=True)
if res.returncode != 0:
    print(f"Error reading DB: {res.stderr.decode(errors='ignore')}")
    sys.exit(1)

with open(out_file, "wb") as f:
    f.write(res.stdout)

print(f"[{device_id}] Wrote {len(res.stdout)} bytes to {out_file}")
try:
    conn = sqlite3.connect(out_file)
    cur = conn.cursor()
    counts = cur.execute("SELECT upload_status, count(*) FROM road_events GROUP BY upload_status").fetchall()
    print("road_events counts by upload_status:", counts)
    total = cur.execute("SELECT count(*) FROM road_events").fetchone()[0]
    print(f"Total road_events: {total}")
    types = cur.execute("SELECT event_type, count(*) FROM road_events GROUP BY event_type").fetchall()
    print("road_events by type:", types)
except Exception as e:
    print("SQLite read error:", e)
