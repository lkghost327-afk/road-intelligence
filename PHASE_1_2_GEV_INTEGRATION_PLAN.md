# PHASE 1.2 — GOD'S EYE VIEW INTEGRATION PLANNING & COMPATIBILITY AUDIT
**Document Identifier:** `BUILDX-ARCH-P1.2-GEV-2026-11-REV2`  
**Revision:** 2.0 (Post-Technical Review & Architectural Correction Pass)  
**Status:** PROPOSED / PLANNING ONLY (NO CODE MODIFICATIONS PERMITTED)  
**Authors:** Principal Software Architect, Senior React/TypeScript Engineer, CesiumJS Engineer, Automotive Geospatial Systems Architect  
**Target Repository:** `C:\BuildX` (Mirrored at `E:\BuildX` and `D:\BuildX`)  
**Audited Reference:** `https://github.com/bilawalsidhu/gods-eye-view` (`v0.1.0-alpha`, commit `54668ba`)

---

## 1. Executive Summary

This audit evaluates the architectural, technical, operational, and licensing viability of selectively integrating capabilities from Bilawal Sidhu's **God's Eye View (GEV)** into the **BuildX Road Safety Intelligence and V2V Platform**.

BuildX is an AI-powered road-safety platform designed to ingest physical road hazard telemetry (potholes, road damage, debris), execute spatial DBSCAN clustering, calculate segment and hazard risk scores via PostGIS, and orchestrate real-time advisory warnings. In contrast, GEV is a browser-based Open-Source Intelligence (OSINT) 3D globe visualization tool designed for observational tracking of global entities (aircraft, marine vessels, satellites, military vehicles, CCTV feeds) against 3D photorealistic tiles and terrain.

### Strategic Findings & Corrected Architectural Position
1. **Core Domain Boundary:** GEV contains **zero computer vision models**, **zero road hazard detection algorithms**, **zero inertial sensor fusion logic**, **zero V2V direct networking protocols (DSRC/C-V2X)**, and **zero road-segment aggregation scoring mechanisms**. It is purely an observational presentation layer for 3D geospatial entities.
2. **Framework & Language Boundary:** GEV is engineered in **Vue 3 (Composition API / Pinia / Vite)** with vanilla JavaScript (`.js`), whereas BuildX's frontend is strictly **React 19 (resolved: `19.3.1`), TypeScript (`7.0.2`), and Vite (`8.3.5`)**. No Vue component, template, or Pinia store can be dropped directly into BuildX.
3. **Dual-Map Architectural Paradigm:** Under no circumstances should MapLibre GL JS be replaced. MapLibre GL JS is an open-source (BSD 3-Clause) 2D/2.5D vector/raster mapping library. It maintains a low baseline memory profile and minimal rendering overhead, making it ideal for the permanent operational dashboard. However, client-side rendering performance is not universally guaranteed across all low-end devices and depends on viewport dimensions, screen DPI, and tile provider latency. CesiumJS (`cesium`) should be evaluated strictly as an **optional, lazy-loaded (`React.lazy`) 3D Forensic Investigation / Digital Twin Mode** for micro-level spatial analysis, incident replay, and line-of-sight frustum visualization.
4. **Rendering Optimization vs. Core Engine:** The Render Governor pattern found in GEV is an **optional rendering optimization**, not a mandatory architectural core. It manages Cesium's `requestRenderMode` to avoid unnecessary continuous rendering on static scenes. Performance claims such as a guaranteed 60% GPU reduction are unsubstantiated without empirical benchmarking; actual GPU/CPU load depends on scene complexity, polyline geometry, and hardware capabilities.
5. **Phase Gate:** This document constitutes a formal planning blueprint. Implementation must proceed through an ultra-minimal, single-purpose Proof of Concept (PoC) gate before any secondary capabilities (terrain, 3D tiles, trajectories, frustums) are introduced.

---

## 2. Current BuildX Architecture Discovered From Actual Files

An inspection of `C:\BuildX` confirms the following real components, contracts, and exact dependency versions:

### 2.1 Workspace Structure
```
C:\BuildX\
├── backend/
│   ├── app/
│   │   ├── api/v1/         # FastAPI REST routes (events, hazards, segments, health)
│   │   ├── core/           # Config, database engine, Redis client, MinIO client
│   │   ├── models/         # SQLAlchemy ORM models (Hazard, Event, Segment, User)
│   │   ├── schemas/        # Pydantic v2 schemas (RoadEventCreate, HazardResponse, etc.)
│   │   ├── services/       # Clustering, risk scoring, notification logic
│   │   └── workers/        # Celery/Redis stream processors (clustering, risk, dispatch)
│   ├── migrations/         # Alembic migration scripts
│   ├── tests/              # Pytest test suite (45 reported unit/integration tests)
│   └── requirements.txt    # Python 3.11 target dependencies
├── frontend/
│   ├── public/             # Static web assets
│   ├── src/
│   │   ├── api/client.ts   # Axios client for REST backend endpoints
│   │   ├── components/     # React UI widgets (HazardMap, EventFeed, HazardFilters, etc.)
│   │   ├── types/index.ts  # TypeScript contracts (Hazard, RoadSegment, FilterState, etc.)
│   │   ├── App.tsx         # Dashboard layout, state orchestration, WebSocket listener
│   │   └── main.tsx        # React 19 root bootstrap
│   ├── package.json        # Declared npm dependencies
│   ├── package-lock.json   # Exact resolved dependencies
│   └── vite.config.ts      # Vite configuration with @vitejs/plugin-react
└── android/                # Mobile application module (Native Kotlin, CameraX, Room)
```

### 2.2 Reconciled Technology Stack & Exact Resolved Versions
Inspection of `C:\BuildX\frontend\package-lock.json` reveals the exact resolved dependencies in use:
* **Runtime Core:**
  - `react`: `19.3.1` *(Note: Any legacy documentation referencing React 18 is superseded; the project runs React 19).*
  - `react-dom`: `19.3.1`
* **Build Tooling & Languages:**
  - `vite`: `8.3.5`
  - `typescript`: `7.0.2`
  - `@vitejs/plugin-react`: `6.2.1`
  - `tailwindcss`: `3.4.19`
  - `postcss`: `8.5.32`
  - `autoprefixer`: `10.6.2`
  - `oxlint`: `1.90.0`
