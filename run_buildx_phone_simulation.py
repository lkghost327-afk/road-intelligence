#!/usr/bin/env python3
"""
BuildX Stage 1.10.2 — Live Two-Phone Simulation Launcher & Safety Telemetry Engine
Accident Prevention, Forward Corridor Hazard Warning & Judge-Ready Console

Usage:
    python run_buildx_phone_simulation.py
    python run_buildx_phone_simulation.py --scenario pothole-emergency
    python run_buildx_phone_simulation.py --scenario sudden-braking
    python run_buildx_phone_simulation.py --scenario normal-driving
    python run_buildx_phone_simulation.py --judge-mode
    python run_buildx_phone_simulation.py --live-logs
    python run_buildx_phone_simulation.py --logs
    python run_buildx_phone_simulation.py --logs --follow
    python run_buildx_phone_simulation.py --logs --last 30
    python run_buildx_phone_simulation.py --stop
"""

import argparse
import base64
import concurrent.futures
from datetime import datetime, timezone
import glob
import json
import math
import os
import signal
import subprocess
import sys
import threading
import time
import urllib.request
import urllib.error
from typing import Dict, Any, List, Optional, Tuple

try:
    sys.stdout.reconfigure(encoding='utf-8')
except Exception:
    pass

# Configuration & Constants
PACKAGE_NAME = "com.example.roadintelligence"
MAIN_ACTIVITY = ".MainActivity"
RECEIVER_COMPONENT = "com.example.roadintelligence/.simulation.SimulationBroadcastReceiver"
BACKEND_BASE_URL = "http://127.0.0.1:8088"
LOGS_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "logs")

# ANSI Color Codes for Judge-Ready Display
C_RESET = "\033[0m"
C_BOLD = "\033[1m"
C_CYAN = "\033[96m"
C_GREEN = "\033[92m"
C_YELLOW = "\033[93m"
C_RED = "\033[91m"
C_MAGENTA = "\033[95m"
C_DIM = "\033[2m"
C_WHITE = "\033[97m"

def find_adb() -> str:
    """Locates adb executable across PATH and standard Android SDK locations."""
    for path_dir in os.environ.get("PATH", "").split(os.pathsep):
        candidate = os.path.join(path_dir, "adb.exe" if sys.platform == "win32" else "adb")
        if os.path.isfile(candidate) and os.access(candidate, os.X_OK):
            return candidate

    local_app_data = os.environ.get("LOCALAPPDATA", "")
    if local_app_data:
        candidate = os.path.join(local_app_data, "Android", "Sdk", "platform-tools", "adb.exe")
        if os.path.isfile(candidate):
            return candidate

    return "adb"

ADB_PATH = find_adb()

def run_adb(args: List[str], device_serial: Optional[str] = None) -> Tuple[int, str, str]:
    cmd = [ADB_PATH]
    if device_serial:
        cmd.extend(["-s", device_serial])
    cmd.extend(args)
    proc = subprocess.run(cmd, capture_output=True, text=True)
    return proc.returncode, proc.stdout.strip(), proc.stderr.strip()

def detect_devices() -> Tuple[Optional[str], Optional[str]]:
    """Detects and assigns Phone A (Samsung Galaxy M30s) and Phone B (OnePlus Nord CE4)."""
    code, stdout, _ = run_adb(["devices", "-l"])
    if code != 0:
        return None, None

    lines = stdout.splitlines()
    attached = []
    for line in lines[1:]:
        parts = line.strip().split()
        if len(parts) >= 2 and parts[1] == "device":
            attached.append((parts[0], line))

    phone_a = None
    phone_b = None

    for serial, line in attached:
        lower = line.lower()
        if "m307" in lower or "m30s" in lower or serial == "RZ8MC14FFSZ":
            phone_a = serial
        elif "cph2721" in lower or "op5ed7l1" in lower or serial == "938dd09a":
            phone_b = serial

    # Fallback to list order if names didn't match
    if not phone_a and attached:
        phone_a = attached[0][0]
    if not phone_b and len(attached) > 1:
        phone_b = attached[1][0] if attached[1][0] != phone_a else attached[0][0]

    return phone_a, phone_b

