"""
BuildX Judge Demonstration Suite — Common Utilities
Handles ADB device discovery, health verification, staging connectivity,
Supabase verification, structured logging, and visual terminal formatting.
"""

import os
import sys
import time
import json
import subprocess
import logging
from datetime import datetime
from typing import Dict, Any, Optional, Tuple, List

# Target Device Serial Numbers
PHONE_A_SERIAL = os.getenv("PHONE_A_SERIAL", "RZ8MC14FFSZ") # Samsung Galaxy M30s (SM-M307F, Android 11)
PHONE_B_SERIAL = os.getenv("PHONE_B_SERIAL", "938dd09a")   # OnePlus Nord CE4 (CPH2721, Android 16)

# Endpoints
BACKEND_BASE_URL = os.getenv("BUILDX_BACKEND_URL", "http://127.0.0.1:8088")
VIPER_VISION_URL = os.getenv("VIPER_VISION_URL", "https://bjowlbhatngdzf5nzuvhsr.streamlit.app/")
SUPABASE_URL = os.getenv("VIPER_VISION_SUPABASE_URL", "https://nyltxpazwlfnqddqhkiz.supabase.co/rest/v1/twin_hazards")
SUPABASE_KEY = os.getenv("VIPER_VISION_SUPABASE_KEY", "sb_publishable_M2u9ViG4BliELbZV2VpilA_FyEHofCU")

# Base directories on C: drive
RUNS_DIR = os.path.dirname(os.path.abspath(__file__))
SESSION_LOG_DIR = os.path.join(RUNS_DIR, "session_logs")
SCREENSHOT_DIR = os.path.join(RUNS_DIR, "screenshots")

os.makedirs(SESSION_LOG_DIR, exist_ok=True)
os.makedirs(SCREENSHOT_DIR, exist_ok=True)

# Find ADB binary
def get_adb_path() -> str:
    # 1. Check PATH
    try:
        res = subprocess.run(["where", "adb"], capture_output=True, text=True, check=False)
        if res.returncode == 0:
            lines = res.stdout.strip().splitlines()
            if lines and os.path.exists(lines[0].strip()):
                return lines[0].strip()
    except Exception:
        pass
    
    # 2. Check Android SDK default path
    default_sdk = os.path.expanduser(r"~\AppData\Local\Android\Sdk\platform-tools\adb.exe")
    if os.path.exists(default_sdk):
        return default_sdk
        
    return "adb"

ADB_BIN = get_adb_path()

# Logger setup
SESSION_LOG_FILE = os.path.join(SESSION_LOG_DIR, f"run_{datetime.now().strftime('%Y%m%d_%H%M%S')}.log")
logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(message)s",
    handlers=[
        logging.FileHandler(SESSION_LOG_FILE, encoding="utf-8"),
        logging.StreamHandler(sys.stdout)
    ]
)
logger = logging.getLogger("BuildXDemo")

# Console formatting colors (ANSI)
CYAN = "\033[96m"
GREEN = "\033[92m"
YELLOW = "\033[93m"
RED = "\033[91m"
BOLD = "\033[1m"
RESET = "\033[0m"

# Configure stdout for safe encoding
try:
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    if hasattr(sys.stderr, "reconfigure"):
        sys.stderr.reconfigure(encoding="utf-8", errors="replace")
except Exception:
    pass

def _safe_str(s: str) -> str:
    try:
        return s.encode(sys.stdout.encoding or "utf-8", errors="replace").decode(sys.stdout.encoding or "utf-8")
    except Exception:
        return s.encode("ascii", errors="replace").decode("ascii")

def print_header(title: str, subtitle: str = ""):
    print(f"\n{BOLD}{CYAN}{'='*78}{RESET}")
    print(_safe_str(f"{BOLD}{CYAN}  BUILDX AUTOMOTIVE SAFETY SYSTEM -- {title.upper()}{RESET}"))
    if subtitle:
        print(_safe_str(f"  {YELLOW}{subtitle}{RESET}"))
    print(f"{BOLD}{CYAN}{'='*78}{RESET}\n")

def print_success(msg: str):
    print(_safe_str(f"  {GREEN}{BOLD}[PASS]{RESET} {msg}"))
    logger.info(f"[PASS] {msg}")

def print_info(msg: str):
    print(_safe_str(f"  {CYAN}[INFO]{RESET} {msg}"))
    logger.info(f"[INFO] {msg}")

