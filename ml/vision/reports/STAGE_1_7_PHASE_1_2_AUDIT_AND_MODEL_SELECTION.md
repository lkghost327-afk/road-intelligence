# BuildX Stage 1.7 — Phase 1 & Phase 2: Perception Pipeline Audit & Model Selection

**Document:** STAGE_1_7_PHASE_1_2_AUDIT_AND_MODEL_SELECTION.md  
**Date:** November 3, 2026  
**System:** BuildX Automotive Road Safety Perception Pipeline  
**Target Hardware:** Samsung Galaxy M30s (Android 11 / API 30), Samsung Galaxy A35 5G (Android 16 / API 36)  
**Perception Architecture:** On-Device Real-Time Edge Vision with Temporal Confirmation & Sensor Fusion  

---

## 1. Perception Pipeline Audit

### 1.1 Existing HazardInferenceEngine
The current baseline engine is defined in `com.example.roadintelligence.camera.HazardInferenceEngine`:
```kotlin
interface HazardInferenceEngine {
    val modelName: String
    val isModelLoaded: Boolean
    suspend fun analyzeFrame(imageProxy: ImageProxy, metadata: FrameMetadata): InferenceResult
    fun close()
}
```
In Stage 0 through Stage 1.6, `PlaceholderHazardInferenceEngine` verified frame dimensions and latency but deliberately emitted zero detections (`detections = emptyList()`) to adhere to the core rule: **no fake or synthetic detections in production code**.

### 1.2 CameraX ImageAnalysis Configuration
Configured in `com.example.roadintelligence.camera.CameraManager`:
- **Lens Facing:** `CameraSelector.DEFAULT_BACK_CAMERA` (rear-facing windshield view).
- **Target Resolution:** `ResolutionStrategy(Size(1280, 720), FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)`.
- **Image Format:** `ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888`.
- **Backpressure Strategy:** `ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST` (ensures fresh frames, drops backlogged frames immediately).
- **Thread Model:** Analyzed on a single-thread `analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()`, with asynchronous model invocation delegated to `cameraScope.launch(Dispatchers.Default)` to guarantee that the UI and viewfinder preview are never blocked.
- **Resource Management:** `imageProxy.close()` is enforced inside the `finally` block of every frame processing path.

### 1.3 Frame Sampling Cadence
The `FrameSampler` rate-limiter reduces high-frequency raw camera frames (typically 30 FPS) down to a configurable cadence:
- **Default Baseline:** 2 FPS (500 ms sampling interval) to preserve battery and prevent thermal throttling on mid-range phones.
- **Range:** Dynamically configurable from 1 FPS to 15 FPS via `AppSettings.samplingFps`.
- **Thread Safety:** Atomic monotonic timestamp comparisons (`AtomicLong.compareAndSet`) prevent frame races.

### 1.4 Camera Frame Rotation and Orientation
Camera sensors in Android are mounted at a native 90° or 270° hardware rotation relative to standard portrait orientation.
- CameraX provides `imageProxy.imageInfo.rotationDegrees` (0°, 90°, 180°, or 270°).
- The perception pipeline captures `FrameMetadata.rotationDegrees`.
- Real inference must rotate and letterbox the incoming YUV/RGB bitmap by `rotationDegrees` into the model's coordinate frame ($320 \times 320$) before inference, and then invert the bounding boxes back to the original image coordinates.

### 1.5 Detection Result Structures
Defined in `com.example.roadintelligence.camera.FrameMetadata.kt`:
```kotlin
data class DetectionBoundingBox(
    val xMin: Float, // Normalized [0.0, 1.0]
    val yMin: Float,
    val xMax: Float,
    val yMax: Float
)

data class HazardDetection(
    val hazardType: String,
    val confidence: Double,
    val estimatedSeverity: Double,
    val boundingBox: DetectionBoundingBox? = null,
    val frameMetadata: FrameMetadata
)
```

### 1.6 RoadEvent Creation, GPS & Motion Fusion, and Persistence
When a vision hazard is detected and confirmed:
1. **Associated Telemetry:** Current GPS latitude, longitude, horizontal accuracy (`gpsAccuracyM`), course-over-ground (`bearing`), vehicle speed, and device orientation angles (`deviceHeadingDegrees`, `pitch`, `roll`) are sampled from `TelemetrySnapshot`.
2. **Room Entity:** Instantiated as `RoadEventEntity` with `uploadStatus = UploadStatus.PENDING`, `source = "mobile"` (or `"camera_ai"`), and saved to local SQLite database `road_events`.
3. **Zero-Cloud V2V Broadcast:** Upon SQLite persistence confirmation, `MainScreenViewModel.onEventPersistedForV2v` triggers `V2vBleManager.broadcastHazardWarning(...)`, advertising and transmitting the hazard over physical BLE GATT channels.
4. **Cloud Synchronization:** `RoadEventSyncManager` uploads pending events via HTTP POST `/api/v1/events` to the Debian staging backend, where PostGIS indexes them and Celery/Redis stream workers execute spatial clustering and risk scoring.

---

## 2. Complete Project Hazard Taxonomy & Class Mapping Table

Every hazard class specified across previous architecture deliverables (Deliverable 4 §7, Deliverable 6 §2, Deliverable 8 §2, and backend schema `EventType`) is accounted for in the table below:

