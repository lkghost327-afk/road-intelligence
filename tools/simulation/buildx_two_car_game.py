#!/usr/bin/env python3
"""
BuildX Stage 1.9 — Two-Car Interactive Road Driving Simulation Game
Realistic road environment, detailed vehicle models, dynamic hazard generation toolbar,
ahead-of-vehicle lookahead corridor calculation, driver warning HUD, and live BuildX pipeline integration.

Vehicle Controls:
  CAR_A (Sports Coupe - Blue):
    W: Accelerate
    S: Brake / Reverse
    A: Steer Left
    D: Steer Right
    Q: Emergency Hard Brake (Near-Miss)
    E: Quick Pothole Injection

  CAR_B (Executive Sedan - Gold/Silver):
    Up Arrow:    Accelerate
    Down Arrow:  Brake / Reverse
    Left Arrow:  Steer Left
    Right Arrow: Steer Right
    Period (.):  Emergency Hard Brake
    Slash (/):   Quick Speed Breaker Injection

Hazard Generation Controls:
  - Click on any Hazard Tool button, then click on the road to place it!
  - Click 'Spawn Ahead Car A' or 'Spawn Ahead Car B'
  - Toggle 'Auto Hazard Spawner' for continuous road challenge
  - Choose Severity (Low / Med / High)
  - Clear / Reset Hazards
"""

import argparse
import base64
import json
import math
import os
import queue
import random
import subprocess
import sys
import threading
import time
import urllib.request
import uuid
from typing import Dict, Any, Optional, Tuple, List

DEFAULT_ADB_PATH = os.path.expandvars(r"%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe")
if not os.path.exists(DEFAULT_ADB_PATH):
    DEFAULT_ADB_PATH = "adb"

DEFAULT_RECEIVER = "com.example.roadintelligence/.simulation.SimulationBroadcastReceiver"
DEFAULT_ACTION = "com.buildx.DEBUG_SIMULATION"
PROTOCOL_VERSION = "buildx.sim.v1"
EARTH_RADIUS_METERS = 6_371_000.0
BACKEND_URL = os.environ.get("BUILDX_BACKEND_URL", "http://127.0.0.1:8088/api/v1/events")


def compute_destination_point(lat_deg: float, lon_deg: float, distance_m: float, heading_deg: float) -> Tuple[float, float]:
    """Calculates forward destination coordinate given distance and bearing on spherical Earth."""
    if distance_m <= 0.00001:
        return lat_deg, lon_deg

    lat_rad = math.radians(lat_deg)
    lon_rad = math.radians(lon_deg)
    heading_rad = math.radians(heading_deg)
    angular_dist = distance_m / EARTH_RADIUS_METERS

    sin_lat = math.sin(lat_rad)
    cos_lat = math.cos(lat_rad)
    sin_dist = math.sin(angular_dist)
    cos_dist = math.cos(angular_dist)

    next_lat_rad = math.asin(sin_lat * cos_dist + cos_lat * sin_dist * math.cos(heading_rad))
    next_lon_rad = lon_rad + math.atan2(
        math.sin(heading_rad) * sin_dist * cos_lat,
        cos_dist - sin_lat * math.sin(next_lat_rad)
    )

    norm_lon = ((math.degrees(next_lon_rad) + 540.0) % 360.0) - 180.0
    norm_lat = max(-90.0, min(90.0, math.degrees(next_lat_rad)))
    return norm_lat, norm_lon


def haversine_distance(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    """Haversine distance between two coordinates in metres."""
    dlat = math.radians(lat2 - lat1)
    dlon = math.radians(lon2 - lon1)
    a = math.sin(dlat / 2.0)**2 + math.cos(math.radians(lat1)) * math.cos(math.radians(lat2)) * math.sin(dlon / 2.0)**2
    c = 2.0 * math.atan2(math.sqrt(a), math.sqrt(1.0 - a))
    return EARTH_RADIUS_METERS * c


class AdbDeviceBridge:
    """Manages asynchronous ADB broadcast dispatch to a physical Android phone with drop-if-busy backpressure."""

    def __init__(self, serial: str, adb_path: str = DEFAULT_ADB_PATH):
        self.serial = serial
        self.adb = adb_path
        self._command_queue: queue.Queue = queue.Queue(maxsize=1)
        self._is_in_flight = False
        self._lock = threading.Lock()
        self._running = True
        self._worker_thread = threading.Thread(target=self._worker_loop, daemon=True)
        self._worker_thread.start()

    def send_broadcast_sync(self, payload: Dict[str, Any], timeout_sec: float = 3.0) -> Tuple[bool, str]:
        json_str = json.dumps(payload, separators=(',', ':'))
        b64_str = base64.b64encode(json_str.encode('utf-8')).decode('ascii')
        cmd = [
            self.adb, "-s", self.serial, "shell", "am", "broadcast",
            "-a", DEFAULT_ACTION,
            "-n", DEFAULT_RECEIVER,
            "--es", "payload_b64", b64_str
        ]
        try:
            res = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout_sec)
            return (res.returncode == 0, res.stdout.strip())
        except Exception as e:
            return (False, str(e))

    def queue_broadcast(self, payload: Dict[str, Any]):
        with self._lock:
            if self._is_in_flight or not self._command_queue.empty():
                return  # Drop frame: previous broadcast still running; prevents Binder exhaustion on device
        try:
            self._command_queue.put_nowait(payload)
        except queue.Full:
            pass

    def _worker_loop(self):
        while self._running:
            try:
                payload = self._command_queue.get(timeout=0.2)
                with self._lock:
                    self._is_in_flight = True
                try:
                    self.send_broadcast_sync(payload, timeout_sec=2.0)
                finally:
                    with self._lock:
                        self._is_in_flight = False
                    self._command_queue.task_done()
            except queue.Empty:
                continue
            except Exception:
                pass

    def stop(self):
        self._running = False