def print_warning(msg: str):
    print(_safe_str(f"  {YELLOW}[WARN]{RESET} {msg}"))
    logger.warning(f"[WARN] {msg}")

def print_error(msg: str):
    print(_safe_str(f"  {RED}{BOLD}[FAIL]{RESET} {msg}"))
    logger.error(f"[FAIL] {msg}")

def run_adb(serial: str, args: List[str], timeout: int = 15) -> Tuple[int, str, str]:
    """Execute an ADB command against a specific device."""
    cmd = [ADB_BIN, "-s", serial] + args
    try:
        res = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout, encoding="utf-8", errors="replace")
        return res.returncode, res.stdout, res.stderr
    except subprocess.TimeoutExpired:
        return -1, "", "ADB command timed out"
    except Exception as e:
        return -1, "", str(e)

def get_connected_devices() -> Dict[str, Dict[str, Any]]:
    """Query attached devices and retrieve health parameters."""
    devices = {}
    try:
        res = subprocess.run([ADB_BIN, "devices", "-l"], capture_output=True, text=True, timeout=10)
        lines = res.stdout.strip().splitlines()[1:]
        for line in lines:
            parts = line.split()
            if len(parts) >= 2 and parts[1] == "device":
                serial = parts[0]
                model = "Unknown"
                for p in parts[2:]:
                    if p.startswith("model:"):
                        model = p.split(":", 1)[1]
                devices[serial] = {"serial": serial, "model": model}
    except Exception as e:
        logger.error(f"Failed to query adb devices: {e}")
        
    for serial in list(devices.keys()):
        # Battery
        code, out, _ = run_adb(serial, ["shell", "dumpsys", "battery"])
        level = "Unknown"
        temp = "Unknown"
        for l in out.splitlines():
            clean = l.strip()
            if clean.startswith("level:"):
                level = clean.split(":", 1)[1].strip() + "%"
            if clean.startswith("temperature:"):
                try:
                    temp_raw = float(clean.split(":", 1)[1].strip())
                    temp = f"{temp_raw/10.0:.1f}°C"
                except Exception:
                    pass
        devices[serial]["battery_level"] = level
        devices[serial]["battery_temp"] = temp

        # Uptime
        code, out, _ = run_adb(serial, ["shell", "uptime"])
        devices[serial]["uptime"] = out.strip() if code == 0 else "Unknown"

        # Android Version
        code, out, _ = run_adb(serial, ["shell", "getprop", "ro.build.version.release"])
        devices[serial]["android_version"] = out.strip() if code == 0 else "Unknown"

        # SDK Version
        code, out, _ = run_adb(serial, ["shell", "getprop", "ro.build.version.sdk"])
        devices[serial]["sdk_version"] = out.strip() if code == 0 else "Unknown"

    return devices

def capture_phone_screenshot(serial: str, output_name: str) -> str:
    """Safely captures a screenshot using screencap without waking or idling dependencies."""
    timestamp = datetime.now().strftime("%Y%m%d_%H%M%S")
    local_path = os.path.join(SCREENSHOT_DIR, f"{output_name}_{timestamp}.png")
    remote_path = f"/sdcard/screen_{timestamp}.png"
    
    run_adb(serial, ["shell", "screencap", "-p", remote_path])
    subprocess.run([ADB_BIN, "-s", serial, "pull", remote_path, local_path], capture_output=True, check=False)
    run_adb(serial, ["shell", "rm", "-f", remote_path])
    
    return local_path

def post_supabase_hazard(lat: float, lon: float, hazard_str: str) -> Tuple[bool, Optional[int], str]:
    """Directly insert a junction hazard report into Supabase twin_hazards."""
    import urllib.request
    payload = {
        "lat": lat,
        "lon": lon,
        "hazard": hazard_str,
        "source": "BuildX",
        "status": "pending"
    }
    headers = {
        "apikey": SUPABASE_KEY,
        "Authorization": f"Bearer {SUPABASE_KEY}",
        "Content-Type": "application/json",
        "Prefer": "return=representation"
    }
    req = urllib.request.Request(
        SUPABASE_URL,
        data=json.dumps(payload).encode("utf-8"),
        headers=headers,
        method="POST"
    )
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            data = json.loads(resp.read().decode("utf-8"))
            if isinstance(data, list) and len(data) > 0:
                return True, data[0].get("id"), "Successfully published to Supabase twin_hazards"
            return True, None, "Published to Supabase (no ID returned)"
    except Exception as e:
        return False, None, str(e)
