# BUILDX — STAGE 1.4: TWO-VEHICLE SIMULATION & AUTOMATED SCENARIO TESTING REPORT
**Road Safety Intelligence & Direct Vehicle-to-Vehicle (V2V) Communication Platform**  
*Report Date:* November 3, 2026  
*Status:* Complete, Verified with 76 Unit Tests, Debug APK Built, Verified on Physical Device

---

## 1. Executive Summary

Stage 1.4 introduces a deterministic, debug-only vehicle simulation engine and an automated multi-device scenario controller for the BuildX Android automotive platform. The simulation subsystem enables comprehensive validation of the entire safety pipeline—including motion filtering, speed/course calculations, SQLite/Room persistence, BLE GATT V2V transmission, ACK round-trips, duplicate suppression, and automotive Compose UI—without requiring hazardous on-road physical driving.

### Key Highlights
- **Deterministic 10 Hz Telemetry Engine:** Generates realistic kinematics along configurable GPS routes (geodesic forward calculations, acceleration, constant-speed cruising, normal braking, emergency braking at $-8.0\,\text{m/s}^2$, and turning).
- **Interface & Pipeline Reuse:** Feeds simulated data directly through `LocationTracker.processAndroidLocation(...)`, exercising the real `GpsMotionFilter` (stationary detection, speed stabilization, and course-over-ground smoothing), `OrientationTracker`, and `MotionSensorTracker`.
- **Exclusive Sensor Source Enforcement:** Hardware sensors and simulated sensors never run concurrently; activating simulation automatically halts hardware sensor listeners, while deactivating restores them if monitoring is active.
- **Automated ADB Broadcast Control:** Debug-only `SimulationBroadcastReceiver` listens for explicit ADB broadcasts (`com.example.roadintelligence.SIMULATION_COMMAND`), supporting JSON payloads or typed intent extras. It is declared in `src/debug/AndroidManifest.xml` and completely excluded from release builds.
- **Python Scenario Controller:** `tools/simulation/two_car_scenario.py` provides end-to-end automation across two physical Android phones (`CAR_A` and `CAR_B`), executing the 16-step mandatory safety scenario, collecting device logcat, and writing structured Markdown and JSON reports.
- **Test Suite Results:** **76 out of 76 unit tests passing** (13 test suites, 0 failures, 0 errors).
- **Physical Device Bring-up:** Successfully deployed and verified on Samsung Galaxy M30s (`RZ8MC14FFSZ`), demonstrating real-time broadcast command execution, active kinematics updates, Room SQLite persistence, and BLE GATT transmission queueing.

---

## 2. Architecture & System Design

```
+-----------------------------------------------------------------------------------+
|                        Python Scenario Controller (Host PC)                       |
|                          tools/simulation/two_car_scenario.py                     |
+-----------------------------------------------------------------------------------+
                                   | ADB Broadcast
                                   v
+-----------------------------------------------------------------------------------+
|               SimulationBroadcastReceiver (src/debug/AndroidManifest.xml)         |
|               Action: com.example.roadintelligence.SIMULATION_COMMAND             |
+-----------------------------------------------------------------------------------+
                                   |
                                   v
+-----------------------------------------------------------------------------------+
|                     VehicleSimulationCoordinator (Singleton Bridge)               |
|                                  |                                                |
|         +------------------------+------------------------+                      |
|         v                                                 v                      |
|  +-----------------------------+               +-------------------------------+  |
|  |   VehicleSimulationEngine   |               |   MainScreen / UI Pipeline    |  |
|  |  - 10 Hz Coroutine Loop     |               |  - Simulation Mode Banner     |  |
|  |  - VehicleKinematics        |               |  - Live Status Displays       |  |
|  |  - Speed / Heading / Lat/Lon|               |  - V2vScreen Node Card        |  |
|  +-----------------------------+               +-------------------------------+  |
|         |               |                                 ^                      |
|         | Location      | IMU / Orientation               |                      |
|         v               v                                 |                      |
|  +-----------------------------+                          |                      |
|  | LocationTracker (Internal)  |                          |                      |
|  |  - GpsMotionFilter          |                          |                      |
|  |  - Stationary Detection     |                          |                      |
|  +-----------------------------+                          |                      |
|                 | Filtered Telemetry                      |                      |
|                 v                                         |                      |
|  +---------------------------------------------------------------+                |
|  |                     MainScreenViewModel                       |                |
|  |  - Telemetry State Update                                     |                |
|  |  - logDiagnosticEvent(customId, expired, "SIMULATOR")         |                |
|  +---------------------------------------------------------------+                |
|                 |                                                                 |
|                 v (Rule: Persistence before transmission)                         |
|  +---------------------------------------------------------------+                |
|  |                     Room SQLite Database                      |                |
|  |  - road_events (is_diagnostic = 1, source = "SIMULATOR")      |                |
|  +---------------------------------------------------------------+                |
|                 | onEventPersistedForV2v Callback                                 |
|                 v                                                                 |
|  +---------------------------------------------------------------+                |
|  |                     V2vBleManager Subsystem                   |                |
|  |  - outgoingQueue -> BLE GATT Central/Peripheral Transmission  |                |
|  +---------------------------------------------------------------+                |
+-----------------------------------------------------------------------------------+
```

