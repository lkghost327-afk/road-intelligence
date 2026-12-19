# BuildX — Road Intelligence & Ahead-of-Vehicle V2V Safety Platform

> **Identify Dangerous Roads Before Accidents Happen.**  
> **Release:** `v1.10.5` • **Target Devices:** Samsung Galaxy M30s (Android 11) & OnePlus Nord CE4 (Android 16)

BuildX is an end-to-end automotive road-safety intelligence platform combining **on-device edge Computer Vision (CameraX + NanoDet-Plus ONNX)**, **internet-free Direct BLE GATT P2P Vehicle-to-Vehicle (V2V) hazard sharing**, **corridor-filtered Ahead-of-Vehicle driver warnings**, **PostGIS + Redis Streams risk scoring**, **Viper Vision junction reporting**, and a **9-tab interactive Judge Operations Console**.

---

## System Architecture

```mermaid
flowchart LR
    A[CameraX + NanoDet-Plus ONNX] --> B[Temporal Hazard Tracker]
    B --> C[Local Room SQLite + Outbox]
    C -->|Direct BLE GATT P2P| D[Trailing Vehicle Phone B]
    D --> E[AheadHazardEngine Corridor Filter]
    E --> F[In-Cabin Driver Warning Banner]
    C -->|REST / Offline Sync| G[FastAPI + PostgreSQL/PostGIS + Redis]
    G --> H[React + MapLibre Judge Console]
    G -->|Authorized Forwarding| I[Viper Vision Junction Dashboard]
```

### Core Capabilities
- **On-Device Camera AI:** CameraX frame pipeline with `NanoDet-Plus-M320` via ONNX Runtime Mobile (`temporal` multi-frame confirmation to suppress road shadows and single-frame false positives).
- **Direct BLE P2P V2V (Internet-Free):** Bidirectional BLE GATT link with negotiated ATT MTU, CRC validation, duplicate suppression, TTL expiration, and persistence-first ACK.
- **Ahead-of-Vehicle Warning Engine (`AheadHazardEngine`):** Filters hazards by relative bearing, along-track distance, and lateral corridor width—preventing false alerts for hazards behind the driver or on parallel/intersecting roads.
- **PostGIS + Redis Streams Backend:** Transactional outbox pattern, spatial-temporal clustering (`ST_DWithin` + carriageway bearing checks), and deterministic risk scoring (`0.40c + 0.40s + 0.20g`).
- **Viper Vision Junction Reporting:** Consolidates eligible hazards within the junction radius into the canonical `{JUNCTION COORDINATES: <LAT>, <LON>; HAZARD SPOTTED: <LIST>}` payload with end-to-end delivery state tracking.
- **Runnable Judge Demo Suite (`runs/`):** 10 standalone Python scripts for preflight, live map, camera AI, offline V2V, ahead warning, collision simulation, junction reporting, and full judge demos.

---

## BuildX Judge Console (Stage 1.10.5)

Every tab features a unified 2D/2.5D interactive road visualization engine (`Car A` blue lead vehicle, `Car B` purple approaching vehicle) with strict `LIVE DEVICE` vs. `SIMULATED / DEMO` data provenance separation.

| 1. System Overview | 2. Autonomous Two-Car Simulation (Spacebar Play/Pause) |
| :---: | :---: |
| ![Overview](docs/screenshots/tab1_overview.png) | ![Simulation](docs/screenshots/tab2_simulation_playing.png) |

| 3. Live MapLibre GIS Corridor | 4. Camera AI (Windshield + FOV Cone) |
| :---: | :---: |
| ![Live Map](docs/screenshots/tab3_live_map.png) | ![Camera AI](docs/screenshots/tab4_camera_ai.png) |

| 5. Direct BLE V2V (P2P) Packet Flow | 6. Ahead Warning Corridor & Off-Path Suppression |
| :---: | :---: |
| ![BLE V2V](docs/screenshots/tab5_v2v_p2p.png) | ![Ahead Warning](docs/screenshots/tab6_ahead_warning.png) |