class SimulatedVehicle:
    """Rigid vehicle dynamic model with steering, acceleration, braking and orientation."""

    def __init__(self, vehicle_id: str, init_x: float, init_y: float, init_heading: float,
                 base_lat: float = 12.9716, base_lon: float = 77.5946, car_type: str = "coupe"):
        self.vehicle_id = vehicle_id
        self.local_x = init_x
        self.local_y = init_y
        self.heading_deg = init_heading
        self.speed_mps = 0.0
        self.brake_state = "NORMAL"  # NORMAL, BRAKING, HARD_BRAKE
        self.car_type = car_type  # coupe (Car A) or sedan (Car B)

        self.base_lat = base_lat
        self.base_lon = base_lon
        self.lat = base_lat
        self.lon = base_lon

        # Physics tuning
        self.max_speed_mps = 35.0   # ~126 km/h
        self.max_accel = 6.5        # m/s^2
        self.normal_brake = 8.0     # m/s^2
        self.hard_brake = 16.0      # m/s^2
        self.steer_rate = 55.0      # deg/sec at low speed

        # Controls
        self.key_up = False
        self.key_down = False
        self.key_left = False
        self.key_right = False
        self.key_hard_brake = False

        self.last_injected_event: Optional[str] = None
        self._sync_geo_coords()

    def _sync_geo_coords(self):
        self.lat = self.base_lat + (self.local_y / 111132.954)
        cos_lat = math.cos(math.radians(self.base_lat))
        self.lon = self.base_lon + (self.local_x / (111412.84 * cos_lat))

    def update_physics(self, dt: float):
        # 1. Acceleration / Braking
        accel = 0.0
        if self.key_hard_brake:
            self.brake_state = "HARD_BRAKE"
            accel = -self.hard_brake
        elif self.key_down:
            if self.speed_mps > 0.5:
                self.brake_state = "BRAKING"
                accel = -self.normal_brake
            else:
                self.brake_state = "NORMAL"
                accel = -self.max_accel * 0.4  # Reverse
        elif self.key_up:
            self.brake_state = "NORMAL"
            accel = self.max_accel
        else:
            self.brake_state = "NORMAL"
            accel = -1.2 * math.copysign(1.0, self.speed_mps) if abs(self.speed_mps) > 0.2 else 0.0

        self.speed_mps += accel * dt
        if not self.key_down and not self.key_up and abs(self.speed_mps) < 0.2:
            self.speed_mps = 0.0

        self.speed_mps = max(-8.0, min(self.max_speed_mps, self.speed_mps))

        # 2. Steering (speed-dependent)
        if abs(self.speed_mps) > 0.1:
            speed_factor = max(0.2, min(1.0, 15.0 / (abs(self.speed_mps) + 5.0)))
            steer_dir = 1.0 if self.speed_mps >= 0 else -1.0
            if self.key_left:
                self.heading_deg = (self.heading_deg - self.steer_rate * speed_factor * dt * steer_dir) % 360.0
            if self.key_right:
                self.heading_deg = (self.heading_deg + self.steer_rate * speed_factor * dt * steer_dir) % 360.0

        # 3. Movement
        rad = math.radians(self.heading_deg)
        dx = math.sin(rad) * self.speed_mps * dt
        dy = math.cos(rad) * self.speed_mps * dt

        self.local_x += dx
        self.local_y += dy
        self._sync_geo_coords()

    def create_telemetry_payload(self) -> Dict[str, Any]:
        return {
            "protocol_version": PROTOCOL_VERSION,
            "source": "SIMULATOR",
            "is_simulated": True,
            "vehicle_id": self.vehicle_id,
            "command": "TELEMETRY_UPDATE",
            "lat": self.lat,
            "lon": self.lon,
            "speed_mps": self.speed_mps,
            "heading": self.heading_deg,
            "brake_state": self.brake_state,
            "linear_accel_z": 0.0 if self.brake_state == "NORMAL" else 4.5,
            "accuracy_m": 2.0,
            "timestamp_utc_ms": int(time.time() * 1000)
        }

    def create_event_payload(self, event_type: str, severity: float = 0.85, confidence: float = 0.95,
                             event_id: Optional[str] = None) -> Dict[str, Any]:
        eid = event_id or str(uuid.uuid4())
        self.last_injected_event = f"{event_type}_{eid[:8]}"
        return {
            "protocol_version": PROTOCOL_VERSION,
            "source": "SIMULATOR",
            "is_simulated": True,
            "vehicle_id": self.vehicle_id,
            "command": "INJECT_HAZARD",
            "event_id": eid,
            "event_type": event_type,
            "severity": severity,
            "confidence": confidence,
            "lat": self.lat,
            "lon": self.lon,
            "heading": self.heading_deg,
            "timestamp_utc_ms": int(time.time() * 1000)
        }


