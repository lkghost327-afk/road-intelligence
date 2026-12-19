import subprocess
import re

adb = r"C:\Users\lrksi\AppData\Local\Android\Sdk\platform-tools\adb.exe"
device = "RZ8MC14FFSZ"

subprocess.run([adb, "-s", device, "shell", "uiautomator", "dump", "/sdcard/ui_dump.xml"], check=True)
xml = subprocess.check_output([adb, "-s", device, "exec-out", "cat", "/sdcard/ui_dump.xml"]).decode("utf-8", errors="ignore")

for m in re.finditer(r'text="([^"]+)".*?bounds="([^"]+)"', xml):
    clean_text = m.group(1).encode("ascii", "replace").decode("ascii")
    print(f"{clean_text} -> {m.group(2)}")