| 7. Collision Risk & Stopping Envelopes | 8. Junction Reporting (150m Radius + Viper Vision) |
| :---: | :---: |
| ![Collision Risk](docs/screenshots/tab7_collision_risk.png) | ![Junction Reporting](docs/screenshots/tab8_junction_reporting.png) |

| 9. Field Validation & Evidence Matrix |
| :---: |
| ![Evidence Matrix](docs/screenshots/tab9_evidence_matrix.png) |

---

## Physical Device & External Integration Evidence

| Phone A — Samsung Galaxy M30s (Android 11) | Phone B — OnePlus Nord CE4 (Android 16) |
| :---: | :---: |
| ![Phone A Map](docs/screenshots/phoneA_samsung_map.png) | ![Phone B Map](docs/screenshots/phoneB_oneplus_map.png) |

| Phone A — CameraX + NanoDet Detection | Phone B — V2V Ahead Warning Banner | Viper Vision Junction Readback |
| :---: | :---: | :---: |
| ![Phone A Camera](docs/screenshots/phoneA_camera_ai.png) | ![Phone B Alert](docs/screenshots/phoneB_ahead_alert.png) | ![Viper Vision](docs/screenshots/viper_vision_streamlit.png) |

---

## Repository Structure

```text
road-intelligence/
├── android/                  # Kotlin + Jetpack Compose + MapLibre + CameraX + BLE GATT app
├── backend/                  # FastAPI + PostGIS + Redis Streams workers + pytest suite
├── frontend/                 # React + TypeScript + Vite + MapLibre Judge Operations Console
├── ml/                       # Road hazard dataset manifest, preparation & evaluation scripts
├── runs/                     # 10 standalone judge demonstration & validation Python scripts
├── scripts/                  # Device verification & staging helper scripts
├── tools/                    # Two-car simulation & TCP staging relay tools
├── docs/screenshots/         # Verified Judge Console, Android, and Viper Vision screenshots
├── docker-compose.yml        # Local full-stack Docker Compose definition
└── README.md                 # Project overview & quickstart
```

---

## Quickstart

### 1. Backend Stack (FastAPI + PostGIS + Redis)
```bash
cp .env.example .env
docker compose up -d
```

### 2. Frontend Judge Console
```bash
cd frontend
npm install
npm run dev       # Development server on http://localhost:5173
npm run build     # Production build -> frontend/dist/
```

### 3. Android Application
1. Open `android/` in Android Studio (or use the included Gradle wrapper).
2. *(Optional for live on-device CV inference)* Place `nanodet_plus_m320_road_hazards.onnx` and `hazard_labels.txt` in `android/app/src/main/assets/models/`.
3. Build the debug APK:
   ```powershell
   cd android
   .\gradlew.bat assembleDebug
   ```

### 4. Judge Demonstration Suite (`runs/`)
```powershell
cd runs
pip install -r requirements-run.txt
python 01_environment_preflight.py
python 10_full_judge_demonstration.py
```

---

## Verification Reports
- [Stage 1.10.4 Verification Report](BUILDX_STAGE_1_10_4_VERIFICATION_REPORT.md)
- [Stage 1.10.3.1 Verification Report](BUILDX_STAGE_1_10_3_1_VERIFICATION_REPORT.md)
- [Camera Model Accuracy Report](BUILDX_CAMERA_MODEL_ACCURACY_REPORT.md)
- [V2V Real-World Performance Report](BUILDX_V2V_REAL_WORLD_PERFORMANCE_REPORT.md)
- [Samsung Stability Report](BUILDX_SAMSUNG_STABILITY_REPORT.md)
- [Phone B Map Layout Fix Report](BUILDX_PHONE_B_MAP_LAYOUT_FIX_REPORT.md)
- [Controlled Field Test Protocol](BUILDX_CONTROLLED_FIELD_TEST_PROTOCOL.md)
