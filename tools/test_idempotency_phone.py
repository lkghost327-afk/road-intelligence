import sqlite3, subprocess

adb = r"C:\Users\lrksi\AppData\Local\Android\Sdk\platform-tools\adb.exe"
subprocess.run([adb, "-s", "RZ8MC14FFSZ", "shell", "run-as com.example.roadintelligence cp databases/road_intelligence.db /sdcard/Download/test_idemp.db"], check=True)
subprocess.run([adb, "-s", "RZ8MC14FFSZ", "pull", "/sdcard/Download/test_idemp.db", "C:/BuildX/test_idemp.db"], check=True)

con = sqlite3.connect("C:/BuildX/test_idemp.db")
con.execute("UPDATE road_events SET upload_status = 'PENDING' WHERE client_event_id = '060743ef-c8a4-4883-ad54-1637f54952d8'")
con.commit()
con.close()

subprocess.run([adb, "-s", "RZ8MC14FFSZ", "push", "C:/BuildX/test_idemp.db", "/sdcard/Download/test_idemp.db"], check=True)
subprocess.run([adb, "-s", "RZ8MC14FFSZ", "shell", "run-as com.example.roadintelligence cp /sdcard/Download/test_idemp.db databases/road_intelligence.db"], check=True)
print("Successfully reset event 060743ef-c8a4-4883-ad54-1637f54952d8 to PENDING")