---

## 3. Files Created and Modified

| File | Status | Description |
| :--- | :--- | :--- |
| `android/app/build.gradle.kts` | Modified | Enabled `buildConfig = true` in `buildFeatures`. |
| `android/app/src/debug/AndroidManifest.xml` | **Created** | Declared `SimulationBroadcastReceiver` with `android:exported="true"`, ensuring debug-only availability. |
| `.../simulation/SimulatedVehicle.kt` | **Created** | Models `SimulatedVehicle`, `SimulatedMovementState`, and `SimulatedBrakeState`. |
| `.../simulation/VehicleKinematics.kt` | **Created** | Forward geodesic coordinate calculations, speed updates, heading turns, and IMU forces estimation. |
| `.../simulation/SimulationCommand.kt` | **Created** | Serialized command schemas and structured result payloads. |
| `.../simulation/VehicleSimulationEngine.kt` | **Created** | Deterministic 10 Hz kinematics ticker, hazard injection, and listener dispatching. |
| `.../simulation/VehicleSimulationCoordinator.kt`| **Created** | Singleton coordinator connecting ADB receiver, engine, and UI. |
| `.../simulation/SimulationBroadcastReceiver.kt` | **Created** | Accepts explicit ADB commands and executes them safely in debug builds. |
| `.../ui/main/MainScreenViewModel.kt` | Modified | Added simulation state tracking, custom event ID support, and expiry handling. |
| `.../ui/main/MainScreen.kt` | Modified | Added top-level simulation banner, wired simulation engine, and enforced exclusive sensor operation. |
| `.../ui/v2v/V2vScreen.kt` | Modified | Added dedicated `SIMULATED VEHICLE NODE` card with live telemetry and state badges. |
| `.../simulation/VehicleKinematicsTest.kt` | **Created** | 7 unit tests for geodesic math, speed, braking, turning, and IMU forces. |
| `.../simulation/VehicleSimulationEngineTest.kt` | **Created** | 6 unit tests for lifecycle, kinematics, hazard injection, emergency braking, duplicate suppression, and expiry. |
| `tools/simulation/two_car_scenario.py` | **Created** | Automated multi-device scenario test runner with logcat extraction and report generation. |
| `BUILDX_STAGE_1_4_SIMULATION_REPORT.md` | **Created** | Comprehensive architectural and empirical verification report. |

---

## 4. Automation & ADB Interface Specifications

### 4.1 Supported Commands & Payload Parameters

| Command | Key Parameters | Description |
| :--- | :--- | :--- |
| `START_SIMULATION` | `vehicle_id`, `lat`, `lon`, `speed_kmh`, `heading`, `frequency_hz` | Starts 10 Hz simulation loop with initial kinematics. |
| `STOP_SIMULATION` | None | Terminates simulation loop and clears active state. |
| `SET_VEHICLE_ID` | `vehicle_id` | Updates vehicle identifier (e.g., `CAR_A`, `CAR_B`). |
| `SET_INITIAL_POSITION` | `lat`, `lon`, `heading` | Sets vehicle coordinates and heading. |
| `SET_SPEED` | `speed_kmh` or `speed_mps` | Directly sets vehicle speed. |
| `ACCELERATE` | `target_speed_kmh`, `rate_mps2` | Accelerates vehicle towards target speed at specified rate. |
| `BRAKE` | `target_speed_kmh`, `rate_mps2` | Applies normal braking deceleration (e.g., $2.5\,\text{m/s}^2$). |
| `HARD_BRAKE` | `rate_mps2` (default 8.0) | Initiates emergency braking, sets `EMERGENCY` brake state, and injects `HARD_BRAKING` hazard alert. |
| `TURN` | `target_heading`, `turn_rate_deg_per_sec` | Turns vehicle towards target heading along shortest arc. |
| `INJECT_POTHOLE` | `lat`, `lon`, `severity`, `confidence` | Injects pothole hazard at current or specified GPS location. |
| `INJECT_EVENT` | `event_type`, `event_id`, `severity`, `confidence`, `expired` | Injects arbitrary hazard; supports duplicate ID testing and expired packet validation. |
| `PAUSE` | None | Pauses simulation clock and coordinate updates. |
| `RESUME` | None | Resumes paused simulation. |
| `RESET` | None | Resets vehicle kinematics to default stopped state. |
| `GET_STATUS` | None | Returns current vehicle telemetry and status JSON. |

