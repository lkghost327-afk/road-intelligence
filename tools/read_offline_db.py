import sqlite3

con = sqlite3.connect("C:/BuildX/phoneA_offline.db")
cur = con.execute("SELECT client_event_id, event_type, upload_status, retry_count, is_diagnostic FROM road_events WHERE client_event_id = 'offline-resilience-test-001'")
print(cur.fetchall())
