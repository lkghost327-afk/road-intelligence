# BuildX Judge Demonstration Suite (`runs/`)

This directory contains the complete, production-grade, standalone collection of runnable Python demonstration scripts for **BuildX Stage 1.10.4**.

Designed specifically for automotive technology evaluations, hackathon judges, and platform verification engineers, this suite proves all BuildX core safety capabilities end-to-end across **Phone A (Samsung Galaxy M30s)**, **Phone B (OnePlus Nord CE4)**, and the **Viper Vision Cloud Digital Twin**.

---

## 1. Quick Start

### Prerequisites
- Python 3.10+ installed.
- Dependencies installed:
  ```powershell
  pip install -r requirements-run.txt
  ```
- Android SDK platform-tools (`adb.exe`) attached to both physical devices.
- Staging reverse tunnel active on port `8088`.

### Interactive Launcher Menu
Run the central menu to launch any demonstration with one keystroke:
```powershell
python runs/run_demo.py
```

### Direct Script Execution
Run any capability script directly:
```powershell
python runs/01_environment_preflight.py
python runs/02_live_map_demo.py
python runs/03_camera_detection_demo.py
python runs/04_camera_accuracy_evaluation.py
python runs/05_offline_v2v_demo.py
python runs/06_ahead_warning_demo.py
python runs/07_collision_prevention_simulation.py
python runs/08_junction_reporting_demo.py
python runs/09_field_validation_logger.py
python runs/10_full_judge_demonstration.py
```

---

## 2. Demonstration Catalog

| Script | Title | Capability Demonstrated |
|---|---|---|
| `01_environment_preflight.py` | System Pre-Flight Check | Discovers Phone A (Samsung M30s) and Phone B (OnePlus Nord CE4), checks battery, thermal state, uptime, PostgreSQL/PostGIS backend, and Supabase database reachability. |
| `02_live_map_demo.py` | Live MapLibre Navigation | MapLibre Native zero-flicker vector layers, CARTO Voyager/Dark theme toggle, Road/Compass/North tracking modes, and verifies the responsive Phone B UI layout. |
| `03_camera_detection_demo.py` | On-Device AI Camera Perception | Live CameraX stream, NanoDet-Plus lightweight anchor-free perception, bounding box HUD, real-time FPS, and temporal tracker confirmation. |
| `04_camera_accuracy_evaluation.py` | Camera Accuracy & Benchmark | Evaluates test dataset metrics: Precision, Recall, F1-score, mAP@0.5, on-device latency percentiles, and false warnings/km reduction. |
| `05_offline_v2v_demo.py` | Offline Direct BLE V2V | Zero-cellular peer-to-peer V2V message broadcasting, direct BLE GATT reception, sub-100ms air latency, and pre-render Room SQLite persistence. |
| `06_ahead_warning_demo.py` | Ahead-of-Vehicle Warning Corridor | Forward heading cone filtering (150m-200m ahead), off-path noise rejection, AheadWarningBanner heads-up alert, and 3D NIRA perspective HUD ribbon. |
| `07_collision_prevention_simulation.py` | Two-Vehicle Collision Risk | Safe in-process simulation (Lead Vehicle vs Following Vehicle), dynamic Time-To-Collision (TTC <= 2.5s) calculation, and emergency braking alert. |
| `08_junction_reporting_demo.py` | Junction Hazard Reporting | Consolidates nearby road hazards, enforces strict format `{JUNCTION COORDINATES: ...; HAZARD SPOTTED: ...}`, submits to backend, delivers to Supabase `twin_hazards`, and renders in Viper Vision Tab 5 with `[Approve]` and `[Reject]` actions! |
| `09_field_validation_logger.py` | Controlled Field Validation | Executes automated protocol for Tests A through F (pothole pass, speed breaker, clean road, corridor discrimination, GPS stability, offline recovery) and exports CSV log. |
| `10_full_judge_demonstration.py` | Executive Judge Demonstration | Complete ~3-minute orchestrated full-system demonstration running steps 1 through 9 sequentially with structured scoreboard output. |

---

## 3. Physical Hardware Targets

| Parameter | Phone A (Mandatory Primary Target) | Phone B (Secondary Target) |
|---|---|---|
| **Device Model** | Samsung Galaxy M30s (`SM-M307F`) | OnePlus Nord CE4 (`CPH2721`) |
| **Android Version** | Android 11 (API 30) | Android 16 (API 36) |
| **ADB Serial** | `RZ8MC14FFSZ` | `938dd09a` |
| **Display Spec** | 1080 x 2340 px (~404 ppi) | 1080 x 2412 px (~394 ppi) |
| **Stability Status** | 100% Stable (No Watchdog Restarts) | 100% Stable |

---

## 4. Live Cloud Digital Twin Verification
- **Viper Vision Streamlit Web App:** `https://bjowlbhatngdzf5nzuvhsr.streamlit.app/`
- **Tab:** `4 — Permanent twin` ("Permanent twin")
- **Section:** `From the BuildX app`
- **Actions:** Real-time interactive `[Approve]` and `[Reject]` buttons for city authority integration.

---

## 5. Session Logs & Artifacts
- Run logs are recorded automatically to: `runs/session_logs/`
- Real-time device screencaps are saved to: `runs/screenshots/`
- Field test ground truth CSV is saved to: `runs/field_validation_log_*.csv`