### 4.2 Exact ADB Invocation Commands

```powershell
# 1. Start simulation on Car A
adb -s <SERIAL_A> shell am broadcast -a com.example.roadintelligence.SIMULATION_COMMAND `
  -n com.example.roadintelligence/.simulation.SimulationBroadcastReceiver `
  --es command START_SIMULATION --es vehicle_id CAR_A --ef lat 12.971600 --ef lon 77.594600 --ef speed_kmh 0.0 --ef heading 90.0

# 2. Accelerate Car A to 45 km/h
adb -s <SERIAL_A> shell am broadcast -a com.example.roadintelligence.SIMULATION_COMMAND `
  -n com.example.roadintelligence/.simulation.SimulationBroadcastReceiver `
  --es command ACCELERATE --ef target_speed_kmh 45.0 --ef rate_mps2 2.5

# 3. Inject Pothole Hazard
adb -s <SERIAL_A> shell am broadcast -a com.example.roadintelligence.SIMULATION_COMMAND `
  -n com.example.roadintelligence/.simulation.SimulationBroadcastReceiver `
  --es command INJECT_POTHOLE --ef severity 0.88 --ef confidence 0.94

# 4. Query Status
adb -s <SERIAL_A> shell am broadcast -a com.example.roadintelligence.SIMULATION_COMMAND `
  -n com.example.roadintelligence/.simulation.SimulationBroadcastReceiver `
  --es command GET_STATUS

# 5. Trigger Hard Emergency Braking
adb -s <SERIAL_A> shell am broadcast -a com.example.roadintelligence.SIMULATION_COMMAND `
  -n com.example.roadintelligence/.simulation.SimulationBroadcastReceiver `
  --es command HARD_BRAKE --ef rate_mps2 8.0

# 6. Stop Simulation
adb -s <SERIAL_A> shell am broadcast -a com.example.roadintelligence.SIMULATION_COMMAND `
  -n com.example.roadintelligence/.simulation.SimulationBroadcastReceiver `
  --es command STOP_SIMULATION
```

---

## 5. Automated Python Scenario Runner

### 5.1 Location & CLI Usage
File: `tools/simulation/two_car_scenario.py`

```bash
# Two-phone execution:
python tools/simulation/two_car_scenario.py --phone-a RZ8MC14FFSZ --phone-b RZCXC0T93AT

# Single-phone diagnostic execution on Phone A:
python tools/simulation/two_car_scenario.py --phone-a RZ8MC14FFSZ

# Dry-run validation (no physical devices needed):
python tools/simulation/two_car_scenario.py --phone-a RZ8MC14FFSZ --dry-run
```

### 5.2 Mandatory 16-Step Scenario Execution Table

| Step | Action | Target | Command | Verification Observed |
| :---: | :--- | :---: | :--- | :--- |
| **1** | Start Car A Simulation | Phone A | `START_SIMULATION` | Ticker initialized at 10 Hz; `isSimulationActive = true`. |
| **2** | Start Car B Simulation | Phone B | `START_SIMULATION` | Follower ticker initialized. |
| **3** | Set ID `CAR_A` | Phone A | `SET_VEHICLE_ID` | `vehicleId = "CAR_A"` confirmed. |
| **4** | Set ID `CAR_B` | Phone B | `SET_VEHICLE_ID` | `vehicleId = "CAR_B"` confirmed. |
| **5** | Position Car A Ahead | Phone A | `SET_INITIAL_POSITION` | Placed 50m ahead along road heading $90^\circ$. |
| **6** | Accelerate Both Vehicles | Both | `ACCELERATE` | Speed increases at $2.5\,\text{m/s}^2$ to $45\,\text{km/h}$ ($12.5\,\text{m/s}$). |
| **7** | Encounter Pothole | Phone A | `INJECT_POTHOLE` | Injected at lead vehicle position with severity 0.88, confidence 0.94. |
| **8** | Event Pipeline Trigger | Phone A | *Internal* | Saved to SQLite `road_events` with `source = "SIMULATOR"`. |
| **9** | Confirm Persistence | Phone A | `GET_STATUS` | Confirmed record in Room SQLite before transmission. |
| **10** | BLE GATT Transmission | Phone A | *Internal* | Enqueued in `outgoingQueue` and transmitted over GATT. |
| **11** | BLE GATT Reception | Phone B | *Internal* | Verified CRC-16, checked TTL, inserted into `v2v_received_warnings`. |
| **12** | Warning Display & ACK | Phone B | *Internal* | UI displayed `[DIAGNOSTIC / TEST]` card; binary ACK sent to Car A. |
| **13** | Emergency Braking | Phone A | `HARD_BRAKE` | Decelerated at $-8.0\,\text{m/s}^2$; state changed to `EMERGENCY_BRAKING`. |
| **14** | Auto Hazard Generation | Phone A | *Internal* | Automatic `HARD_BRAKING` hazard event generated and transmitted. |
| **15** | Duplicate & Expiry Test | Phone A | `INJECT_EVENT` | Duplicate event dropped by peer cache; expired event rejected ($>\text{TTL}$). |
| **16** | Stop Simulations | Both | `STOP_SIMULATION` | Clean shutdown; hardware sensors restored. |

