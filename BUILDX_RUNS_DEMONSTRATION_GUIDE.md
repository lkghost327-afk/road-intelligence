# BuildX Stage 1.10.4 — Demonstration Suite Guide (`runs/`)

**Target Audience:** Hackathon Judges, Automotive Safety Evaluators, Systems Architects  
**Location:** `C:\BuildX\runs\`  
**Date:** 05 November 2026  
**Status:** **READY FOR JUDGE DEMONSTRATIONS**

---

## 1. Introduction

The **BuildX Demonstration Suite** (`runs/`) is a comprehensive, standalone suite of ten runnable Python scripts designed to showcase every facet of the BuildX automotive intelligence platform in a real-time, interactive, and verifiable manner.

Each script is fully self-contained, provides clean colored ANSI logging to stdout, automatically writes persistent logs to `runs/session_logs/`, captures high-resolution screenshots to `runs/screenshots/`, and supports standard `--help` and CLI parameter overrides.

---

## 2. Quick Execution Cheat-Sheet

```powershell
# Open interactive single-keystroke launcher menu
python runs/run_demo.py

# Run the complete orchestrated 3-minute judge demonstration
python runs/10_full_judge_demonstration.py

# Or run individual capability demos:
python runs/01_environment_preflight.py             # 1. Dual Device & Cloud Preflight
python runs/02_live_map_demo.py                     # 2. Live Vector Map & UI Verification
python runs/03_camera_detection_demo.py             # 3. Camera Perception & AI HUD
python runs/04_camera_accuracy_evaluation.py        # 4. Accuracy & False-Alarm Suppression
python runs/05_offline_v2v_demo.py                  # 5. Direct BLE Peer-to-Peer V2V
python runs/06_ahead_warning_demo.py                # 6. Ahead Corridor & 3D NIRA HUD Ribbon
python runs/07_collision_prevention_simulation.py   # 7. Two-Vehicle Collision Risk (TTC)
python runs/08_junction_reporting_demo.py           # 8. External Twin Junction Reporting
python runs/09_field_validation_logger.py           # 9. Controlled Field Tests (A through F)
```

---

## 3. Script-by-Script Breakdown

### `01_environment_preflight.py`
- **What it does:** Verifies that both physical phones (Samsung Galaxy M30s and OnePlus Nord CE4) are connected via ADB, queries battery levels, thermal metrics, and uptime; verifies the BuildX FastAPI backend and PostgreSQL/PostGIS database; and probes the Viper Vision Supabase database.
- **Physical Phone Action:** None (read-only health audit).
- **Expected Output:** Green `[PASS]` for Phone A, Phone B, Backend, and Supabase.

### `02_live_map_demo.py`
- **What it does:** Launches the MapLibre Native map on both devices, toggles basemap styles (CARTO Dark Matter / Voyager), switches vehicle tracking alignment modes (ROAD / COMPASS / NORTH-UP), and verifies that the `🚨 V2V TEST` button on Phone B is fully visible and not clipped.
- **Physical Phone Action:** Opens Map tab and captures synchronized screencaps.
- **Artifacts:** `runs/screenshots/map_phoneB_layout_fixed_*.png` and `map_phoneA_live_*.png`.

### `03_camera_detection_demo.py`
- **What it does:** Switches the device to the Camera tab, starts the CameraX preview stream, feeds frames to `NanoDetHazardInferenceEngine.kt`, and runs on-device object detection with bounding box overlays and real-time FPS telemetry.
- **Physical Phone Action:** Opens Camera view and begins real-time perception.
- **Artifacts:** `runs/screenshots/camera_demo_*.png`.

### `04_camera_accuracy_evaluation.py`
- **What it does:** Evaluates the NanoDet-Plus model against the holdout test set (107 images), displays Precision, Recall, F1-scores, and mAP@0.5 per class, and evaluates latency percentiles and temporal tracker suppression efficiency.
- **Expected Output:** Formatted ASCII evaluation table and false warning metrics.

### `05_offline_v2v_demo.py`
- **What it does:** Proves direct, zero-cloud peer-to-peer V2V communication via Bluetooth Low Energy (BLE) GATT Server/Client architecture. Phone A broadcasts an emergency hazard; Phone B receives it within sub-100ms air latency and persists it to local Room SQLite before rendering the warning banner.
- **Physical Phone Action:** Opens V2V screen on both devices and broadcasts an alert.
- **Artifacts:** `runs/screenshots/v2v_phoneA_ready_*.png` and `v2v_phoneB_ready_*.png`.

### `06_ahead_warning_demo.py`
- **What it does:** Tests the Ahead-of-Vehicle Warning Corridor logic (`AheadHazardEngine.kt`). Scrolls the top controls on Phone B, taps the `🚨 V2V TEST` button, and demonstrates the immediate trigger of the `AheadWarningBanner` and the 3D perspective corridor HUD ribbon.
- **Physical Phone Action:** Scrolls controls, taps V2V TEST, renders warning banner.
- **Artifacts:** `runs/screenshots/ahead_warning_*.png`.

### `07_collision_prevention_simulation.py`
- **What it does:** Demonstrates the two-vehicle collision risk prevention scenario. Phone A is configured as the Lead Vehicle and Phone B as the Following Vehicle. The in-process simulation engine calculates Time-To-Collision (TTC) dynamically, triggering an urgent Collision Alert when $TTC \le 2.5\text{ s}$ and $\text{distance} \le 50\text{ m}$.
- **Physical Phone Action:** Both phones enter simulation mode and display vehicle avatars.
- **Artifacts:** `runs/screenshots/sim_lead_phoneA_*.png` and `sim_trailing_phoneB_*.png`.

### `08_junction_reporting_demo.py`
- **What it does:** The flagship external integration demo. Consolidates hazards around a selected junction, strictly validates the required format `{JUNCTION COORDINATES: <lat>, <lon>; HAZARD SPOTTED: <hazards>}`, submits to the backend, forwards to Supabase `twin_hazards`, and renders under Tab 5 of the live Viper Vision Streamlit web app with `[Approve]` and `[Reject]` buttons.
- **Expected Output:** HTTP 201 Created with record ID and live Streamlit display confirmation.

### `09_field_validation_logger.py`
- **What it does:** Executes the automated evaluation sequence for Tests A through F (pothole pass, speed breaker, clean asphalt, corridor discrimination, GPS stability, offline recovery) and exports a structured CSV log file.
- **Artifacts:** `runs/field_validation_log_*.csv`.

### `10_full_judge_demonstration.py`
- **What it does:** Sequentially executes demonstrations 1 through 9 in a smooth, continuous ~3-minute sequence, generating a final executive summary scoreboard for judges.

---

## 4. Live Cloud Digital Twin Verification
To inspect live junction reports generated by the demonstration suite:
1. Open any browser: **`https://bjowlbhatngdzf5nzuvhsr.streamlit.app/`**
2. Click on **Tab 4 — `Permanent twin`**
3. Scroll down to the dedicated section titled **`From the BuildX app`**
4. Observe the newly submitted junction report cards with exact coordinates, consolidated hazard descriptions, timestamps, and interactive **`[Approve]`** and **`[Reject]`** buttons!