* **Operational Mapping & UI:**
  - `maplibre-gl`: `6.16.0`
  - `axios`: `1.21.0`
  - `lucide-react`: `1.67.0`
  - `recharts`: `3.10.1`

### 2.3 Operational Verification Status
* **Docker Infrastructure:** Docker containers have **not** been launched on this machine because BIOS-level hardware virtualization (VT-x/AMD-V) is disabled.
* **Test & Build Verification:** Phase 1 verification reported 45 passing unit tests and a successful production build of `frontend/dist`. These remain recorded baseline validations until local virtualization or CI pipeline execution is restored.
* **Data Flow Architecture:**
  $$\text{Android Camera/Sensors} \xrightarrow{\text{REST JSON}} \text{FastAPI Ingest} \xrightarrow{\text{Redis Stream}} \text{DBSCAN Worker} \xrightarrow{\text{PostgreSQL/PostGIS}} \text{WebSocket/REST} \xrightarrow{} \text{MapLibre Frontend}$$

---

## 3. Existing MapLibre Implementation

### 3.1 Component Inspection: `frontend/src/components/HazardMap.tsx`
* **Library:** `maplibre-gl` version `6.16.0` (BSD 3-Clause open-source license).
* **Tile Provider & Imagery Architecture:**
  - MapLibre GL JS is the rendering engine; it does **not** provide tile imagery or hosting services.
  - The current implementation requests raster tiles from CartoDB Dark Matter (`https://basemaps.cartocdn.com/rastertiles/dark_all/{z}/{x}/{y}@2x.png`) with an OpenStreetMap raster fallback.
  - **Tile Provider Terms & Bandwidth Obligations:**
    - CartoDB raster basemaps are subject to CARTO's Terms of Service and require visible attribution ("© CARTO, © OpenStreetMap contributors"). High-volume or commercial production usage requires a paid CARTO or commercial basemap subscription.
    - OpenStreetMap direct tile servers (`tile.openstreetmap.org`) are governed by the strict OSM Tile Usage Policy, which prohibits heavy commercial, bulk, or un-cached use. Commercial deployments must use self-hosted vector tiles (e.g., PMTiles, Martin, OpenMapTiles) or a licensed vendor (MapTiler, Stadia Maps, Protomaps).
* **Marker Rendering:**
  - Custom SVG DOM pins color-coded by the agreed 4-tier physical-hazard risk classification:
    - **Critical:** Score $\ge 85$ (`#EF4444` / Crimson red) with pulsing radial halo.
    - **High:** Score $70 \le S < 85$ (`#F97316` / Safety orange).
    - **Moderate:** Score $50 \le S < 70$ (`#F59E0B` / Amber yellow).
    - **Low:** Score $< 50$ (`#10B981` / Emerald green).
* **Interactivity & State:**
  - Clickable pins populating `HazardDetailPanel`, verified badge rings (`#3B82F6` blue border for verified hazards), and automatic bounding-box fitting via `map.fitBounds()`.
* **Hardware & Performance Profile:**
  - MapLibre GL JS operates with lower memory requirements than a 3D globe because it does not manage 3D mesh geometry, terrain pyramids, or solar ephemeris calculations.
  - However, claims that MapLibre "runs flawlessly on all low-end devices" are technically invalid. Low-end client devices (e.g., integrated graphics with shared system RAM, low-end mobile chipsets) can still suffer from WebGL context exhaustion, fill-rate bottlenecking on high-DPI displays, and stuttering if large numbers of unclustered DOM markers are rendered simultaneously.
  - Concrete benchmark procedures are defined in Section 19 to measure actual client memory and frame latencies.

---

## 4. GEV Repository Components Inspected

Source files in `scratch/gods-eye-view` were analyzed:
1. `package.json`: Cesium `^1.125.0`, Vue `^3.5.13`, Pinia `^3.0.1`, Vite `^6.1.0`, Tailwind `^4.0.0`.
2. `src/app/viewer.js`: Cesium viewer instantiation, base widget stripping, Apple Metal WebGL workaround, render loop defaults.
3. `src/maps/google3d.js` & `src/maps/terrain.js`: Google Photorealistic 3D Tiles loader, token vs. direct authentication, Re:Earth quantized-mesh terrain fallback.
4. `src/renderGovernor.js`: Global animation hold manager throttling `requestRenderMode`.
5. `src/data/trailRenderer.js`: Geodesic polyline trail generation with `PolylineGlowMaterialProperty` and depth-fail occlusion handling.
6. `src/layers/cctv/geometry.js`: Camera field-of-view 3D frustum math.
7. `src/layers/traffic/source.js` & `flowDecode.js`: TomTom Traffic Vector Flow protobuf parser.
8. `src/layers/streetLevel/`: Metadata loaders for Mapillary, KartaView, and Google Street View.
9. `server/providers/live.js`: Node.js SSE / WebSocket broadcast engine for OSINT tracks.

---

## 5. Component-by-Component Reuse Assessment

Each module is classified according to the agreed lifecycle taxonomy:

