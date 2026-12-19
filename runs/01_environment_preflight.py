#!/usr/bin/env python3
"""
01_environment_preflight.py
Verifies system dependencies, ADB connectivity, hardware health on Phone A (Samsung Galaxy M30s)
and Phone B (OnePlus Nord CE4), backend PostgreSQL/PostGIS connectivity, and Viper Vision Supabase reachability.
"""

import sys
import os
import time
import argparse
from datetime import datetime

# Add runs directory to sys.path
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from common import (
    print_header, print_success, print_info, print_warning, print_error,
    get_connected_devices, PHONE_A_SERIAL, PHONE_B_SERIAL,
    BACKEND_BASE_URL, VIPER_VISION_URL, SUPABASE_URL, SUPABASE_KEY,
    run_adb, logger
)

def run_preflight() -> bool:
    print_header("Environment Pre-Flight Verification", "Validating dual physical devices, backend, and external twin")
    all_ok = True

    # 1. Device check
    devices = get_connected_devices()
    print_info(f"Discovered {len(devices)} attached ADB device(s).")
    
    # Phone A: Samsung Galaxy M30s
    if PHONE_A_SERIAL in devices:
        dev_a = devices[PHONE_A_SERIAL]
        print_success(
            f"Phone A (Mandatory Primary Target): {dev_a.get('model')} (Serial: {PHONE_A_SERIAL}) | "
            f"Android {dev_a.get('android_version')} (SDK {dev_a.get('sdk_version')}) | "
            f"Battery: {dev_a.get('battery_level')}, Temp: {dev_a.get('battery_temp')} | "
            f"Uptime: {dev_a.get('uptime')}"
        )
    else:
        print_error(f"Phone A (Samsung Galaxy M30s, serial {PHONE_A_SERIAL}) NOT detected!")
        all_ok = False

    # Phone B: OnePlus Nord CE4
    if PHONE_B_SERIAL in devices:
        dev_b = devices[PHONE_B_SERIAL]
        print_success(
            f"Phone B (Secondary Target): {dev_b.get('model')} (Serial: {PHONE_B_SERIAL}) | "
            f"Android {dev_b.get('android_version')} (SDK {dev_b.get('sdk_version')}) | "
            f"Battery: {dev_b.get('battery_level')}, Temp: {dev_b.get('battery_temp')} | "
            f"Uptime: {dev_b.get('uptime')}"
        )
    else:
        print_error(f"Phone B (OnePlus Nord CE4, serial {PHONE_B_SERIAL}) NOT detected!")
        all_ok = False

    # 2. Check BuildX backend
    print_info(f"Probing BuildX Backend at {BACKEND_BASE_URL}...")
    try:
        import urllib.request
        with urllib.request.urlopen(f"{BACKEND_BASE_URL}/api/v1/hazards?limit=1", timeout=5) as resp:
            if resp.status == 200:
                print_success(f"BuildX Backend API is ACTIVE (HTTP {resp.status}) with PostGIS geospatial database.")
            else:
                print_warning(f"BuildX Backend responded with HTTP {resp.status}.")
    except Exception as e:
        print_error(f"Failed to connect to BuildX Backend at {BACKEND_BASE_URL}: {e}")
        all_ok = False

    # 3. Check Supabase Viper Vision Endpoint
    print_info(f"Probing Viper Vision Supabase Ingestion Table at {SUPABASE_URL}...")
    try:
        import urllib.request
        headers = {
            "apikey": SUPABASE_KEY,
            "Authorization": f"Bearer {SUPABASE_KEY}"
        }
        req = urllib.request.Request(f"{SUPABASE_URL}?select=id&limit=1", headers=headers)
        with urllib.request.urlopen(req, timeout=8) as resp:
            if resp.status == 200:
                print_success("Viper Vision Supabase twin_hazards database is ONLINE and reachable.")
            else:
                print_warning(f"Viper Vision Supabase responded with HTTP {resp.status}.")
    except Exception as e:
        print_error(f"Failed to query Viper Vision Supabase: {e}")
        all_ok = False

    # 4. Check External Viper Vision Streamlit Web App
    print_info(f"Probing Viper Vision Streamlit Web App at {VIPER_VISION_URL}...")
    try:
        import urllib.request
        with urllib.request.urlopen(VIPER_VISION_URL, timeout=8) as resp:
            if resp.status in (200, 303):
                print_success(f"Viper Vision Streamlit Web App is LIVE (HTTP {resp.status}).")
            else:
                print_warning(f"Viper Vision Streamlit returned HTTP {resp.status}.")
    except Exception as e:
        print_warning(f"Streamlit HTTP probe: {e} (App runs as WebSocket SPA)")

    if all_ok:
        print_success("PRE-FLIGHT VERIFICATION PASSED: All physical and cloud subsystems ready.")
    else:
        print_error("PRE-FLIGHT VERIFICATION FAILED: Resolve issues before continuing demonstration.")

    return all_ok

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="BuildX Environment Pre-Flight Verification")
    args = parser.parse_args()
    success = run_preflight()
    sys.exit(0 if success else 1)