| Project Hazard Class | Backend Schema Key | Vision Detectable or Sensor Derived | Target Training Dataset | Annotation Type | Implementation Priority |
| :--- | :--- | :--- | :--- | :--- | :---: |
| **Pothole** | `pothole` | **Vision Detectable** (CameraX) + Independent IMU validation | RDD2022 (D40 India subset) | 2D Bounding Box | **P0 (Immediate Core MVP)** |
| **Speed Breaker / Hump**| `speed_hump` | **Vision Detectable** (CameraX) + IMU suspension pitch/bounce | Mendeley Speed Breaker Dataset (`bvpt9xdjz8` & `xt5bjdhy5g`) | 2D Bounding Box | **P0 (Immediate Core MVP)** |
| **Longitudinal Crack** | `crack` (sub-type D00) | **Vision Detectable** (CameraX) | RDD2022 (D00 India subset) | 2D Bounding Box | **P1 (High)** |
| **Transverse Crack** | `crack` (sub-type D10) | **Vision Detectable** (CameraX) | RDD2022 (D10 India subset) | 2D Bounding Box | **P1 (High)** |
| **Alligator Crack** | `crack` (sub-type D20) | **Vision Detectable** (CameraX) | RDD2022 (D20 India subset) | 2D Bounding Box | **P1 (High)** |
| **Road Debris / Obstruction** | `debris` / `obstruction` | **Vision Detectable** (CameraX) | COCO Road Debris / Negative background set | 2D Bounding Box | **P2 (Secondary)** |
| **Water / Surface Flooding** | `water` | **Vision Detectable** (Specular reflection) | RDD2022 / BDD100K Weather | 2D Bounding Box / Mask | **P3 (Deferred - Needs segmentation)** |
| **Near-Miss Vehicle** | `near_miss_vehicle` | **Sensor-Derived** (IMU rapid deceleration $a_x < -3.5\text{ m/s}^2$ + GPS) OR **Backend Video** (ByteTrack + TTC $< 2.0\text{s}$) | Driving dynamics telemetry & backend video tracking (BDD100K MOT) | Time-series telemetry / Trajectory vectors | **P1 (Sensor-derived mobile, backend CV)** |
| **Near-Miss Pedestrian** | `near_miss_pedestrian`| **Backend Video Only** (ByteTrack + PET $< 2.0\text{s}$) | BDD100K Pedestrian Tracking | Conflict zone polygon & trajectory timestamps | **P2 (Backend only)** |

> [!IMPORTANT]
> **Strict Separation Rule:**
> Dynamic hazards (`near_miss_vehicle`, `near_miss_pedestrian`) and IMU-derived physical impact events are never classified by the static road-surface vision detector. The on-device vision detector focuses exclusively on static roadway anomalies: **Potholes, Speed Breakers, and Structural Cracks**, combined with negative background suppression.

---

## 3. Model Architecture Selection & Trade-Off Analysis

We evaluated the primary candidates for on-device mobile detection:

### 3.1 Architecture Comparison Matrix

| Evaluation Dimension | NanoDet-Plus (Selected) | YOLO26 / YOLOv8 Nano | MobileNetV3-SSD |
| :--- | :--- | :--- | :--- |
| **Model Size (FP32 / INT8)** | **~1.17M params (4.6 MB / 1.8 MB)** | ~3.2M params (6.5 MB / 3.0 MB) | ~4.5M params (18 MB / 4.8 MB) |
| **GFLOPs (320x320)** | **~0.9 GFLOPs** | ~4.5 GFLOPs | ~1.5 GFLOPs |
| **Backbone & Neck** | ShuffleNetV2 1.0x + GhostPAN | CSPDarknet + C2f/C3 | MobileNetV3-Large + SSDLite |
| **Head Architecture** | Anchor-free with GFL & Assign Guidance | Anchor-free decoupled head | Pre-defined anchor priors |
| **Exynos 9611 (M30s) CPU**| **16 – 24 ms** | 45 – 65 ms | 28 – 38 ms |
| **Exynos 1380 (A35) CPU**| **8 – 14 ms** | 22 – 32 ms | 14 – 20 ms |
| **Supported Runtimes** | ONNX Runtime Mobile, NCNN, TFLite | ONNX, TFLite, CoreML | TFLite |
| **NDK / C++ Dependency** | **None** (via ONNX Runtime Mobile AAR) | High | Minimal |
| **License** | **Apache-2.0** (Permissive) | **AGPL-3.0** (Strict copyleft) | Apache-2.0 |
| **Commercial Redistribution** | Free, unrestricted commercial use | Requires commercial fee or source distribution | Free, unrestricted |

### 3.2 Decision Rationales
1. **Permissive Apache-2.0 Licensing:**
   NanoDet-Plus is released under Apache-2.0. Ultralytics YOLO models (YOLOv8, YOLO26) enforce AGPL-3.0, which imposes strict open-source redistribution requirements on the entire client application and proprietary server algorithms unless an enterprise commercial license is purchased.
2. **Ultra-Low Compute Footprint on Samsung Galaxy M30s:**
   The Galaxy M30s features four ARM Cortex-A73 cores @ 2.3 GHz. A 0.9 GFLOPs NanoDet-Plus-m model runs comfortably in ~20 ms on CPU without triggering thermal throttling during sustained driving trips.
3. **Standard Operator Set:**
   NanoDet-Plus uses standard Conv2d, DepthwiseConv2d, LeakyReLU, Add, Concat, and ChannelShuffle. All operators are natively supported in ONNX Runtime Mobile without custom plugin builds or experimental delegates.
4. **Decoupled Architecture Contract:**
   The `HazardInferenceEngine` interface accepts CameraX `ImageProxy` and outputs domain `HazardDetection` objects. If future hardware accelerators (e.g. Hexagon DSP, Mali GPU) warrant substituting another architecture, the rest of BuildX requires zero refactoring.