| Component | GEV File Source | BuildX Action | Technical Justification | Dependencies | Risk | Required Validation | MVP Status |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Basic 3D Viewer Container** | `src/app/viewer.js` | **ADAPT** | Strips default Cesium UI widgets (Timeline, Animation, BaseLayerPicker) and encapsulates canvas in React. | `Cesium.Viewer` | Low | Verify clean container disposal and context release on unmount. | **PoC Minimal Scope** |
| **Render Governor** | `src/renderGovernor.js` | **ADAPT (Post-PoC)** | Optional optimization to throttle Cesium's render loop via `requestRenderMode = true`. Must NOT use `postRender` as an animation clock. | `Cesium.Scene` | Medium | Benchmark idle vs. active frame times; verify explicit start/stop holds. | **Post-PoC Optimization** |
| **Curvature Trail Renderer** | `src/data/trailRenderer.js` | **ADAPT (Post-PoC)** | Breadcrumb trajectory visualization using `PolylineGlowMaterialProperty` and `depthFailMaterial` to handle building occlusion. | `Cesium.PolylineGraphics` | Low | Verify depth-fail behavior against terrain/buildings without z-fighting. | **Post-PoC (Pending vehicle data)** |
| **Camera Frustum Math** | `src/layers/cctv/geometry.js` | **ADAPT (Post-PoC)** | Computes 3D pyramidal frustums from optical intrinsics and mounting extrinsics. | `Cesium.Cartesian3`, `Matrix4` | Medium | Coordinate frame alignment against vehicle body and ground plane. | **Post-PoC (Pending camera calibration)** |
| **Re:Earth Terrain & Imagery** | `src/maps/terrain.js` | **DEFER** | Keyless terrain service. Requires upstream attribution and SLA verification before adoption. | Re:Earth endpoint | Medium | Verify tile availability, network latency, and terms of service. | **Deferred** |
| **Google 3D Tiles** | `src/maps/google3d.js` | **DEFER** | High visual fidelity, but incurs per-request billing and strict Google Maps Platform ToS. | Google API Key & Billing | High | Billing quota alerts, commercial clearance, and usage terms review. | **Deferred** |
| **TomTom Traffic Flow** | `src/layers/traffic/` | **REJECT** | Requires paid API subscriptions. BuildX calculates road segment risk internally. | TomTom API Key | High | None. | **Rejected** |
| **OSINT Live Provider** | `server/providers/live.js` | **REJECT** | Tailored to ADS-B aircraft and AIS maritime vessels. Irrelevant to automotive road safety. | Node.js SSE | N/A | None. | **Rejected** |
| **Vue UI & Pinia Stores** | `src/components/*.vue`, `stores/` | **REJECT** | Incompatible with React 19 + TypeScript architecture. | Vue 3, Pinia | High | None. | **Rejected** |

---

## 6. Licensing and API Cost Findings

| Asset / Service | License / Terms | Commercial Usage | Cost Implications | Attribution & Hosting Obligations | BuildX Strategy |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **God's Eye View Code** | MIT License | Permitted | Free | Retain original copyright notice in adapted TS files. | Reusable under standard MIT notice. |
| **CesiumJS Engine** | Apache 2.0 | Permitted | Free (Core engine) | Include Cesium notice in bundled build. | Self-host engine assets via Vite; zero license cost. |
| **MapLibre GL JS** | BSD 3-Clause | Permitted | Free (Core library) | Retain BSD copyright notice. | Free library; separate from tile provider costs. |
| **CartoDB Basemaps** | CARTO Terms of Service | Restricted by volume | Free tier has rate limits; paid commercial tiers apply. | Mandatory "© CARTO, © OpenStreetMap contributors". | Acceptable for development; review bandwidth before general release. |
| **OpenStreetMap Raster** | ODbL / OSM Tile Policy | Heavy commercial use prohibited | Free fair-use only | Mandatory "© OpenStreetMap contributors". No bulk scraping. | Backup development raster only; self-host or license for production. |
| **Re:Earth Terrain Endpoint** | Upstream terms vary (CC BY 4.0 / Open Data) | Subject to upstream terms | Currently free community endpoint (No SLA) | Must attribute upstream: Project PLATEAU (MLIT Japan), GSI, AW3D30. | **No API key does NOT mean unlimited commercial usage**. Evaluate SLA. |
| **Google Photorealistic 3D Tiles** | Google Maps Platform ToS | Permitted with active billing | $\$0$ tier up to limit; $\$7.00$ per 1,000 root requests thereafter. | Strict mandatory Google logo overlay; caching strictly restricted. | **DEFERRED**. Must have explicit billing caps and executive approval. |
| **OpenSky / AIS Maritime Data** | CC BY-NC-SA 4.0 | **PROHIBITED** | Non-commercial only | N/A | **REJECTED**: Strict non-commercial clause violates commercial readiness. |

---

## 7. React/Cesium Compatibility & Vite Integration

Integrating CesiumJS into a **React 19.3.1 + Vite 8.3.5** application requires rigorous architectural separation:

### 7.1 Vite Static Asset Configuration
CesiumJS requires four static asset directories at runtime:
- `node_modules/cesium/Build/Cesium/Assets/`
- `node_modules/cesium/Build/Cesium/Workers/`
- `node_modules/cesium/Build/Cesium/ThirdParty/`
- `node_modules/cesium/Build/Cesium/Widgets/`

#### Evaluation of `vite-plugin-cesium` vs. Manual Asset Pipeline:
* `vite-plugin-cesium` (v1.2.x) was authored for Vite 2–4/5 and may encounter peer dependency warnings or hook incompatibilities with **Vite 8.3.5**.
* **Architectural Rule:** The application must use **either** `vite-plugin-cesium` (if compatibility testing passes) **or** a clean manual static asset configuration (e.g., `vite-plugin-static-copy` copying Cesium assets to `dist/cesium` and configuring `window.CESIUM_BASE_URL = '/cesium/'`), **NEVER overlapping configurations**. Overlapping configurations cause duplicated asset trees, ambiguous base URLs, and production build race conditions.
* **Mandatory Widget Styles:** The Cesium UI requires its base stylesheet. Any component importing Cesium must explicitly import:
  ```typescript
  import 'cesium/Build/Cesium/Widgets/widgets.css';
  ```
* **Build Verification:** Both development mode (`vite dev`) and production bundling (`vite build && vite preview`) must be independently executed and verified.

### 7.2 Cesium Rendering Architecture & `requestRenderMode`
* **Baseline Behavior:** By default, Cesium executes a continuous 60 FPS requestAnimationFrame render loop.
* **Explicit Optimization (`requestRenderMode = true`):** When enabled, Cesium renders a new frame *only* when explicitly signaled.
* **When `scene.requestRender()` is Required:**
  1. Camera movement (when user interaction ends or procedural camera fly-to completes).
  2. Entity updates (adding, modifying, or removing billboards, polylines, or polygons).
  3. Imagery / 3D Tile streaming updates (when new mesh tiles finish decoding and are ready for rasterization).
  4. Incoming WebSocket or REST telemetry updates.