class TwoCarDrivingSimulator:
    """Production Two-Car Desktop Simulation Game with full road graphics and hazard tools."""

    def __init__(self, phone_a_serial: Optional[str] = None, phone_b_serial: Optional[str] = None):
        self.phone_a_serial = phone_a_serial
        self.phone_b_serial = phone_b_serial

        self.bridge_a = AdbDeviceBridge(phone_a_serial) if phone_a_serial else None
        self.bridge_b = AdbDeviceBridge(phone_b_serial) if phone_b_serial else None

        # Car A leads, Car B follows by ~40 meters
        self.car_a = SimulatedVehicle("CAR_A", init_x=60.0, init_y=5.0, init_heading=90.0, car_type="coupe")
        self.car_b = SimulatedVehicle("CAR_B", init_x=15.0, init_y=5.0, init_heading=90.0, car_type="sedan")

        # Hazards on the road
        self.hazards: List[Dict[str, Any]] = []
        self._seed_initial_hazards()

        # Dynamic generator state
        self.active_tool: str = "POTHOLE"
        self.active_severity: float = 0.85
        self.auto_spawner_active: bool = False
        self.last_auto_spawn_time: float = 0.0

        # Ahead corridor alert state for Car B
        self.active_ahead_alert: Optional[Dict[str, Any]] = None
        self.last_telemetry_time = 0.0
        self.running = True

    def _seed_initial_hazards(self):
        """Seed initial hazards ahead along the road."""
        self.hazards.extend([
            {"id": "pothole_init_1", "type": "POTHOLE", "x": 120.0, "y": 6.0, "severity": 0.88, "creator": "MAP"},
            {"id": "speed_init_1", "type": "SPEED_BREAKER", "x": 180.0, "y": 5.0, "severity": 0.70, "creator": "MAP"},
            {"id": "crack_init_1", "type": "ROAD_CRACK", "x": 230.0, "y": 4.0, "severity": 0.65, "creator": "MAP"},
            {"id": "debris_init_1", "type": "DEBRIS", "x": 290.0, "y": 7.0, "severity": 0.75, "creator": "MAP"},
            {"id": "accident_init_1", "type": "ACCIDENT", "x": 360.0, "y": 6.0, "severity": 0.95, "creator": "MAP"},
        ])

    def add_hazard(self, h_type: str, x: float, y: float, severity: float = 0.85, creator: str = "USER") -> str:
        eid = str(uuid.uuid4())
        # Calculate approximate geo coordinates
        cos_lat = math.cos(math.radians(12.9716))
        lat = 12.9716 + (y / 111132.954)
        lon = 77.5946 + (x / (111412.84 * cos_lat))

        hazard = {
            "id": eid,
            "type": h_type,
            "x": x,
            "y": y,
            "lat": lat,
            "lon": lon,
            "severity": severity,
            "creator": creator,
            "created_at": time.time()
        }
        self.hazards.append(hazard)
        print(f"[SIMULATOR] Created {h_type} at (x={x:.1f}, y={y:.1f}) severity={severity}")

        # Dispatch to backend in background thread
        threading.Thread(target=self._post_hazard_to_backend, args=(hazard,), daemon=True).start()
        return eid

    def _post_hazard_to_backend(self, hazard: Dict[str, Any]):
        payload = {
            "client_event_id": hazard["id"],
            "source": "SIMULATOR",
            "is_simulated": True,
            "type": hazard["type"].lower(),
            "confidence": 0.95,
            "gps": {
                "lat": hazard["lat"],
                "lon": hazard["lon"],
                "accuracy": 2.0
            },
            "bearing": 90.0,
            "timestamp": int(hazard["created_at"] * 1000),
            "metadata": {
                "severity": hazard["severity"],
                "creator": hazard["creator"]
            }
        }
        try:
            req = urllib.request.Request(
                BACKEND_URL,
                data=json.dumps(payload).encode('utf-8'),
                headers={"Content-Type": "application/json"}
            )
            with urllib.request.urlopen(req, timeout=3.0) as resp:
                print(f"[SIMULATOR] Backend ingested hazard {hazard['type']} ({hazard['id'][:8]}): HTTP {resp.status}")
        except Exception as e:
            # Backend might be offline or relaying; non-fatal
            pass

    def spawn_ahead_of_car(self, car: SimulatedVehicle, distance_ahead: float = 35.0):
        rad = math.radians(car.heading_deg)
        x = car.local_x + math.sin(rad) * distance_ahead
        y = car.local_y + math.cos(rad) * distance_ahead
        self.add_hazard(self.active_tool, x, y, self.active_severity, creator=car.vehicle_id)

    def evaluate_ahead_corridor(self):
        """Calculates forward corridor for Car B and triggers ahead warnings."""
        car = self.car_b
        rad = math.radians(car.heading_deg)
        dir_x = math.sin(rad)
        dir_y = math.cos(rad)
        perp_x = -dir_y
        perp_y = dir_x

        best_hazard = None
        min_dist = float("inf")

        for h in self.hazards:
            dx = h["x"] - car.local_x
            dy = h["y"] - car.local_y

            dist_forward = dx * dir_x + dy * dir_y
            dist_lateral = abs(dx * perp_x + dy * perp_y)

            # Corridor definition: ahead 5m to 160m, within lateral 8m
            if 3.0 < dist_forward <= 160.0 and dist_lateral <= 7.0:
                if dist_forward < min_dist:
                    min_dist = dist_forward
                    best_hazard = (h, dist_forward)

        if best_hazard:
            h, dist = best_hazard
            speed_kmh = car.speed_mps * 3.6
            eta_sec = (dist / car.speed_mps) if car.speed_mps > 1.0 else 99.0
            self.active_ahead_alert = {
                "hazard": h,
                "distance_m": dist,
                "eta_sec": eta_sec,
                "speed_kmh": speed_kmh
            }
        else:
            self.active_ahead_alert = None

    def tick(self, dt: float):
        self.car_a.update_physics(dt)
        self.car_b.update_physics(dt)

        self.evaluate_ahead_corridor()

        # Auto hazard generator
        now = time.time()
        if self.auto_spawner_active and now - self.last_auto_spawn_time >= 4.0:
            self.last_auto_spawn_time = now
            types = ["POTHOLE", "SPEED_BREAKER", "ROAD_CRACK", "DEBRIS", "MANHOLE", "NEAR_MISS"]
            chosen = random.choice(types)
            lead_car = self.car_a if self.car_a.local_x > self.car_b.local_x else self.car_b
            rad = math.radians(lead_car.heading_deg)
            dist = random.uniform(30.0, 60.0)
            lateral_offset = random.choice([-2.5, 2.5, 0.0])
            perp_x = -math.cos(rad)
            perp_y = math.sin(rad)
            spawn_x = lead_car.local_x + math.sin(rad) * dist + perp_x * lateral_offset
            spawn_y = lead_car.local_y + math.cos(rad) * dist + perp_y * lateral_offset
            self.add_hazard(chosen, spawn_x, spawn_y, severity=round(random.uniform(0.6, 0.95), 2), creator="AUTO_SPAWNER")

        # Telemetry broadcast to physical phones (rate-limited to 2 Hz for hardware stability)
        if now - self.last_telemetry_time >= 0.5:
            self.last_telemetry_time = now
            if self.bridge_a:
                self.bridge_a.queue_broadcast(self.car_a.create_telemetry_payload())
            if self.bridge_b:
                self.bridge_b.queue_broadcast(self.car_b.create_telemetry_payload())

    def run_gui(self):
        import tkinter as tk
        from tkinter import ttk

        root = tk.Tk()
        root.title("BuildX Stage 1.9 — Two-Car Interactive Road Intelligence Simulator")
        root.geometry("1180x820")
        root.configure(bg="#0B0F19")

        # Top Control & Hazard Generation Toolbar
        toolbar = tk.Frame(root, bg="#111827", padx=8, pady=6)
        toolbar.pack(side=tk.TOP, fill=tk.X)

        title_lbl = tk.Label(toolbar, text="🚗 BuildX Road Sim", font=("Segoe UI", 12, "bold"), fg="#38BDF8", bg="#111827")
        title_lbl.pack(side=tk.LEFT, padx=(4, 12))

        # Tool buttons
        tools = [
            ("🕳️ Pothole", "POTHOLE", "#F97316"),
            ("⚠️ Speed Hump", "SPEED_BREAKER", "#EAB308"),
            ("⚡ Crack", "ROAD_CRACK", "#FB923C"),
            ("🚧 Damage", "ROAD_DAMAGE", "#EF4444"),
            ("📦 Debris", "DEBRIS", "#A855F7"),
            ("⭕ Manhole", "MANHOLE", "#64748B"),
            ("🛑 Near-Miss", "NEAR_MISS", "#EC4899"),
            ("🚨 Accident", "ACCIDENT", "#DC2626")
        ]

        active_btn_ref = {}

        def select_tool(t_id):
            self.active_tool = t_id
            for tid, btn in active_btn_ref.items():
                if tid == t_id:
                    btn.configure(relief=tk.SUNKEN, bg="#1E3A8A")
                else:
                    btn.configure(relief=tk.RAISED, bg="#1F2937")

        for label, t_id, col in tools:
            btn = tk.Button(
                toolbar, text=label, font=("Segoe UI", 9, "bold"),
                bg="#1F2937", fg=col, activebackground="#1E3A8A",
                command=lambda tid=t_id: select_tool(tid),
                relief=tk.RAISED, padx=6, pady=2
            )
            btn.pack(side=tk.LEFT, padx=3)
            active_btn_ref[t_id] = btn

        select_tool("POTHOLE")

        # Action buttons
        sep = tk.Frame(toolbar, width=2, height=24, bg="#374151")
        sep.pack(side=tk.LEFT, padx=8)

        btn_ahead_a = tk.Button(toolbar, text="Ahead Car A", font=("Segoe UI", 9), bg="#2563EB", fg="white",
                                command=lambda: self.spawn_ahead_of_car(self.car_a, 35.0))
        btn_ahead_a.pack(side=tk.LEFT, padx=3)

        btn_ahead_b = tk.Button(toolbar, text="Ahead Car B", font=("Segoe UI", 9), bg="#D97706", fg="white",
                                command=lambda: self.spawn_ahead_of_car(self.car_b, 35.0))
        btn_ahead_b.pack(side=tk.LEFT, padx=3)

        auto_btn = tk.Button(toolbar, text="Auto Spawner: OFF", font=("Segoe UI", 9, "bold"), bg="#374151", fg="white")

        def toggle_auto():
            self.auto_spawner_active = not self.auto_spawner_active
            if self.auto_spawner_active:
                auto_btn.configure(text="Auto Spawner: ON", bg="#16A34A")
            else:
                auto_btn.configure(text="Auto Spawner: OFF", bg="#374151")

        auto_btn.configure(command=toggle_auto)
        auto_btn.pack(side=tk.LEFT, padx=6)

        clear_btn = tk.Button(toolbar, text="Clear All", font=("Segoe UI", 9), bg="#991B1B", fg="white",
                              command=lambda: self.hazards.clear())
        clear_btn.pack(side=tk.RIGHT, padx=4)

        # Main Canvas
        canvas = tk.Canvas(root, bg="#0B0F19", highlightthickness=0)
        canvas.pack(fill=tk.BOTH, expand=True, padx=4, pady=4)

        # Status HUD Label
        status_var = tk.StringVar()
        status_label = tk.Label(root, textvariable=status_var, font=("Consolas", 10), bg="#111827", fg="#F8FAFC",
                                justify=tk.LEFT, padx=12, pady=6)
        status_label.pack(fill=tk.X)

        # Click on Canvas to place hazard at mouse location
        def on_canvas_click(event):
            w = canvas.winfo_width()
            h = canvas.winfo_height()
            cam_x = (self.car_a.local_x + self.car_b.local_x) / 2.0
            cam_y = (self.car_a.local_y + self.car_b.local_y) / 2.0
            scale = 5.0
            # Convert screen to world
            world_x = cam_x + (event.x - w / 2.0) / scale
            world_y = cam_y - (event.y - h / 2.0) / scale
            self.add_hazard(self.active_tool, world_x, world_y, self.active_severity, creator="USER_CLICK")

        canvas.bind("<Button-1>", on_canvas_click)

        # Keyboard Controls
        def on_key_press(event):
            k = event.keysym.lower()
            c = event.char
            # Car A (WASD + Q/E)
            if k == 'w': self.car_a.key_up = True
            elif k == 's': self.car_a.key_down = True
            elif k == 'a': self.car_a.key_left = True
            elif k == 'd': self.car_a.key_right = True
            elif k == 'q':
                self.car_a.key_hard_brake = True
                self.add_hazard("NEAR_MISS", self.car_a.local_x, self.car_a.local_y, severity=0.95, creator="CAR_A")
            elif k == 'e':
                self.spawn_ahead_of_car(self.car_a, 25.0)

            # Car B (Arrows + ./slash)
            elif k == 'up': self.car_b.key_up = True
            elif k == 'down': self.car_b.key_down = True
            elif k == 'left': self.car_b.key_left = True
            elif k == 'right': self.car_b.key_right = True
            elif c == '.' or k == 'period':
                self.car_b.key_hard_brake = True
                self.add_hazard("NEAR_MISS", self.car_b.local_x, self.car_b.local_y, severity=0.95, creator="CAR_B")
            elif c == '/' or k == 'slash':
                self.spawn_ahead_of_car(self.car_b, 25.0)

        def on_key_release(event):
            k = event.keysym.lower()
            c = event.char
            if k == 'w': self.car_a.key_up = False
            elif k == 's': self.car_a.key_down = False
            elif k == 'a': self.car_a.key_left = False
            elif k == 'd': self.car_a.key_right = False
            elif k == 'q': self.car_a.key_hard_brake = False

            elif k == 'up': self.car_b.key_up = False
            elif k == 'down': self.car_b.key_down = False
            elif k == 'left': self.car_b.key_left = False
            elif k == 'right': self.car_b.key_right = False
            elif c == '.' or k == 'period': self.car_b.key_hard_brake = False

        root.bind("<KeyPress>", on_key_press)
        root.bind("<KeyRelease>", on_key_release)

        # Notify devices of simulation start
        start_payload = {
            "protocol_version": PROTOCOL_VERSION,
            "source": "SIMULATOR",
            "is_simulated": True,
            "command": "START_SIMULATION",
            "lat": self.car_a.lat,
            "lon": self.car_a.lon
        }
        if self.bridge_a: self.bridge_a.send_broadcast_sync(start_payload)
        if self.bridge_b: self.bridge_b.send_broadcast_sync(start_payload)

        last_time = time.time()

        # Canvas drawing methods
        def draw_road_environment(cam_x: float, cam_y: float, w: float, h: float, scale: float):
            def w2s(x: float, y: float) -> Tuple[float, float]:
                return (w / 2.0) + (x - cam_x) * scale, (h / 2.0) - (y - cam_y) * scale

            # 1. Grass field background
            canvas.create_rectangle(0, 0, w, h, fill="#0F2D1A", outline="")

            # 2. Road boundaries (-12m to +12m width = 24m wide 4-lane road)
            _, top_shoulder = w2s(cam_x, 12.0)
            _, bot_shoulder = w2s(cam_x, -12.0)

            # Road asphalt
            canvas.create_rectangle(0, top_shoulder, w, bot_shoulder, fill="#1A1F26", outline="")

            # Sidewalks / Curbs
            _, top_curb = w2s(cam_x, 14.5)
            _, bot_curb = w2s(cam_x, -14.5)
            canvas.create_rectangle(0, top_curb, w, top_shoulder, fill="#374151", outline="")
            canvas.create_rectangle(0, bot_shoulder, w, bot_curb, fill="#374151", outline="")

            # Shoulder lines (solid white)
            canvas.create_line(0, top_shoulder, w, top_shoulder, fill="#F8FAFC", width=2)
            canvas.create_line(0, bot_shoulder, w, bot_shoulder, fill="#F8FAFC", width=2)

            # Center divider (double solid yellow)
            _, center_y1 = w2s(cam_x, 0.4)
            _, center_y2 = w2s(cam_x, -0.4)
            canvas.create_line(0, center_y1, w, center_y1, fill="#FACC15", width=2)
            canvas.create_line(0, center_y2, w, center_y2, fill="#FACC15", width=2)

            # Lane dividers (dashed white at y = +6m and y = -6m)
            _, lane_top = w2s(cam_x, 6.0)
            _, lane_bot = w2s(cam_x, -6.0)
            dash_pattern = (12, 12)
            canvas.create_line(0, lane_top, w, lane_top, fill="#94A3B8", width=1.5, dash=dash_pattern)
            canvas.create_line(0, lane_bot, w, lane_bot, fill="#94A3B8", width=1.5, dash=dash_pattern)

            # Roadside trees and buildings along the verge
            # Place decorative scenery repeatedly along the road
            min_block = int((cam_x - w / scale / 2) // 40) - 1
            max_block = int((cam_x + w / scale / 2) // 40) + 1
            for b in range(min_block, max_block):
                bx = b * 40.0
                # Top trees / lamp posts
                tx, ty = w2s(bx, 19.0)
                canvas.create_oval(tx - 10, ty - 10, tx + 10, ty + 10, fill="#166534", outline="#14532D", width=2)
                canvas.create_oval(tx - 4, ty - 4, tx + 4, ty + 4, fill="#22C55E", outline="")

                # Bottom buildings / trees
                if b % 2 == 0:
                    bx_b, by_b = w2s(bx + 10, -22.0)
                    canvas.create_rectangle(bx_b - 14, by_b - 10, bx_b + 14, by_b + 10, fill="#1E293B", outline="#475569")
                else:
                    tx_b, ty_b = w2s(bx + 15, -19.0)
                    canvas.create_oval(tx_b - 10, ty_b - 10, tx_b + 10, ty_b + 10, fill="#15803D", outline="#14532D", width=2)

        def draw_hazard(h: Dict[str, Any], cam_x: float, cam_y: float, w: float, h_screen: float, scale: float):
            def w2s(x: float, y: float) -> Tuple[float, float]:
                return (w / 2.0) + (x - cam_x) * scale, (h_screen / 2.0) - (y - cam_y) * scale

            hx, hy = w2s(h["x"], h["y"])
            htype = h["type"]

            if htype == "POTHOLE":
                # Irregular dark crater depression with cracked rim
                canvas.create_oval(hx - 14, hy - 10, hx + 14, hy + 10, fill="#090D16", outline="#64748B", width=2)
                canvas.create_oval(hx - 9, hy - 6, hx + 9, hy + 6, fill="#030712", outline="")
                canvas.create_text(hx, hy - 16, text="🕳️ POTHOLE", fill="#F97316", font=("Segoe UI", 8, "bold"))

            elif htype == "SPEED_BREAKER":
                # Yellow and black diagonal chevron stripe hump
                hw = 24
                canvas.create_rectangle(hx - hw, hy - 7, hx + hw, hy + 7, fill="#000000", outline="#FACC15", width=2)
                for s in range(-hw + 4, hw, 8):
                    canvas.create_line(s, hy - 6, s + 6, hy + 6, fill="#FACC15", width=3)
                canvas.create_text(hx, hy - 14, text="⚠️ SPEED HUMP", fill="#FACC15", font=("Segoe UI", 8, "bold"))

            elif htype == "ROAD_CRACK":
                # Branching jagged fracture
                canvas.create_line(hx - 18, hy - 8, hx - 6, hy - 2, hx, hy + 4, hx + 12, hy - 4, hx + 20, hy + 6,
                                   fill="#020617", width=3)
                canvas.create_line(hx - 6, hy - 2, hx - 2, hy - 10, fill="#0F172A", width=2)
                canvas.create_line(hx, hy + 4, hx + 6, hy + 12, fill="#0F172A", width=2)
                canvas.create_text(hx, hy - 16, text="⚡ CRACK", fill="#FB923C", font=("Segoe UI", 8, "bold"))

            elif htype == "ROAD_DAMAGE":
                canvas.create_rectangle(hx - 14, hy - 10, hx + 14, hy + 10, fill="#450A0A", outline="#EF4444", width=2)
                canvas.create_text(hx, hy - 16, text="🚧 ROAD DAMAGE", fill="#EF4444", font=("Segoe UI", 8, "bold"))

            elif htype == "DEBRIS":
                # Scattered irregular blocks
                canvas.create_rectangle(hx - 6, hy - 6, hx + 4, hy + 2, fill="#78350F", outline="#D97706")
                canvas.create_rectangle(hx + 2, hy - 8, hx + 10, hy - 2, fill="#713F12", outline="#B45309")
                canvas.create_polygon(hx - 8, hy + 2, hx - 2, hy + 8, hx - 10, hy + 6, fill="#92400E")
                canvas.create_text(hx, hy - 16, text="📦 DEBRIS", fill="#C084FC", font=("Segoe UI", 8, "bold"))

            elif htype == "MANHOLE":
                # Metallic circular ring with concentric cast iron pattern
                canvas.create_oval(hx - 11, hy - 11, hx + 11, hy + 11, fill="#334155", outline="#94A3B8", width=2)
                canvas.create_oval(hx - 6, hy - 6, hx + 6, hy + 6, fill="#1E293B", outline="#64748B")
                canvas.create_text(hx, hy - 16, text="⭕ MANHOLE", fill="#94A3B8", font=("Segoe UI", 8, "bold"))

            elif htype == "ACCIDENT":
                # Two collided vehicles and safety cones
                canvas.create_rectangle(hx - 12, hy - 6, hx + 2, hy + 6, fill="#7F1D1D", outline="#EF4444", width=2)
                canvas.create_rectangle(hx - 2, hy - 8, hx + 12, hy + 4, fill="#B91C1C", outline="#EF4444", width=2)
                # Traffic cones
                for cx, cy in [(hx - 18, hy - 10), (hx + 18, hy - 10), (hx - 18, hy + 10), (hx + 18, hy + 10)]:
                    canvas.create_polygon(cx, cy - 6, cx - 4, cy + 3, cx + 4, cy + 3, fill="#F97316", outline="#FFFFFF")
                canvas.create_text(hx, hy - 18, text="🚨 ACCIDENT SCENE", fill="#EF4444", font=("Segoe UI", 9, "bold"))

            elif htype == "NEAR_MISS":
                # Rubber skid marks
                canvas.create_line(hx - 16, hy - 4, hx + 16, hy - 4, fill="#0F172A", width=4)
                canvas.create_line(hx - 16, hy + 4, hx + 16, hy + 4, fill="#0F172A", width=4)
                canvas.create_text(hx, hy - 14, text="🛑 HARD BRAKING", fill="#F43F5E", font=("Segoe UI", 8, "bold"))

        def draw_vehicle(car: SimulatedVehicle, cam_x: float, cam_y: float, w: float, h_screen: float, scale: float):
            def w2s(x: float, y: float) -> Tuple[float, float]:
                return (w / 2.0) + (x - cam_x) * scale, (h_screen / 2.0) - (y - cam_y) * scale

            cx, cy = w2s(car.local_x, car.local_y)
            rad = math.radians(car.heading_deg)
            dir_x = math.sin(rad)
            dir_y = -math.cos(rad)  # Screen Y goes down
            perp_x = -dir_y
            perp_y = dir_x

            # 1. Forward Headlight Cones (projected on asphalt)
            beam_length = 65.0
            beam_spread = 22.0
            hl1_x = cx + dir_x * 12 + perp_x * 5
            hl1_y = cy + dir_y * 12 + perp_y * 5
            hl2_x = cx + dir_x * 12 - perp_x * 5
            hl2_y = cy + dir_y * 12 - perp_y * 5

            p_far_left = (cx + dir_x * beam_length - perp_x * beam_spread, cy + dir_y * beam_length - perp_y * beam_spread)
            p_far_right = (cx + dir_x * beam_length + perp_x * beam_spread, cy + dir_y * beam_length + perp_y * beam_spread)

            # Translucent headlight polygon
            canvas.create_polygon(
                hl1_x, hl1_y, p_far_right[0], p_far_right[1],
                p_far_left[0], p_far_left[1], hl2_x, hl2_y,
                fill="#FEF08A", outline="", stipple="gray25"
            )

            # Vehicle body dimensions (in pixels on screen)
            length = 22.0 if car.car_type == "sedan" else 19.0
            width = 10.0

            # 2. Four Wheels with Rubber Tires & Rims
            wheel_offset_f = length * 0.65
            wheel_offset_r = length * 0.65
            wheel_w = 4.0
            wheel_l = 7.0

            for ox, oy in [(wheel_offset_f, width * 1.05), (wheel_offset_f, -width * 1.05),
                           (-wheel_offset_r, width * 1.05), (-wheel_offset_r, -width * 1.05)]:
                wx = cx + dir_x * ox + perp_x * oy
                wy = cy + dir_y * ox + perp_y * oy
                w_p1 = (wx + dir_x * wheel_l + perp_x * wheel_w, wy + dir_y * wheel_l + perp_y * wheel_w)
                w_p2 = (wx + dir_x * wheel_l - perp_x * wheel_w, wy + dir_y * wheel_l - perp_y * wheel_w)
                w_p3 = (wx - dir_x * wheel_l - perp_x * wheel_w, wy - dir_y * wheel_l - perp_y * wheel_w)
                w_p4 = (wx - dir_x * wheel_l + perp_x * wheel_w, wy - dir_y * wheel_l + perp_y * wheel_w)
                canvas.create_polygon(w_p1, w_p2, w_p3, w_p4, fill="#0F172A", outline="#94A3B8", width=1)

            # 3. Contoured Aerodynamic Car Body
            p1 = (cx + dir_x * length + perp_x * (width * 0.7), cy + dir_y * length + perp_y * (width * 0.7))
            p2 = (cx + dir_x * length - perp_x * (width * 0.7), cy + dir_y * length - perp_y * (width * 0.7))
            p3 = (cx - dir_x * length - perp_x * width, cy - dir_y * length - perp_y * width)
            p4 = (cx - dir_x * length + perp_x * width, cy - dir_y * length + perp_y * width)

            body_color = "#1D4ED8" if car.car_type == "coupe" else "#D97706"
            roof_color = "#1E40AF" if car.car_type == "coupe" else "#B45309"
            outline_col = "#60A5FA" if car.car_type == "coupe" else "#FDE047"

            canvas.create_polygon(p1, p2, p3, p4, fill=body_color, outline=outline_col, width=2)

            # 4. Front & Rear Windshields (Tinted Glass)
            ws_f_p1 = (cx + dir_x * (length * 0.45) + perp_x * (width * 0.75), cy + dir_y * (length * 0.45) + perp_y * (width * 0.75))
            ws_f_p2 = (cx + dir_x * (length * 0.45) - perp_x * (width * 0.75), cy + dir_y * (length * 0.45) - perp_y * (width * 0.75))
            ws_f_p3 = (cx + dir_x * (length * 0.15) - perp_x * (width * 0.7), cy + dir_y * (length * 0.15) - perp_y * (width * 0.7))
            ws_f_p4 = (cx + dir_x * (length * 0.15) + perp_x * (width * 0.7), cy + dir_y * (length * 0.15) + perp_y * (width * 0.7))
            canvas.create_polygon(ws_f_p1, ws_f_p2, ws_f_p3, ws_f_p4, fill="#93C5FD", outline="#38BDF8")

            # Roof
            rf_p1 = (cx + dir_x * (length * 0.15) + perp_x * (width * 0.7), cy + dir_y * (length * 0.15) + perp_y * (width * 0.7))
            rf_p2 = (cx + dir_x * (length * 0.15) - perp_x * (width * 0.7), cy + dir_y * (length * 0.15) - perp_y * (width * 0.7))
            rf_p3 = (cx - dir_x * (length * 0.35) - perp_x * (width * 0.7), cy - dir_y * (length * 0.35) - perp_y * (width * 0.7))
            rf_p4 = (cx - dir_x * (length * 0.35) + perp_x * (width * 0.7), cy - dir_y * (length * 0.35) + perp_y * (width * 0.7))
            canvas.create_polygon(rf_p1, rf_p2, rf_p3, rf_p4, fill=roof_color, outline="")

            # Rear Windshield
            ws_r_p1 = (cx - dir_x * (length * 0.35) + perp_x * (width * 0.7), cy - dir_y * (length * 0.35) + perp_y * (width * 0.7))
            ws_r_p2 = (cx - dir_x * (length * 0.35) - perp_x * (width * 0.7), cy - dir_y * (length * 0.35) - perp_y * (width * 0.7))
            ws_r_p3 = (cx - dir_x * (length * 0.6) - perp_x * (width * 0.65), cy - dir_y * (length * 0.6) - perp_y * (width * 0.65))
            ws_r_p4 = (cx - dir_x * (length * 0.6) + perp_x * (width * 0.65), cy - dir_y * (length * 0.6) + perp_y * (width * 0.65))
            canvas.create_polygon(ws_r_p1, ws_r_p2, ws_r_p3, ws_r_p4, fill="#60A5FA", outline="")

            # 5. Glowing Taillights (Neon red on brake)
            is_braking = car.brake_state in ("BRAKING", "HARD_BRAKE")
            tl_color = "#FF0000" if is_braking else "#7F1D1D"
            tl_size = 5.0 if is_braking else 3.0
            tl1_x = cx - dir_x * length + perp_x * (width * 0.75)
            tl1_y = cy - dir_y * length + perp_y * (width * 0.75)
            tl2_x = cx - dir_x * length - perp_x * (width * 0.75)
            tl2_y = cy - dir_y * length - perp_y * (width * 0.75)
            canvas.create_oval(tl1_x - tl_size, tl1_y - tl_size, tl1_x + tl_size, tl1_y + tl_size, fill=tl_color, outline="#FCA5A5")
            canvas.create_oval(tl2_x - tl_size, tl2_y - tl_size, tl2_x + tl_size, tl2_y + tl_size, fill=tl_color, outline="#FCA5A5")

            # Vehicle Label & Speed
            label_col = "#93C5FD" if car.car_type == "coupe" else "#FDE047"
            canvas.create_text(cx, cy + 30, text=f"{car.vehicle_id} ({car.speed_mps * 3.6:.0f} km/h)",
                               fill=label_col, font=("Segoe UI", 9, "bold"))

        # Main render loop
        def render_loop():
            nonlocal last_time
            now = time.time()
            dt = min(0.05, now - last_time)
            last_time = now

            self.tick(dt)

            canvas.delete("all")
            w = canvas.winfo_width()
            h = canvas.winfo_height()
            if w <= 10 or h <= 10:
                root.after(30, render_loop)
                return

            cam_x = (self.car_a.local_x + self.car_b.local_x) / 2.0
            cam_y = (self.car_a.local_y + self.car_b.local_y) / 2.0
            scale = 5.0  # pixels per meter

            def w2s(x: float, y: float) -> Tuple[float, float]:
                return (w / 2.0) + (x - cam_x) * scale, (h / 2.0) - (y - cam_y) * scale

            # Draw Road
            draw_road_environment(cam_x, cam_y, w, h, scale)

            # Draw Ahead Lookahead Corridor for Car B
            rad_b = math.radians(self.car_b.heading_deg)
            dir_bx = math.sin(rad_b)
            dir_by = -math.cos(rad_b)
            perp_bx = -dir_by
            perp_by = dir_bx

            car_b_sx, car_b_sy = w2s(self.car_b.local_x, self.car_b.local_y)
            lookahead_px = 120.0 * scale
            half_w_px = 6.0 * scale

            c1 = (car_b_sx + perp_bx * half_w_px, car_b_sy + perp_by * half_w_px)
            c2 = (car_b_sx - perp_bx * half_w_px, car_b_sy - perp_by * half_w_px)
            c3 = (car_b_sx + dir_bx * lookahead_px - perp_bx * (half_w_px * 1.5),
                  car_b_sy + dir_by * lookahead_px - perp_by * (half_w_px * 1.5))
            c4 = (car_b_sx + dir_bx * lookahead_px + perp_bx * (half_w_px * 1.5),
                  car_b_sy + dir_by * lookahead_px + perp_by * (half_w_px * 1.5))

            canvas.create_polygon(c1, c2, c3, c4, fill="#3B82F6", outline="#60A5FA", width=1, stipple="gray25")

            # Draw all Hazards
            for hz in self.hazards:
                draw_hazard(hz, cam_x, cam_y, w, h, scale)

            # Draw Vehicles
            draw_vehicle(self.car_a, cam_x, cam_y, w, h, scale)
            draw_vehicle(self.car_b, cam_x, cam_y, w, h, scale)

            # Automotive Ahead-of-Vehicle HUD Alert Card (Top Right / NIRA Dynamics Style)
            if self.active_ahead_alert:
                alert = self.active_ahead_alert
                h_item = alert["hazard"]
                dist = alert["distance_m"]
                eta = alert["eta_sec"]

                hud_x = w - 310
                hud_y = 20
                canvas.create_rectangle(hud_x, hud_y, hud_x + 290, hud_y + 90,
                                        fill="#0F172A", outline="#DC2626", width=2)
                canvas.create_rectangle(hud_x, hud_y, hud_x + 290, hud_y + 24,
                                        fill="#DC2626", outline="")
                canvas.create_text(hud_x + 145, hud_y + 12,
                                   text=f"⚠️ AHEAD WARNING: {h_item['type']}",
                                   fill="#FFFFFF", font=("Segoe UI", 9, "bold"))
                canvas.create_text(hud_x + 20, hud_y + 44,
                                   text=f"Distance: {dist:.0f} m ahead",
                                   fill="#F8FAFC", font=("Consolas", 11, "bold"), anchor="w")
                canvas.create_text(hud_x + 20, hud_y + 64,
                                   text=f"ETA: {eta:.1f} s | Advisory: Reduce Speed",
                                   fill="#FDE047", font=("Consolas", 10), anchor="w")

            # Status Bar Telemetry
            dist_ab = haversine_distance(self.car_a.lat, self.car_a.lon, self.car_b.lat, self.car_b.lon)
            status_text = (
                f"CAR_A (Blue Coupe): {self.car_a.speed_mps * 3.6:.0f} km/h | Heading: {self.car_a.heading_deg:.0f}° | Brk: {self.car_a.brake_state}   |   "
                f"CAR_B (Gold Sedan): {self.car_b.speed_mps * 3.6:.0f} km/h | Heading: {self.car_b.heading_deg:.0f}° | Brk: {self.car_b.brake_state}\n"
                f"Vehicle Separation: {dist_ab:.1f}m | Total Hazards on Road: {len(self.hazards)} | Active Tool: {self.active_tool} (Click Road to Place)\n"
                f"Controls: [Car A: WASD, Q(Brake), E(Ahead)] | [Car B: Arrows, .(Brake), /(Ahead)]"
            )
            status_var.set(status_text)

            root.after(30, render_loop)

        def on_closing():
            stop_payload = {
                "protocol_version": PROTOCOL_VERSION,
                "source": "SIMULATOR",
                "is_simulated": True,
                "command": "STOP_SIMULATION"
            }
            if self.bridge_a:
                self.bridge_a.send_broadcast_sync(stop_payload)
                self.bridge_a.stop()
            if self.bridge_b:
                self.bridge_b.send_broadcast_sync(stop_payload)
                self.bridge_b.stop()
            root.destroy()

        root.protocol("WM_DELETE_WINDOW", on_closing)
        root.after(50, render_loop)
        root.mainloop()


def main():
    parser = argparse.ArgumentParser(description="BuildX Stage 1.9 Two-Car Interactive Driving Simulator")
    parser.add_argument("--phone-a", default=None, help="Phone A serial number (e.g. RZ8MC14FFSZ)")
    parser.add_argument("--phone-b", default=None, help="Phone B serial number (e.g. 938dd09a)")
    args = parser.parse_args()

    # Auto-detect if connected
    phone_a = args.phone_a
    phone_b = args.phone_b
    if not phone_a or not phone_b:
        try:
            adb_cmd = DEFAULT_ADB_PATH if os.path.exists(DEFAULT_ADB_PATH) else "adb"
            out = subprocess.run([adb_cmd, "devices"], capture_output=True, text=True).stdout
            serials = [line.split()[0] for line in out.splitlines()[1:] if "\tdevice" in line]
            if len(serials) >= 2:
                phone_a = serials[0]
                phone_b = serials[1]
                print(f"[AUTO-DETECT] Found connected devices: Phone A={phone_a}, Phone B={phone_b}")
            elif len(serials) == 1:
                phone_a = serials[0]
                print(f"[AUTO-DETECT] Found Phone A={phone_a}")
        except Exception:
            pass

    sim = TwoCarDrivingSimulator(phone_a_serial=phone_a, phone_b_serial=phone_b)
    sim.run_gui()


if __name__ == "__main__":
    main()