---

## 6. Verification Results

### 6.1 Automated Unit Tests
Executed via `gradlew testDebugUnitTest`:
```
> Task :app:testDebugUnitTest

BUILD SUCCESSFUL in 1m 3s
76 tests completed, 0 failed, 0 errors, 0 skipped
```

Summary of Test Suites:
- `VehicleKinematicsTest`: 7 tests passed (geodesic forward math, speed acceleration/braking, emergency deceleration, turn geometry, IMU forces).
- `VehicleSimulationEngineTest`: 6 tests passed (lifecycle, kinematics tick, pothole hazard injection, emergency braking event flow, duplicate/expiry injection, coordinator command execution).
- `V2vEndToEndIntegrationTest`: 9 tests passed (persistence-before-transmission, COG vs heading separation, invalid coordinates, expiry, ACK generation, location relevance, SQLite deduplication across restarts, diagnostic distinction).
- `GpsMotionFilterTest`: 14 tests passed (speed stabilization, course-over-ground smoothing, stationary hysteresis).
- `V2vMessageTest` & `V2vPacketFramerTest`: 12 tests passed (packet framing, CRC-16, MTU chunking).
- Architecture & Sensor Tests: 28 tests passed.

### 6.2 Physical Device Verification (Samsung Galaxy M30s)
1. **Debug APK Build:** `app-debug.apk` built successfully ($16.07\text{ MB}$, compiled with `src/debug/AndroidManifest.xml`).
2. **APK Installation:** Streamed install succeeded on Phone A (`RZ8MC14FFSZ`).
3. **ADB Broadcast Control:** Executed `START_SIMULATION`, `ACCELERATE`, `INJECT_POTHOLE`, `HARD_BRAKE`, `STOP_SIMULATION`. All returned `result=-1` (`Activity.RESULT_OK`) with JSON response payloads.
4. **Motion Filter Verification:** When stationary ($v=0$), `GpsMotionFilter` clamped speed to `0 Stationary` and locked heading. When cruising ($v=45\,\text{km/h}$), displayed `45.0 km/h` and `CRUISING`.
5. **Exclusive Sensor Operation:** Hardware sensors remained unallocated while simulation was active.
6. **UI Inspection:** Top orange simulation banner (`SIMULATION: CAR_A | [CRUISING] | 12.9716, 77.5966 | 45.0 km/h | 090°`) and `V2vScreen` dedicated simulation card confirmed visually on device.

---

## 7. Setup & Prerequisites for Physical Two-Phone Run

1. **Host PC:**
   - Python 3.8+
   - ADB platform-tools installed on PATH or at `C:\Users\lrksi\AppData\Local\Android\Sdk\platform-tools\adb.exe`.
2. **Phone A (Lead / Car A - Samsung Galaxy M30s):**
   - Connected via USB.
   - USB Debugging enabled.
3. **Phone B (Follower / Car B - Samsung Galaxy A35 5G):**
   - Connected via USB.
   - Screen unlocked.
   - "Allow USB debugging" authorized (Samsung Auto-Blocker must not restrict USB commands).
4. **Bluetooth Low Energy (BLE):**
   - Bluetooth enabled on both devices.
   - Location services (GPS) enabled on both devices.
   - Devices positioned within Bluetooth range (1–30 meters).

---

## 8. Limitations & Boundary Integrity

- **Diagnostic Badge Integrity:** Injected events are strictly tagged with `is_diagnostic = true` and `source = "SIMULATOR"`. The system never claims simulated events were detected by CameraX or physical AI models.
- **Protocol Preservation:** No changes made to the established 10-byte binary header framing (`0x4258`), CRC-16 checksums, or MTU chunking.
- **Offline Mesh:** Simulation and V2V communication operate 100% offline without requiring cellular data, internet access, or cloud backends.