* **Animation Loop & Clock Rule:** 
  > [!CAUTION]
  > **Do NOT use `scene.postRender` as an animation clock.**
  > `scene.postRender` fires immediately *after* the scene renders. Under `requestRenderMode = true`, if the scene does not render, `postRender` stops firing, freezing any animation loop attached to it. Conversely, if a `postRender` callback calls `scene.requestRender()`, it creates an unintended recursive loop that defeats `requestRenderMode`.
  > Animations must use explicit clocks (such as Cesium's `Clock` or standard `requestAnimationFrame`) with explicit start/stop handles and cleanup.

### 7.3 Viewer Lifecycle Management in React 19
* **State vs. Ref Separation:**
  - The imperative `Cesium.Viewer` instance must be stored exclusively in a React `useRef<Cesium.Viewer | null>(null)`. It must **never** be stored in React component state (`useState`), as React 19 proxy wrappers cause fatal recursion and memory leaks when intercepting Cesium's internal WebGL state.
  - React state (`useState`) may manage UI status flags (e.g., `isViewerReady: boolean`, `loadError: string | null`, `activeMode: '2d' | '3d'`).
* **Context Policy:** Do **not** introduce a React Context unless multiple sibling or child components across different subtrees explicitly require shared viewer state. Encapsulate the viewer inside `CesiumViewerContainer.tsx`.
* **Explicit Destruction & Cancellation:**
  - Upon component unmount, all active event listeners (`ScreenSpaceEventHandler`), in-flight tile promises, and data subscriptions must be explicitly cancelled.
  - `viewer.destroy()` must be invoked, and the ref cleared:
    ```typescript
    useEffect(() => {
      let isCancelled = false;
      const viewer = new Cesium.Viewer(containerRef.current!, {
        animation: false,
        timeline: false,
        baseLayerPicker: false,
        fullscreenButton: false,
        geocoder: false,
        homeButton: false,
        sceneModePicker: false,
        navigationHelpButton: false,
        infoBox: false,
        selectionIndicator: false,
      });
      viewerRef.current = viewer;
      setIsReady(true);

      return () => {
        isCancelled = true;
        if (viewer && !viewer.isDestroyed()) {
          viewer.destroy();
        }
        viewerRef.current = null;
        setIsReady(false);
      };
    }, []);
    ```

---

## 8. Dual-Map Architecture Recommendation

```
+---------------------------------------------------------------------------------------+
|                                BUILDX WEB APPLICATION                                  |
|                                                                                       |
|  +---------------------------------------------------------------------------------+  |
|  | [Navbar] Mode Switcher:  (o) 2D Operational Map       ( ) 3D Forensic Studio    |  |
|  +---------------------------------------------------------------------------------+  |
|                                                                                       |
|  +------------------------------------------+  +-----------------------------------+  |
|  | PRIMARY OPERATIONAL VIEW                 |  | OPTIONAL 3D FORENSIC VIEW         |  |
|  | Engine: MapLibre GL JS (6.16.0)          |  | Engine: CesiumJS (Lazy Loaded)    |  |
|  | Status: DEFAULT / ALWAYS ACTIVE          |  | Status: MOUNTED ON DEMAND ONLY    |  |
|  | - Real-time hazard pins (Critical..Low)  |  | - 3D Terrain & Building context   |  |
|  | - PostGIS road segment risk styling      |  | - Vehicle trajectory breadcrumbs  |  |
|  | - Low baseline memory profile            |  | - Camera FOV frustum projection   |  |
|  | - Operational dashboard monitoring       |  | - Incident multi-angle replay     |  |
|  | - Multi-platform client support          |  | - Optional requestRenderMode      |  |
|  +------------------------------------------+  +-----------------------------------+  |
|                                                                                       |
+---------------------------------------------------------------------------------------+
```

### Architectural Policy:
* **MapLibre GL JS** remains the default, primary, permanent map engine.
* **CesiumJS** is strictly an auxiliary view for detailed forensic investigation, mounted only when the operator explicitly clicks "3D Forensic Studio".
* When switching modes, the inactive viewer is unmounted or suspended to ensure **only ONE active WebGL context** occupies GPU resources at any time.

---

## 9. Data Integration Contract

BuildX is the sole source of truth. The 3D view consumes BuildX REST/WebSocket schemas and transforms them into Cesium entities.

### 9.1 Physical Hazard Contract
| Field | Source Type | Cesium Transformation | Status in BuildX |
| :--- | :--- | :--- | :--- |
| `hazard_id` | `UUID` | `entity.id = `hazard_${hazard_id}`` | **EXISTS** (`Hazard.id`) |
| `latitude` / `longitude` | `Float` | `Cesium.Cartesian3.fromDegrees(lon, lat, height)` | **EXISTS** |
| `hazard_type` | `String` | Billboard icon mapping (pothole, debris, crack, etc.) | **EXISTS** (`hazard_type`) |
| `risk_score` | `Float (0-100)` | Billboard color & scale ($85+$ Crimson, $70+$ Orange, etc.) | **EXISTS** (`risk_score`) |
| `verification_status` | `String` | Outer halo geometry (Solid ring if verified, dashed if unverified) | **EXISTS** (`verification_status`) |
| `confidence` | `Float (0-1)` | Tooltip / metadata description property | **EXISTS** (`confidence`) |
| `last_observed_at` | `ISO 8601` | Entity availability / temporal filtering | **EXISTS** (`last_detected_at`) |

### 9.2 Road Segment Contract
| Field | Source Type | Cesium Transformation | Status in BuildX |
| :--- | :--- | :--- | :--- |
| `segment_id` | `String` | `entity.id = `segment_${segment_id}`` | **EXISTS** (`RoadSegment.id`) |
| `coordinates` | `[lon, lat][]` | `Cesium.PolylineGraphics` with `clampToGround: true` | **EXISTS** (`coordinates`) |
| `risk_score` | `Float (0-100)` | Polyline stroke color according to risk category | **EXISTS** (`risk_score`) |
| `active_hazards` | `Integer` | Segment extrusion height / thickness or popup badge | **EXISTS** (`active_hazards`) |

### 9.3 Vehicle Telemetry Contract (Proposed Addition)
*Note: Currently absent from `frontend/src/types/index.ts`. Must be added when vehicle live tracking is introduced.*
```typescript
export interface VehicleTelemetry {
  device_id: string;          // UNIQUE IDENTIFIER (e.g., "VH-0824")
  timestamp: string;          // ISO 8601 UTC
  latitude: number;           // WGS84 degrees
  longitude: number;          // WGS84 degrees
  altitude_m?: number;        // Metres above ellipsoid (optional; fallback to ground clamp)
  heading_deg: number;        // 0-360 degrees clockwise from North
  speed_kmh: number;          // Vehicle velocity
  accuracy_m: number;         // Horizontal 1-sigma uncertainty circle
}
```

### 9.4 Near-Miss Trajectory Contract (Proposed Adapter)
*Note: Currently absent from runtime schemas. Modeled strictly from Deliverable 8 mathematical specifications.*
```typescript
export interface NearMissTrajectoryEvent {
  event_id: string;
  timestamp: string;
  conflict_location: { latitude: number; longitude: number };
  ttc_seconds: number | null; // Time-to-Collision
  pet_seconds: number | null; // Post-Encroachment Time
  confidence_score: number;   // 0.0 - 1.0
  severity_score: number;     // 0.0 - 1.0 normalized
  actor_trajectories: Array<{
    actor_id: string;
    path: Array<{ latitude: number; longitude: number; timestamp: string; speed_kmh: number }>;
  }>;
}
```

---

## 10. Road-Risk Visualization Plan

To prevent user confusion and maintain rigorous engineering integrity, the 3D visualization must adhere to explicit visual cues:

1. **Strict Scoring Preservation:** The visualization displays backend risk scores ($0 - 100$) directly. **No secondary risk calculation is permitted on the client.**
2. **Visual Differentiation Matrix:**
   - **Verified Physical Hazard:** Solid glowing 3D sphere + upright pin with permanent risk color.
   - **Unverified Hazard (Single Sighting):** Semi-transparent marker with flashing dashed yellow ring.
   - **Stale / Resolved Hazard (Decayed):** Desaturated gray pin (`#6B7280`) with low opacity ($0.4$).
   - **Live Telemetry vs. Simulated Data:** Simulated events must display a permanent, prominent warning label (`[SIMULATED - SYNTHETIC DATA]`) on both the HUD and the entity billboard.

---

## 11. Vehicle Trajectory Visualization Plan

Adapted from GEV's `trailRenderer.js` (for post-PoC execution):
1. **Dynamic SampledPositionProperty:** Vehicles are represented as `Cesium.Entity` instances backed by `Cesium.SampledPositionProperty`. Cesium automatically handles Hermite or Linear interpolation between incoming GPS pings.
2. **Curvature-Following Path:** Trails are drawn as polylines with `ArcType.GEODESIC`.
3. **Occlusion Handling (`depthFailMaterial`):**
   ```javascript
   material: new Cesium.PolylineGlowMaterialProperty({ glowPower: 0.25, color: Cesium.Color.CYAN }),
   depthFailMaterial: new Cesium.PolylineGlowMaterialProperty({ glowPower: 0.1, color: Cesium.Color.CYAN.withAlpha(0.25) })
   ```
   This guarantees that when a vehicle enters an urban canyon behind 3D buildings, the trajectory does not clip or flicker; it dims naturally, preserving situational awareness.

---

## 12. Rear-Camera Visualization Dependencies & Positioning Rigor

Visualizing the Android smartphone's rear camera frustum in 3D requires strict physical and mathematical rigor:

### 12.1 Planar Road Assumption Limitations
* **Planar Homography Constraint:** Standard 2D-to-3D inverse perspective mapping (homography) assumes a **locally flat, approximately planar road region** directly ahead of the vehicle.
* **Arbitrary Road Failure Modes:** On real-world roads, homography alone **cannot produce accurate hazard coordinates** under the following conditions:
  - Road crests, dips, or vertical curvature (hills).
  - Superelevation (banked road curves) or crown cross-slopes.
  - Potholes and road depressions themselves, where the damaged surface lies below the assumed nominal ground plane.
  - Road debris or obstacles that extend significantly above the ground plane.

### 12.2 Mandatory Calibration & Alignment Prerequisites
Before any camera frustum or hazard projection can be considered accurate, the following pipeline must be implemented:
1. **Camera Intrinsic Calibration:**
   - Accurate focal length ($f_x, f_y$), principal point ($c_x, c_y$).
   - Radial and tangential lens distortion coefficients ($k_1, k_2, p_1, p_2$).
2. **Vehicle Mounting Extrinsics:**
   - 3-axis orientation: Pitch angle $\theta$, roll angle $\phi$, and yaw offset $\psi$ relative to the vehicle's longitudinal axis.
   - Physical mount height $h_{\text{mount}}$ in metres above the contact ground plane.
3. **Multi-Frame Coordinate Transformations:**
   $$\text{Camera Optical Frame} \xrightarrow{[R|t]_{\text{ext}}} \text{Vehicle Body Frame} \xrightarrow{\text{Heading / Pitch / Roll}} \text{Local ENU Frame} \xrightarrow{\text{GNSS Coord}} \text{WGS84 ECEF}$$
4. **Sensor Timestamp Alignment:**
   - Sub-millisecond hardware timestamp synchronization between the Android CameraX frame-capture clock and the GNSS/IMU sampling clock to eliminate rolling-shutter spatial displacement.
5. **Error Bounds & Ground-Truth Validation:**
   - Longitudinal spatial error grows quadratically with target distance: $\Delta X \approx \frac{D^2}{h} \Delta \theta$. At $30\text{ metres}$, a pitch angle calibration error of just $1^\circ$ produces an along-track positioning error exceeding $9\text{ metres}$.
   - The system must undergo empirical ground-truth validation against physically surveyed ground markers before hazard projections can be presented as accurate.

---

## 13. V2V Visualization Dependencies & Standards

Direct Vehicle-to-Vehicle (V2V) communication is an architectural goal, but current technical realities must be stated clearly:

### 13.1 Current Status in BuildX
* **Direct V2V Does NOT Exist in BuildX Phase 1:** BuildX currently operates strictly as a **cloud-mediated advisory platform** ($\text{Vehicle} \xrightarrow{\text{Cellular}} \text{FastAPI} \xrightarrow{\text{WebSocket/FCM}} \text{Vehicle}$).
* **Terminology Distinction:** Cloud-mediated WebSockets and FCM push notifications provide *fleet-level advisory awareness*, but must **never** be labeled as direct V2V or real-time collision-avoidance links.

### 13.2 Automotive V2X Standards vs. Consumer Wireless
* **Standardized Automotive V2X:**
  - **C-V2X (Cellular V2X):** 3GPP Rel-14/15/16 PC5 direct sidelink operating on dedicated 5.9 GHz Intelligent Transport Systems (ITS) spectrum, independent of cellular base stations.
  - **DSRC / ITS-G5:** IEEE 802.11p / ETSI EN 302 663 dedicated short-range wireless communications.
* **Consumer P2P Protocols (BLE / Wi-Fi Aware):**
  - Smartphone-based Bluetooth Low Energy (BLE) or Wi-Fi Aware (NAN) are consumer ad-hoc radio protocols. They suffer from variable discovery latencies, RF congestion in the 2.4 GHz band, and unpredictable packet collisions. They cannot substitute for automotive-grade V2X safety links.
* **Market- & Architecture-Dependent Message Standards:**
  - **SAE J2735:** BSM (Basic Safety Message) standard primarily utilized in North America.
  - **ETSI CAM / DENM:** Cooperative Awareness Messages (CAM) and Decentralized Environmental Notification Messages (DENM) utilized in Europe.
  - These standards are market-specific and must not be treated as a single monolithic protocol.

### 13.3 Measurable Performance Targets (V2X Feasibility Study)
* Blanket guarantees (such as "sub-50 ms end-to-end latency") are removed.
* During the future V2X feasibility phase, the following measurable targets must be empirically benchmarked:
  - **Packet Delivery Ratio (PDR):** Target $\ge 90\%$ within safety warning zones ($< 150\text{ m}$).
  - **End-to-End Latency:** 95th percentile latency target $\le 100\text{ ms}$ for hazard alerts.
  - **Inter-Packet Arrival Jitter:** Target $\le 20\text{ ms}$ for trajectory tracking.

---

## 14. Performance and Hardware Risks

CesiumJS is a demanding WebGL application. Hardware constraints on client machines must be managed using empirical benchmark procedures rather than assumed performance metrics:

| Risk Category | Identified Hazard | Impact | Empirical Benchmark Protocol |
| :--- | :--- | :--- | :--- |
| **GPU & Thermal Load** | Cesium's continuous 60 FPS repainting loop on complex 3D scenes. | Client fan noise, thermal throttling, battery drain on laptops. | Measure GPU process % and frame times via Chrome DevTools Task Manager during 5-minute static idle vs. continuous user rotation. |
| **Memory / VRAM Leaks** | Retaining detached Cesium viewer DOM elements or uncollected WebGL textures. | Browser tab crashes with `CONTEXT_LOST_WEBGL`. | Track `performance.memory.usedJSHeapSize` before mount, during operation, and after 50 consecutive mount/unmount cycles. Target: zero net heap growth. |
| **Low-End Client Fallback** | Clients without discrete GPUs (e.g., Intel UHD integrated graphics) dropping frames. | UI stuttering and frozen interaction during 3D inspection. | Measure frame drop percentage; provide automatic UI degradation to flat WGS84 ellipsoid if average frame time exceeds $33.3\text{ ms}$ ($< 30\text{ FPS}$). |
| **Host Virtualization Boundary** | Docker cannot execute containers on the current host machine due to disabled BIOS virtualization. | Cannot run backend integration test suites locally inside Docker. | Verify frontend independently via Vite test/build; plan Docker execution on bare-metal or cloud runner. |

---

## 15. Security Risks

1. **API Key Leakage:** External services (Google 3D Tiles, Mapbox, TomTom) require API keys. Keys must **never** be hardcoded in client source files or committed to Git.
   - *Mitigation:* Use Vite environment variables (`import.meta.env.VITE_GOOGLE_3D_KEY`) and server-side token generation.
2. **Reverse Proxying for Tile Assets:** Direct browser requests to external tile servers expose client IP addresses and leak operational geographic bounding boxes.
   - *Mitigation:* Proxy third-party imagery requests through the FastAPI backend or configure strict Content Security Policy (CSP) headers.
3. **MinIO Evidence Pre-Signed URLs:** Storing hazard evidence photos in MinIO requires pre-signed URLs with short expirations (e.g., 15 minutes) to prevent unauthorized image scrapers from accessing road imagery.

---

## 16. Required Dependencies (Proposed for Future Addition)

If the minimal Phase 1.2 Proof of Concept is approved, the following additions would be made to `frontend/package.json`:

```json
{
  "dependencies": {
    "cesium": "^1.125.0"
  },
  "devDependencies": {
    "@types/cesium": "^1.72.0"
  }
}
```
*Note: Depending on the static asset strategy selected (Plugin vs. Static Copy), either `vite-plugin-cesium` (if peer-dependency verified) or `vite-plugin-static-copy` will be added. They will NEVER be installed together.*

---

## 17. Proposed File Additions

For the minimal implementation gate and future phases:

### Phase 1.2 Proof of Concept (Minimal Scope)
1. `frontend/src/components/cesium/CesiumViewerContainer.tsx`: Standalone React component wrapping a fixed-location Cesium viewer, importing `widgets.css`, managing `useRef` lifecycle, and executing explicit cleanup on unmount.
2. `frontend/src/types/cesium.d.ts`: TypeScript declarations for Cesium assets and build variables.

### Future Architectural Phases (Post-PoC Only)
3. `frontend/src/components/cesium/renderGovernor.ts`: TypeScript implementation of explicit animation hold throttling.
4. `frontend/src/components/cesium/trailRenderer.ts`: Curvature-aware polyline trail manager with depth-fail material.
5. `frontend/src/components/cesium/frustumGeometry.ts`: 3D camera FOV geometry generator.
6. `frontend/src/components/cesium/layers/hazardLayer.ts`: Adapts BuildX `Hazard[]` into Cesium billboard/point primitives.
7. `frontend/src/components/cesium/layers/segmentLayer.ts`: Adapts BuildX `RoadSegment[]` into clamped ground polylines.

---

## 18. Proposed File Modifications

Minimal, non-breaking modifications to existing files:

1. `frontend/vite.config.ts`: Add non-overlapping static asset configuration for Cesium assets.
2. `frontend/src/components/Navbar.tsx`: Add view switcher tab buttons: `[ 2D Operational ] | [ 3D Forensic ]`.
3. `frontend/src/App.tsx`: Incorporate state for `activeMapMode: '2d' | '3d'` with `<Suspense>` lazy-loading of `CesiumViewerContainer`.

---

## 19. Testing Strategy & Empirical Benchmark Procedures

1. **Static Build Verification:**
   - Execute `npm run build` (`tsc -b && vite build`) to confirm zero TypeScript compilation errors and verify Cesium static assets are correctly placed in `dist/`.
   - Execute `npm run preview` to confirm production bundle loads without 404s on Cesium workers or widgets.
2. **Lifecycle & Memory Leak Testing Protocol:**
   - Execute an automated test of 50 consecutive mount/unmount cycles between 2D MapLibre and 3D Cesium modes.
   - Measure JavaScript heap using `window.performance.memory.usedJSHeapSize` at baseline, cycle 25, and cycle 50.
   - Assert that no duplicate WebGL contexts remain active (`gl.isContextLost() === false` on old contexts).
3. **Frame-Rate & Rendering Metric Protocol:**
   - Measure draw calls, triangle counts, and frame deltas via `requestAnimationFrame` delta timestamps.
   - Profile idle frame rate under `requestRenderMode = true` vs. continuous rendering.

---

## 20. Implementation Phases (Execution Roadmap)

```
[Phase A/B: MINIMAL PROOF OF CONCEPT GATE]
  - Install Cesium dependency
  - Configure Vite static assets (non-overlapping)
  - Create lazy-loaded CesiumViewerContainer
  - Render fixed-location 3D globe (Bangalore)
  - Verify explicit cleanup & mount/unmount tests
       |
       v (Formal Evaluation Gate)
[Phase C: BuildX Physical Hazard Ingestion]
       |
       v
[Phase D: Road Segment Geometry & Risk Ingestion]
       |
       v
[Phase E: Vehicle Telemetry & Near-Miss Replay (Blocked on contracts)]
       |
       v
[Phase F: Camera FOV Frustum Visualization (Blocked on calibration)]
       |
       v
[Phase G: Render Governor & Optimization Benchmarking]
```

---

## 21. Explicit Blockers

1. **Docker Host Virtualization Disabled:** Docker cannot execute containers on the current host machine due to disabled BIOS virtualization. Backend integration testing against live PostgreSQL/PostGIS and Redis streams must run on bare-metal or cloud environments.
2. **Absence of Live Vehicle Telemetry Schema:** BuildX Phase 1 has schemas for individual road hazard events, but does not yet implement a persistent vehicle live-tracking session or WebSocket vehicle stream.
3. **Missing Smartphone Camera Calibration:** Optical intrinsic/extrinsic parameters for the Android rear-facing camera have not been established, blocking realistic 3D frustum alignment.
4. **Absence of Production Google Maps API Key:** Google Photorealistic 3D Tiles require a funded Google Cloud billing account. Open-source terrain/imagery must serve as the fallback until funding is provisioned.

---

## 22. Go / No-Go Recommendation

### Recommendation: **CONDITIONAL GO (PHASED READ-ONLY AUDIT PASSED)**
* **Proceed With:** Architectural planning and isolated component adaptation (Render Governor, Curvature Trail Renderer, Re:Earth 3D Terrain setup).
* **Hold / Do Not Implement Yet:** Do not touch the production BuildX codebase, install npm packages, or modify `package.json` until Phase 1 backend Docker virtualization is resolved and formal implementation approval is granted.
* **Architectural Mandate:** Retain MapLibre GL JS as the primary operational engine; treat Cesium as an on-demand forensic module.

---

## 23. Final Technical Corrections

This section explicitly synthesizes and resolves the 9 critical architectural corrections required by the technical review:

### 23.1 Detailed Resolution of the 9 Architectural Corrections

1. **Removal of Unsupported Performance Claims:**
   - All claims guaranteeing a "60% GPU reduction" or that MapLibre "runs flawlessly on all low-end devices" have been excised.
   - Replaced with rigorous empirical benchmark protocols measuring draw calls, JS heap memory via `window.performance.memory`, and GPU process utilization in Chromium Task Manager.
2. **Correction of Cesium Rendering Architecture:**
   - `requestRenderMode` is classified strictly as an **optional performance optimization**, not a mandatory architectural component.
   - Defined exact conditions when `scene.requestRender()` must be invoked (camera moves, entity mutations, tile load completions, WebSocket arrivals).
   - Explicitly prohibited using `scene.postRender` as an animation clock because it does not fire continuously under `requestRenderMode = true` and risks recursive render loops.
   - Established explicit start/stop handles with `requestAnimationFrame` or Cesium `Clock` ticks.
3. **Correction of Vite Integration:**
   - Documented the runtime necessity of the four Cesium static asset trees (`Assets`, `Workers`, `ThirdParty`, `Widgets`) and configuration of `window.CESIUM_BASE_URL`.
   - Mandated the inclusion of Cesium Widgets CSS (`import 'cesium/Build/Cesium/Widgets/widgets.css'`).
   - Evaluated `vite-plugin-cesium` against **Vite 8.3.5**, identifying potential peer dependency warnings.
   - Established strict architectural rule: **Use EITHER `vite-plugin-cesium` OR manual static copy, NEVER overlapping configurations.**
   - Mandated dual build verification: `vite dev` and `vite build && vite preview`.
4. **Correction of MapLibre Cost & Provider Statements:**
   - Clearly decoupled MapLibre GL JS (open-source BSD 3-Clause library) from tile provider costs.
   - Documented CARTO and OpenStreetMap Tile Usage Policies, rate limits, mandatory attribution, and the necessity of self-hosted tiles (e.g. PMTiles) or commercial subscriptions (MapTiler) for high-volume production.
5. **Correction of Camera Positioning & Homography Rigor:**
   - Stated that inverse perspective mapping (homography) assumes an approximately planar, locally flat road surface.
   - Explicitly acknowledged that homography alone **fails** on arbitrary roads with vertical curvature (crests/dips), cross-slopes, or non-planar pothole depths.
   - Defined mandatory prerequisites: camera intrinsic calibration ($f_x, f_y, c_x, c_y, k_1, k_2, p_1, p_2$), vehicle mounting extrinsics (pitch $\theta$, roll $\phi$, yaw $\psi$, mount height $h$), coordinate frame transformations (Camera $\rightarrow$ Vehicle Body $\rightarrow$ ENU $\rightarrow$ WGS84), and sub-millisecond hardware timestamp alignment between CameraX and GNSS/IMU.
   - Highlighted quadratic error scaling with distance ($\Delta X \propto D^2 / h \cdot \Delta \theta$) and required empirical ground-truth validation.
6. **Correction of V2V Requirements:**
   - Removed the blanket "sub-50 ms end-to-end latency guarantee."
   - Defined measurable evaluation metrics (Packet Delivery Ratio $\ge 90\%$, 95th percentile latency $\le 100\text{ ms}$, jitter $\le 20\text{ ms}$) to be established during future feasibility studies.
   - Clearly separated consumer peer-to-peer protocols (BLE, Wi-Fi Aware) from standardized automotive V2X (C-V2X 3GPP PC5, DSRC / IEEE 802.11p in dedicated 5.9 GHz spectrum).
   - Clarified that SAE J2735, ETSI CAM, and DENM are market- and architecture-dependent standards.
   - Explicitly declared that direct V2V does **not** currently exist in BuildX.
7. **Correction of Viewer Lifecycle Management:**
   - Mandated storing the imperative `Cesium.Viewer` instance in `useRef<Cesium.Viewer | null>(null)` (never `useState`).
   - Confirmed React `useState` may only manage UI status flags (`isViewerReady`, `loadError`).
   - Detailed explicit teardown in `useEffect`: `viewer.destroy()`, event listener disposal, and cancellation of in-flight asynchronous promises.
   - Prohibited introducing React Context unless shared multi-component state requires it.
8. **Correction of Re:Earth Provider Statements:**
   - Documented mandatory upstream attribution (Project PLATEAU / MLIT Japan, GSI, AW3D30).
   - Emphasized that a public keyless endpoint does **not** imply unlimited commercial usage or guaranteed uptime/SLA.
9. **Reconciliation of Technology Stack:**
   - Verified and reconciled exact resolved package versions from `package-lock.json`: React `19.3.1`, React DOM `19.3.1`, Vite `8.3.5`, TypeScript `7.0.2`, MapLibre GL `6.16.0`.
   - Updated and corrected any legacy text describing React 18: the active codebase runs **React 19.3.1**.

---

### 23.2 Corrected Implementation Scope (Proof of Concept Minimal Gate)

To guarantee zero destabilization of BuildX, the **initial implementation gate is strictly limited to an isolated, minimal Proof of Concept (PoC)**:

#### What IS Included in the Minimal PoC:
1. Addition of the `cesium` dependency to `frontend/package.json`.
2. A single, non-overlapping Vite static asset configuration (ensuring `Assets/`, `Workers/`, `Widgets/` are resolved).
3. Addition of `import 'cesium/Build/Cesium/Widgets/widgets.css'`.
4. A standalone, lazy-loaded (`React.lazy`) React wrapper component (`CesiumViewerContainer.tsx`).
5. A single, fixed-location 3D globe centered on a fixed coordinate (e.g., Bangalore center: $12.9716^\circ\text{ N}, 77.5946^\circ\text{ E}$).
6. Strict lifecycle management using `useRef`, explicit `viewer.destroy()`, and promise cancellation.
7. Passing development build (`npm run dev`) and production build (`npm run build && npm run preview`).

#### What is EXPLICITLY EXCLUDED from the Minimal PoC:
* **NO** 3D terrain providers (no Re:Earth quantized-mesh terrain).
* **NO** Google Photorealistic 3D Tiles.
* **NO** Render Governor or custom requestRender throttling.
* **NO** live vehicle tracking or telemetry streams.
* **NO** BuildX hazard ingestion or billboard markers.
* **NO** road segment geometry or risk color extrusions.
* **NO** curvature-aware trail renderers.
* **NO** camera frustum pyramids or field-of-view visualization.

These capabilities will be evaluated as independent, sequential PRs only after the minimal viewer PoC passes all build, lifecycle, and memory teardown tests.

---

### 23.3 Exact Files Proposed for Modification
For the minimal PoC:
1. `frontend/vite.config.ts`: Addition of non-overlapping Cesium static asset handling.
2. `frontend/package.json`: Addition of `cesium` and `@types/cesium`.
3. `frontend/src/App.tsx`: Addition of lazy-loaded mode switch (`[2D Map] | [3D PoC]`).
4. `frontend/src/components/cesium/CesiumViewerContainer.tsx` *(New File)*: Minimal isolated viewer.

---

### 23.4 Dependencies Proposed for Addition
```json
{
  "dependencies": {
    "cesium": "^1.125.0"
  },
  "devDependencies": {
    "@types/cesium": "^1.72.0"
  }
}
```
*(Plus either `vite-plugin-cesium` or `vite-plugin-static-copy`, strictly mutually exclusive).*

---

### 23.5 Tests Required
1. **Compilation Test:** `npm run build` (`tsc -b && vite build`) executes cleanly with zero TypeScript errors.
2. **Asset Resolution Test:** In `npm run preview`, verify network requests for Cesium Web Workers (`Workers/createVerticesFromQuantizedTerrain.js`, etc.) return HTTP 200 without 404/MIME errors.
3. **Lifecycle Teardown Test:** 50 consecutive mount/unmount cycles between 2D and 3D modes without WebGL context loss or progressive memory growth.

---

### 23.6 Remaining Risks
1. **Vite 8 Peer Compatibility:** Potential peer dependency warnings between Vite `8.3.5` and Cesium build plugins requiring manual static copy fallback.
2. **Host Virtualization Inactivity:** Inability to run backend Docker containers locally until BIOS virtualization is enabled.
3. **Client GPU Variability:** Low-end client GPUs experiencing high memory allocation during Cesium initialization.

---

### 23.7 Final GO/NO-GO Decision

### **GO — FOR MINIMAL PROOF OF CONCEPT PLANNING ONLY**
**NO-GO FOR IMMEDIATE CODE MODIFICATIONS.**

The technical audit, risk mitigations, and mathematical boundaries are now fully reconciled. However, per the strict project guidelines, **no code modifications will be performed until formal engineering lead approval is granted.**