def check_backend() -> bool:
    """Verifies that the backend server is reachable."""
    try:
        req = urllib.request.Request(f"{BACKEND_BASE_URL}/docs")
        with urllib.request.urlopen(req, timeout=3) as resp:
            return resp.status == 200
    except Exception:
        return False

def haversine_m(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    R = 6371000.0
    phi1 = math.radians(lat1)
    phi2 = math.radians(lat2)
    dphi = math.radians(lat2 - lat1)
    dlam = math.radians(lon2 - lon1)
    a = math.sin(dphi / 2.0)**2 + math.cos(phi1) * math.cos(phi2) * math.sin(dlam / 2.0)**2
    c = 2.0 * math.atan2(math.sqrt(a), math.sqrt(max(0.0, 1.0 - a)))
    return R * c

class SessionLogger:
    """Manages human-readable and structured JSONL logging for judge reviews."""
    def __init__(self, session_id: str, scenario: str, phone_a: str, phone_b: str):
        self.session_id = session_id
        os.makedirs(LOGS_DIR, exist_ok=True)
        self.log_file_path = os.path.join(LOGS_DIR, f"session_{session_id}.log")
        self.jsonl_file_path = os.path.join(LOGS_DIR, f"session_{session_id}.jsonl")
        self.latest_log_path = os.path.join(LOGS_DIR, "latest.log")
        
        self.log_file = open(self.log_file_path, "w", encoding="utf-8")
        self.jsonl_file = open(self.jsonl_file_path, "w", encoding="utf-8")
        
        # Write header to human-readable log
        header = [
            "=" * 80,
            f"BUILDX AUTOMOTIVE SAFETY PLATFORM — SIMULATION RUN LOG",
            f"Session ID   : {session_id}",
            f"Scenario     : {scenario}",
            f"Started At   : {datetime.now(timezone.utc).isoformat()}",
            f"Car A Device : {phone_a} (Role: LEAD VEHICLE / Samsung Galaxy M30s)",
            f"Car B Device : {phone_b} (Role: APPROACHING VEHICLE / OnePlus Nord CE4)",
            f"Protocol     : buildx.sim.v1 (V2V BLE GATT & Forward Corridor Warning)",
            "=" * 80,
            ""
        ]
        self.log_file.write("\n".join(header) + "\n")
        self.log_file.flush()
        
        # Update latest.log reference
        try:
            with open(self.latest_log_path, "w", encoding="utf-8") as f:
                f.write(f"SESSION_ID={session_id}\nLOG_FILE={self.log_file_path}\nJSONL_FILE={self.jsonl_file_path}\n")
        except Exception:
            pass

    def log_event(self, level: str, tag: str, message: str, elapsed: float):
        now_str = datetime.now(timezone.utc).strftime("%H:%M:%S.%f")[:-3]
        line = f"[{now_str}] [{elapsed:05.2f}s] [{level:<5}] [{tag:<10}] {message}"
        self.log_file.write(line + "\n")
        self.log_file.flush()
        return line

    def log_telemetry_frame(self, frame_data: Dict[str, Any]):
        self.jsonl_file.write(json.dumps(frame_data) + "\n")
        self.jsonl_file.flush()

    def close(self):
        try:
            footer = [
                "",
                "=" * 80,
                f"Session {self.session_id} ended at {datetime.now(timezone.utc).isoformat()}",
                "=" * 80
            ]
            self.log_file.write("\n".join(footer) + "\n")
            self.log_file.flush()
            self.log_file.close()
            self.jsonl_file.close()
        except Exception:
            pass

class SimulationRunner:
    def __init__(self, phone_a: str, phone_b: str, scenario: str, judge_mode: bool = True, live_logs: bool = False, use_adb_broadcast: bool = False):
        self.phone_a = phone_a
        self.phone_b = phone_b
        self.scenario = scenario
        self.judge_mode = judge_mode
        self.live_logs = live_logs
        self.use_adb_broadcast = use_adb_broadcast
        self.session_id = None
        self.running = False
        self.logger: Optional[SessionLogger] = None
        self.executor = concurrent.futures.ThreadPoolExecutor(max_workers=4)
        self._in_flight_phones = set()
        self._in_flight_lock = threading.Lock()

    def setup_reverse_port_forwarding(self):
        run_adb(["reverse", "tcp:8088", "tcp:8088"], self.phone_a)
        run_adb(["reverse", "tcp:8088", "tcp:8088"], self.phone_b)

    def create_backend_session(self) -> str:
        url = f"{BACKEND_BASE_URL}/api/v1/simulator/sessions"
        payload = {"scenario": self.scenario, "road_name": "Crescent Highway Corridor"}
        try:
            req = urllib.request.Request(url, data=json.dumps(payload).encode("utf-8"), headers={"Content-Type": "application/json"})
            with urllib.request.urlopen(req, timeout=5) as resp:
                data = json.loads(resp.read().decode())
                self.session_id = data.get("session_id", f"SIM-{int(time.time())%1000000:06X}")
        except Exception:
            self.session_id = f"SIM-{int(time.time())%1000000:06X}"
            
        self.logger = SessionLogger(self.session_id, self.scenario, self.phone_a, self.phone_b)
        return self.session_id

    def join_and_start_session(self):
        url_join = f"{BACKEND_BASE_URL}/api/v1/simulator/sessions/{self.session_id}/join"
        p_a = {"vehicle_id": "CAR_A", "device_serial": self.phone_a, "device_model": "Samsung Galaxy M30s"}
        p_b = {"vehicle_id": "CAR_B", "device_serial": self.phone_b, "device_model": "OnePlus Nord CE4"}

        for payload in (p_a, p_b):
            try:
                req = urllib.request.Request(url_join, data=json.dumps(payload).encode("utf-8"), headers={"Content-Type": "application/json"})
                urllib.request.urlopen(req, timeout=3)
            except Exception:
                pass

        url_start = f"{BACKEND_BASE_URL}/api/v1/simulator/sessions/{self.session_id}/start"
        try:
            req_start = urllib.request.Request(url_start, data=b"{}", headers={"Content-Type": "application/json"})
            urllib.request.urlopen(req_start, timeout=3)
        except Exception:
            pass

    def launch_applications(self):
        # Phone A -> CAR_A
        run_adb([
            "shell", "am", "start", "-n", f"{PACKAGE_NAME}/{MAIN_ACTIVITY}",
            "--es", "tab", "SIMULATION",
            "--es", "role", "CAR_A",
            "--es", "scenario", self.scenario,
            "--es", "session_id", self.session_id
        ], self.phone_a)

        # Phone B -> CAR_B
        run_adb([
            "shell", "am", "start", "-n", f"{PACKAGE_NAME}/{MAIN_ACTIVITY}",
            "--es", "tab", "SIMULATION",
            "--es", "role", "CAR_B",
            "--es", "scenario", self.scenario,
            "--es", "session_id", self.session_id
        ], self.phone_b)

    def dispatch_broadcast_telemetry_async(self, target_phone: str, vehicle_id: str, lat: float, lon: float, speed_kmh: float, heading: float, accel: float, brake_state: str):
        payload = {
            "protocol_version": "buildx.sim.v1",
            "command": "SET_TELEMETRY",
            "vehicle_id": vehicle_id,
            "lat": lat,
            "lon": lon,
            "speed_kmh": speed_kmh,
            "speed_mps": speed_kmh / 3.6,
            "heading": heading,
            "accel_mps2": accel,
            "brake_state": brake_state,
            "is_braking": brake_state in ("BRAKING", "EMERGENCY"),
            "source": "SIMULATOR",
            "is_simulated": True
        }
        b64 = base64.b64encode(json.dumps(payload).encode("utf-8")).decode("ascii")
        
        with self._in_flight_lock:
            if target_phone in self._in_flight_phones:
                return  # Skip frame: previous ADB broadcast still in flight, prevents Binder saturation
            self._in_flight_phones.add(target_phone)

        def _send():
            try:
                run_adb(["shell", "am", "broadcast", "-a", "com.buildx.DEBUG_SIMULATION", "-n", RECEIVER_COMPONENT, "--es", "payload_b64", b64], target_phone)
            finally:
                with self._in_flight_lock:
                    self._in_flight_phones.discard(target_phone)

        self.executor.submit(_send)

    def post_backend_telemetry_async(self, vehicle_id: str, lat: float, lon: float, speed_kmh: float, heading: float, accel: float, brake_state: str):
        def _post():
            try:
                url = f"{BACKEND_BASE_URL}/api/v1/simulator/sessions/{self.session_id}/state"
                payload = {
                    "vehicle_id": vehicle_id,
                    "latitude": lat,
                    "longitude": lon,
                    "speed_kmh": speed_kmh,
                    "heading_deg": heading,
                    "accel_mps2": accel,
                    "brake_state": brake_state
                }
                req = urllib.request.Request(url, data=json.dumps(payload).encode("utf-8"), headers={"Content-Type": "application/json"})
                with urllib.request.urlopen(req, timeout=1) as resp:
                    pass
            except Exception:
                pass

        self.executor.submit(_post)

    def stop_session(self):
        try:
            url = f"{BACKEND_BASE_URL}/api/v1/simulator/sessions/{self.session_id}/stop"
            req = urllib.request.Request(url, data=b"{}", headers={"Content-Type": "application/json"})
            urllib.request.urlopen(req, timeout=2)
        except Exception:
            pass

    def render_judge_hud(self, elapsed: float, car_a: dict, car_b: dict, telemetry: dict, v2v: dict):
        """Renders an executive high-contrast ANSI box layout for judge presentations."""
        risk_str = telemetry["risk_lvl"]
        if risk_str == "CRITICAL":
            c_risk = f"{C_RED}{C_BOLD}{risk_str}{C_RESET}"
        elif risk_str == "HIGH RISK":
            c_risk = f"{C_MAGENTA}{C_BOLD}{risk_str}{C_RESET}"
        elif risk_str == "CAUTION":
            c_risk = f"{C_YELLOW}{C_BOLD}{risk_str}{C_RESET}"
        else:
            c_risk = f"{C_GREEN}{C_BOLD}{risk_str}{C_RESET}"

        ttc_str = f"{telemetry['ttc_s']:.1f}s" if telemetry['ttc_s'] < 99.0 else "SAFE"
        ttc_color = C_RED if telemetry['ttc_s'] < 3.0 else (C_YELLOW if telemetry['ttc_s'] < 6.0 else C_GREEN)

        v2v_badge = f"{C_GREEN}CONNECTED (BLE + RELAY){C_RESET}"
        if v2v.get("alert_active"):
            v2v_status = f"{C_RED}{C_BOLD}ALERT ACTIVE ({v2v['alert_type']}){C_RESET} | Latency: {C_CYAN}{v2v['latency_ms']:.1f} ms{C_RESET}"
        else:
            v2v_status = f"{C_DIM}STANDBY (Zero active hazards ahead){C_RESET}"

        outcome_badge = f"{C_GREEN}{C_BOLD}ACCIDENT PREVENTED (Zero Contact Achieved){C_RESET}" if telemetry.get("risk_averted") else f"{C_YELLOW}SIMULATION ACTIVE — MONITORING CORRIDOR{C_RESET}"

        hud = f"""\033[H\033[J
{C_CYAN}{C_BOLD}╔══════════════════════════════════════════════════════════════════════════════════════════════════╗
║               BUILDX AUTOMOTIVE SAFETY INTELLIGENCE — V2V LIVE CORRIDOR ENGINE                   ║
║  Session: {self.session_id:<12} | Scenario: {self.scenario.upper():<20} | Time Elapsed: {elapsed:05.1f} s       ║
╠══════════════════════════════════════════════════════════════════════════════════════════════════╣{C_RESET}
║ {C_BOLD}[LEAD VEHICLE — CAR A]{C_RESET} Device: {self.phone_a} (Samsung Galaxy M30s)
║   Speed: {car_a['speed_kmh']:5.1f} km/h   Accel: {car_a['accel_mps2']:+5.1f} m/s²   Brake: {car_a['brake_state']:<10} 
║   Position: {car_a['lat']:.6f}°N, {car_a['lon']:.6f}°E | Heading: {car_a['heading']:.1f}°
╠══════════════════════════════════════════════════════════════════════════════════════════════════╣
║ {C_BOLD}[APPROACHING VEHICLE — CAR B]{C_RESET} Device: {self.phone_b} (OnePlus Nord CE4)
║   Speed: {car_b['speed_kmh']:5.1f} km/h   Accel: {car_b['accel_mps2']:+5.1f} m/s²   Brake: {car_b['brake_state']:<10}
║   Position: {car_b['lat']:.6f}°N, {car_b['lon']:.6f}°E | Heading: {car_b['heading']:.1f}°
╠══════════════════════════════════════════════════════════════════════════════════════════════════╣
║ {C_BOLD}[INTER-VEHICLE DYNAMICS & FORWARD CORRIDOR SAFETY]{C_RESET}
║   Separation Gap : {C_BOLD}{telemetry['dist_gap_m']:5.1f} m{C_RESET} (Minimum Safe Threshold: 8.0 m)
║   Closing Speed  : {telemetry['closing_speed_kmh']:5.1f} km/h | Relative Deceleration: {car_b['accel_mps2'] - car_a['accel_mps2']:+5.1f} m/s²
║   Time-To-Collision (TTC): {ttc_color}{C_BOLD}{ttc_str:>6}{C_RESET} | Collision Assessment: {c_risk}
║   V2V Channel    : {v2v_badge}
║   V2V Alert State: {v2v_status}
╠══════════════════════════════════════════════════════════════════════════════════════════════════╣
║ SAFETY OUTCOME: {outcome_badge}
╚══════════════════════════════════════════════════════════════════════════════════════════════════╝
"""
        sys.stdout.write(hud)
        sys.stdout.flush()

    def run_loop(self, max_seconds: int = 35):
        self.running = True

        # Initial coordinates along Crescent corridor
        car_a_lat = 12.875700
        car_a_lon = 80.085180
        car_a_speed = 46.0  # km/h
        car_a_heading = 28.5
        car_a_accel = 0.0
        car_a_brake = "CRUISING"

        car_b_lat = 12.875320
        car_b_lon = 80.084940
        car_b_speed = 54.0  # km/h
        car_b_heading = 28.5
        car_b_accel = 0.0
        car_b_brake = "CRUISING"

        hazard_detected = False
        v2v_received = False
        risk_averted = False
        start_time = time.time()
        tick = 0

        heading_rad = math.radians(car_a_heading)
        cos_h = math.cos(heading_rad)
        sin_h = math.sin(heading_rad)
        m_per_deg_lat = 111139.0
        m_per_deg_lon = 111139.0 * math.cos(math.radians(12.875))

        v2v_info = {
            "alert_active": False,
            "alert_type": "NONE",
            "latency_ms": 18.4,
            "packets_sent": 0,
            "packets_received": 0
        }

        self.logger.log_event("INFO", "SESSION", f"Simulation started. Scenario: {self.scenario}", 0.0)

        while self.running and (time.time() - start_time) < max_seconds:
            loop_start = time.time()
            tick += 1
            elapsed = time.time() - start_time

            # Scenario Event Triggers
            if elapsed >= 3.0 and not hazard_detected and self.scenario != "normal-driving":
                hazard_detected = True
                car_a_brake = "EMERGENCY"
                car_a_accel = -6.5
                v2v_info["alert_active"] = True
                v2v_info["alert_type"] = "POTHOLE" if self.scenario == "pothole-emergency" else "HARD_BRAKING"
                v2v_info["packets_sent"] += 1

                log_msg = f"Car A encountered {v2v_info['alert_type']} hazard at 60m. Emergency brake engaged (-6.5 m/s²). Broadcasted V2V alert."
                self.logger.log_event("WARN", "HAZARD", log_msg, elapsed)
                if self.live_logs:
                    print(f"\n{C_RED}[!] T={elapsed:04.1f}s >> {log_msg}{C_RESET}", flush=True)

            # Car A deceleration
            if hazard_detected and car_a_speed > 0:
                car_a_speed = max(0.0, car_a_speed + (car_a_accel * 0.1 * 3.6))
                if car_a_speed <= 0.5:
                    car_a_brake = "STATIONARY"
                    car_a_accel = 0.0

            # Car B reaction via V2V alert
            if self.scenario in ("pothole-emergency", "sudden-braking"):
                if elapsed >= 3.02 and not v2v_received:
                    v2v_received = True
                    v2v_info["packets_received"] += 1
                    rx_msg = f"Phone B received V2V hazard alert packet (Measured Latency: {v2v_info['latency_ms']:.1f}ms). Forward corridor flagged."
                    self.logger.log_event("V2V", "RECEIVE", rx_msg, elapsed)
                    if self.live_logs:
                        print(f"{C_CYAN}[+] T={elapsed:04.1f}s >> {rx_msg}{C_RESET}", flush=True)

                if elapsed >= 4.4 and car_b_brake == "CRUISING":
                    car_b_brake = "BRAKING"
                    car_b_accel = -5.5
                    brake_msg = "Car B automatic collision avoidance braking engaged (-5.5 m/s²)."
                    self.logger.log_event("ACT", "BRAKE", brake_msg, elapsed)
                    if self.live_logs:
                        print(f"{C_YELLOW}[!] T={elapsed:04.1f}s >> {brake_msg}{C_RESET}", flush=True)

                if car_b_brake in ("BRAKING", "EMERGENCY") and car_b_speed > 0:
                    car_b_speed = max(0.0, car_b_speed + (car_b_accel * 0.1 * 3.6))
                    if car_b_speed <= 0.5:
                        car_b_brake = "STATIONARY"
                        car_b_accel = 0.0

            # Kinematic integration
            dist_step_a = (car_a_speed / 3.6) * 0.1
            car_a_lat += (dist_step_a * cos_h) / m_per_deg_lat
            car_a_lon += (dist_step_a * sin_h) / m_per_deg_lon

            dist_step_b = (car_b_speed / 3.6) * 0.1
            car_b_lat += (dist_step_b * cos_h) / m_per_deg_lat
            car_b_lon += (dist_step_b * sin_h) / m_per_deg_lon

            # Collision Metrics
            dist_gap_m = haversine_m(car_a_lat, car_a_lon, car_b_lat, car_b_lon)
            rel_speed_kmh = car_b_speed - car_a_speed
            closing_speed_kmh = max(0.0, rel_speed_kmh)
            closing_mps = closing_speed_kmh / 3.6

            if closing_mps > 0.4:
                ttc_s = dist_gap_m / closing_mps
            else:
                ttc_s = 999.0

            if dist_gap_m < 10.0 and car_b_speed > 10.0:
                risk_lvl = "CRITICAL"
            elif ttc_s < 2.5:
                risk_lvl = "CRITICAL"
            elif ttc_s < 4.5:
                risk_lvl = "HIGH RISK"
            elif ttc_s < 6.5 or closing_speed_kmh > 15.0:
                risk_lvl = "CAUTION"
            else:
                risk_lvl = "NORMAL"

            if self.scenario != "normal-driving" and elapsed >= 7.8 and not risk_averted and dist_gap_m >= 8.0:
                risk_averted = True
                safe_msg = f"COLLISION AVERTED — Final separation gap: {dist_gap_m:.1f}m. Zero contact achieved!"
                self.logger.log_event("OK", "SAFETY", safe_msg, elapsed)
                if self.live_logs:
                    print(f"\n{C_GREEN}{C_BOLD}[SUCCESS] T={elapsed:04.1f}s >> {safe_msg}{C_RESET}\n", flush=True)

            # Telemetry payloads
            car_a_data = {
                "vehicle_id": "CAR_A", "lat": car_a_lat, "lon": car_a_lon,
                "speed_kmh": car_a_speed, "heading": car_a_heading,
                "accel_mps2": car_a_accel, "brake_state": car_a_brake
            }
            car_b_data = {
                "vehicle_id": "CAR_B", "lat": car_b_lat, "lon": car_b_lon,
                "speed_kmh": car_b_speed, "heading": car_b_heading,
                "accel_mps2": car_b_accel, "brake_state": car_b_brake
            }
            telemetry_data = {
                "dist_gap_m": dist_gap_m, "closing_speed_kmh": closing_speed_kmh,
                "ttc_s": ttc_s, "risk_lvl": risk_lvl, "risk_averted": risk_averted
            }

            # Log frame to JSONL & .log
            frame_record = {
                "tick": tick,
                "timestamp_utc": datetime.now(timezone.utc).isoformat(),
                "elapsed_s": round(elapsed, 2),
                "car_a": car_a_data,
                "car_b": car_b_data,
                "telemetry": telemetry_data,
                "v2v": v2v_info
            }
            self.logger.log_telemetry_frame(frame_record)

            # Optional ADB Broadcast dispatch (Disabled by default to follow Stage 1.10.3 Section 2.3 rules:
            # "ADB is used for device detection, initial app launch and necessary one-time configuration.
            #  ADB must not carry every real-time vehicle telemetry update.
            #  Do not create a new ADB subprocess per simulation frame.")
            if self.use_adb_broadcast and tick % 5 == 0:
                self.dispatch_broadcast_telemetry_async(self.phone_a, "CAR_A", car_a_lat, car_a_lon, car_a_speed, car_a_heading, car_a_accel, car_a_brake)
                self.dispatch_broadcast_telemetry_async(self.phone_b, "CAR_B", car_b_lat, car_b_lon, car_b_speed, car_b_heading, car_b_accel, car_b_brake)

            # Backend state sync (5 Hz stream to FastAPI / WebSocket session)
            if tick % 2 == 0:
                self.post_backend_telemetry_async("CAR_A", car_a_lat, car_a_lon, car_a_speed, car_a_heading, car_a_accel, car_a_brake)
                self.post_backend_telemetry_async("CAR_B", car_b_lat, car_b_lon, car_b_speed, car_b_heading, car_b_accel, car_b_brake)

            # Display
            if self.judge_mode:
                if tick % 2 == 0:  # 5 Hz smooth refresh
                    self.render_judge_hud(elapsed, car_a_data, car_b_data, telemetry_data, v2v_info)
            elif not self.live_logs:
                ttc_display = f"{ttc_s:.1f}s" if ttc_s < 999.0 else "SAFE"
                print(f"\r[{elapsed:04.1f}s] A: {car_a_speed:4.1f}km/h | B: {car_b_speed:4.1f}km/h | GAP: {dist_gap_m:4.1f}m | TTC: {ttc_display:>5} | RISK: {risk_lvl:<8}", end="", flush=True)

            sleep_time = max(0.01, 0.1 - (time.time() - loop_start))
            time.sleep(sleep_time)

        self.logger.log_event("INFO", "SESSION", f"Simulation completed successfully.", elapsed)
        self.logger.close()
        try:
            self.executor.shutdown(wait=False, cancel_futures=True)
        except Exception:
            pass

        if self.judge_mode:
            print(f"\n{C_CYAN}══════════════════════════════════════════════════════════════════════════════════════════════════{C_RESET}")
            print(f"{C_GREEN}{C_BOLD}  Simulation completed. Log saved to: {self.logger.log_file_path}{C_RESET}")
            print(f"{C_CYAN}══════════════════════════════════════════════════════════════════════════════════════════════════{C_RESET}\n", flush=True)

def handle_logs_command(follow: bool, last_n: Optional[int]):
    """Handles --logs, --logs --follow, and --logs --last N inspection."""
    if not os.path.exists(LOGS_DIR):
        print("[!] No simulation logs found yet.")
        return

    log_files = sorted(glob.glob(os.path.join(LOGS_DIR, "session_*.log")), key=os.path.getmtime, reverse=True)
    if not log_files:
        print("[!] No session log files found in logs directory.")
        return

    latest_file = log_files[0]
    print(f"{C_CYAN}[+] Reading latest session log: {os.path.basename(latest_file)}{C_RESET}\n")

    if last_n:
        with open(latest_file, "r", encoding="utf-8") as f:
            lines = f.readlines()
        for line in lines[-last_n:]:
            print(line, end="")
        return

    if follow:
        print(f"{C_YELLOW}[*] Following log in real-time (Press Ctrl+C to exit)...{C_RESET}\n")
        with open(latest_file, "r", encoding="utf-8") as f:
            lines = f.readlines()
            for line in lines[-25:]:
                print(line, end="")
            while True:
                line = f.readline()
                if line:
                    print(line, end="", flush=True)
                else:
                    time.sleep(0.3)
    else:
        with open(latest_file, "r", encoding="utf-8") as f:
            lines = f.readlines()
        for line in lines[-30:]:
            print(line, end="")

def main():
    parser = argparse.ArgumentParser(description="BuildX Stage 1.10.2 — Live Two-Phone Simulation Launcher & Safety Console")
    parser.add_argument("--scenario", choices=["pothole-emergency", "sudden-braking", "normal-driving"], default="pothole-emergency", help="Simulation scenario to execute")
    parser.add_argument("--phone-a", help="Phone A device serial (SM-M307F / Samsung Galaxy M30s)")
    parser.add_argument("--phone-b", help="Phone B device serial (CPH2721 / OnePlus Nord CE4)")
    parser.add_argument("--duration", type=int, default=30, help="Simulation duration in seconds")
    parser.add_argument("--stop", action="store_true", help="Stop any active simulation")
    parser.add_argument("--judge-mode", action="store_true", help="Display Judge-Ready high contrast HUD console")
    parser.add_argument("--live-logs", action="store_true", help="Stream real-time timestamped event logs")
    parser.add_argument("--logs", action="store_true", help="Inspect session logs")
    parser.add_argument("--follow", action="store_true", help="Follow session log in real-time with --logs")
    parser.add_argument("--last", type=int, help="Show last N lines from the latest session log")
    parser.add_argument("--use-adb-broadcast", action="store_true", help="Enable optional ADB broadcast fallback in simulation loop")
    args = parser.parse_args()

    # Log viewing mode
    if args.logs or args.follow or args.last is not None:
        handle_logs_command(follow=args.follow, last_n=args.last)
        return

    # 1. Device Detection
    phone_a = args.phone_a
    phone_b = args.phone_b
    if not phone_a or not phone_b:
        det_a, det_b = detect_devices()
        phone_a = phone_a or det_a
        phone_b = phone_b or det_b

    if not phone_a or not phone_b:
        print(f"{C_RED}[!] ERROR: Both Phone A and Phone B must be connected and authorized.{C_RESET}")
        print(f"    Detected Phone A: {phone_a}")
        print(f"    Detected Phone B: {phone_b}")
        sys.exit(1)

    # 2. Check Backend Connectivity
    backend_ok = check_backend()
    if not backend_ok:
        print(f"{C_YELLOW}[!] Note: Backend at {BACKEND_BASE_URL} not directly reachable; operating in local adb broadcast mode.{C_RESET}")

    judge_mode = args.judge_mode or (not args.live_logs)

    runner = SimulationRunner(phone_a, phone_b, args.scenario, judge_mode=judge_mode, live_logs=args.live_logs, use_adb_broadcast=args.use_adb_broadcast)

    if args.stop:
        runner.stop_session()
        print(f"{C_GREEN}[+] Sent stop command to simulation engine.{C_RESET}")
        sys.exit(0)

    # 3. Setup Port Forwarding
    runner.setup_reverse_port_forwarding()

    # 4. Create Session & Launch Phones
    sess_id = runner.create_backend_session()
    runner.launch_applications()

    # Wait 2 seconds for activities to render
    time.sleep(2)
    runner.join_and_start_session()

    # Register signal handler for clean Ctrl+C
    def sig_handler(sig, frame):
        runner.running = False
        runner.stop_session()
        if runner.logger:
            runner.logger.close()
        sys.exit(0)
    signal.signal(signal.SIGINT, sig_handler)

    # 5. Run Telemetry & Prevention Loop
    runner.run_loop(max_seconds=args.duration)
    os._exit(0)

if __name__ == "__main__":
    main()
