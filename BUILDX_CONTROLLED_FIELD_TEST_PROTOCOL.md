# BuildX Controlled Real-World Field Validation Protocol

**Milestone:** BuildX Stage 1.10.4  
**Document Code:** PROTOCOL-FIELD-VAL-1.10.4  
**Date:** 05 November 2026  
**Safety Classification:** Automotive Safety Engineering Standard

---

## 1. Safety Mandates & Operational Rules

> [!IMPORTANT]
> **Zero In-Motion Phone Handling by Driver:** The vehicle operator must focus solely on vehicular control and road conditions at all times. All telemetry observation, ADB logging, and screen interaction must be conducted by the secondary test engineer seated in the front passenger seat.

1. **Speed Limitations:** All controlled passes must be performed within bounded speed thresholds:
   - Pothole passes: 15–25 km/h
   - Speed breaker passes: 20–30 km/h
   - Normal background driving: 30–45 km/h
2. **Mounting Requirements:**
   - Both phones must be securely affixed to rigid windshield suction mounts or dashboard vibration-damped cradles.
   - Phone A (Samsung Galaxy M30s) oriented in portrait or landscape with unobstructed front road camera view.
   - Phone B (OnePlus Nord CE4) mounted adjacent (inter-device distance: 0.3m to 0.8m inside vehicle cabin).
3. **Emergency Abort Criteria:** Any unexpected vehicle traffic, pedestrian crossing, or hardware overheating immediately suspends the test pass.

---

## 2. Standardized Field Test Procedures

### Test A — Single Known Pothole Pass (15–25 km/h)
- **Objective:** Measure genuine single-point road obstacle detection, bounding box spatial accuracy, and V2V warning latency.
- **Location:** Known physical asphalt defect at `12.875612°N, 80.085875°E`.
- **Procedure:** Approach at constant 20 km/h. CameraX perception analyzes oncoming road surface.
- **Pass Criteria:**
  - Hazard detected at $\ge 15\text{ m}$ distance.
  - V2V alert broadcast over BLE.
  - Receiver phone displays warning before physical vehicle wheel impact.

### Test B — Repeated Speed Breaker Crossings (20–30 km/h)
- **Objective:** Verify detection of transverse road structures and confirm spatial duplicate cooldown.
- **Location:** Standard municipal speed breaker at `12.874980°N, 80.085320°E`.
- **Procedure:** Make 3 consecutive passes (forward, reverse loop, forward) over the same obstacle.
- **Pass Criteria:**
  - Obstacle detected on approach.
  - Cooldown engine suppresses duplicate warning spam within the 5.0s window.
  - Single consolidated hazard record maintained.

### Test C — Normal Driving with V2V Broadcast (Clean Asphalt)
- **Objective:** Quantify background noise suppression and false positive rate per kilometer.
- **Location:** 2.0 km smooth arterial road segment free of structural hazards.
- **Procedure:** Drive at normal arterial traffic speed (35–45 km/h) for 5 minutes.
- **Pass Criteria:**
  - False warning rate $< 0.5$ alerts per kilometer.
  - No spurious collision alerts emitted.

### Test D — Ahead Corridor Spatial Discrimination
- **Objective:** Verify forward heading cone filtering (150m–200m ahead, bearing $\pm 30^\circ$) vs off-path lateral obstacles.
- **Procedure:**
  - Pass 1: Obstacle directly in vehicle travel lane.
  - Pass 2: Obstacle located 12m laterally on parallel service road / parking apron.
- **Pass Criteria:**
  - Forward lane obstacle triggers `AheadWarningBanner` and NIRA Corridor HUD.
  - Lateral obstacle outside the $\pm 30^\circ$ cone is rejected by `AheadHazardEngine.kt`.

### Test E — Continuous Map & GPS Navigation Stability (20+ Minutes)
- **Objective:** Stress-test long-duration MapLibre vector rendering, memory allocation, and thermal stability.
- **Procedure:** Continuous navigation tracking for 20 minutes across urban route.
- **Pass Criteria:**
  - Zero application ANRs (Application Not Responding) or crashes.
  - Samsung Galaxy M30s battery temperature remains $< 38.0^\circ\text{C}$.
  - Device uptime remains uninterrupted (zero watchdog reboots).

### Test F — Offline BLE Operation & Cloud Recovery
- **Objective:** Prove 100% safety functionality without cellular signal, followed by durable backend re-synchronization.
- **Procedure:**
  1. Toggle airplane mode (disable Wi-Fi and mobile data) on both devices.
  2. Generate hazard on Phone A; verify direct BLE delivery and Room SQLite persistence on Phone B.
  3. Re-enable data connectivity; verify automatic sync queue flush to backend PostgreSQL.
- **Pass Criteria:**
  - 100% of offline alerts delivered via BLE.
  - Zero message loss; all pending records synchronized to backend upon link recovery.
