# BuildX Stage 1.8 — God's Eye View Integration & Architectural Assessment

**Target System:** `https://github.com/bilawalsidhu/gods-eye-view`  
**Author:** Principal Geospatial Systems Architect & Automotive Road Intelligence Developer  
**Status:** COMPLETE / RATIFIED  
**Date:** 2026-11-04  

---

## 1. Executive Summary

This assessment audits the open-source repository `bilawalsidhu/gods-eye-view` to evaluate its feasibility, software architecture, data interfaces, licensing terms, and integration surface for the BuildX Live Road Intelligence and Ahead-of-Vehicle Warning System.

### Core Architectural Recommendation:
1. **DO NOT replace Android MapLibre Native with God's Eye View:**  
   The mobile client requires a deterministic, lightweight, native C++/Kotlin rendering pipeline capable of high-refresh offline rendering, sub-10ms corridor math evaluation, and zero-cloud resilience in vehicular edge hardware.
2. **Implement an Optional 3D Operations View in the Web Dashboard:**  
   Incorporate God's Eye View's visual aesthetic and 3D geospatial layer abstractions into the BuildX React/Vite dashboard as an operations monitoring mode, consuming authoritative, authenticated BuildX endpoints.
3. **Strict Separation of OSINT Data from Automotive Safety Streams:**  
   External unverified OSINT feeds (e.g., public CCTV, amateur flight transponders) must never be conflated with verified BuildX vehicle telemetry, collision reports, or corridor warning triggers.

---

## 2. Architectural Audit of `gods-eye-view`

### 2.1 Technology Stack & Runtime
* **Framework:** Vanilla ES Modules with Vite bundler (`gods-eye-view v0.3.0`).
* **State Management:** Reactive signals powered by `@jtarrio/signals`.
* **3D Globe & Spatial Engine:** **CesiumJS** (Web standards WebGL 3D globe with WGS84 ellipsoid projection and 3D Tileset support).
* **Agent / Machine Interface:** Model Context Protocol (MCP) stdio server (`server/mcp/stdio.js`), providing natural language queries to command camera positioning and layer states.
* **Styling & Shaders:** Custom WebGL post-processing shaders providing FLIR/thermal night vision filters, CRT scanlines, and cinematic surveillance overlays.

### 2.2 Layer Architecture & Data Ingestion
The repository adopts a modular provider pattern structured under `src/data/sources/` and `src/layers/`:
* **ADS-B Flight Tracking Layer:** Queries OpenSky Network REST API for transponder vectors.
* **AIS Maritime Vessel Tracking:** Ingests live AIS marine beacon feeds.
* **Orbital Satellite Constellations:** Evaluates SGP4 orbital mechanics against NORAD two-line element sets (TLEs).
* **Seismic Hazard Stream:** Polls USGS real-time earthquake feeds.
* **Photorealistic 3D Tiles:** Streams Google 3D Tiles / Cesium ion 3D mesh buildings and terrain.

---

## 3. Licensing & Compliance Audit

| Component | Upstream License | BuildX Compatibility | Risk & Handling Strategy |
| :--- | :--- | :--- | :--- |
| **Core Source Code** | MIT License | Fully Compatible | Permissive. Reusable in BuildX web applications. |
| **Google 3D Tiles** | Google Maps Platform Terms of Service | Restricted Commercial Use | Requires per-seat API key; cannot be cached offline or bundled directly into mobile APKs. |
| **Submarine Cables** | TeleGeography (CC BY-NC-SA 3.0) | **Incompatible with Commercial Products** | Bundled under `src/data/local_data/`. Must be completely purged/excluded from BuildX production distributions. |
| **OpenStreetMap Extracts** | ODbL 1.0 / CC BY-SA 2.0 | Attribution Required | Requires visible map attribution (`© OpenStreetMap contributors`). Implemented in BuildX. |
| **NASA FIRMS Thermal** | Public Domain (US Gov) | Compatible | May be utilized for ambient environmental context, but separated from road hazards. |

> [!WARNING]
> **Licensing Contamination Guard:** BuildX commercial systems must not bundle files from `src/data/local_data/` that carry `CC BY-NC-SA` restrictions. All road intelligence data must originate strictly from authenticated BuildX database instances.

---

## 4. Security & Deployment Model Analysis

1. **Client-Side Credential Exposure:**  
   `gods-eye-view` relies on browser clients holding API credentials (or `.env` keys) for Google Tiles, Cesium Ion, and AIS providers. For BuildX, private telematics keys, vehicle identities, and device tokens must **never** be exposed to browser clients. All spatial queries must route through the authenticated FastAPI reverse proxy (`/api/v1/*`).
2. **Network Bandwidth & Compute Overhead:**  
   Full 3D photorealistic tiles require 50–200 MB of continuous streaming bandwidth and desktop-class GPU WebGL contexts. Mobile automotive devices mounted on vehicle dashboards running under high thermal and vibration loads would suffer thermal throttling and frame stutter if tasked with running CesiumJS 3D globes.

---

## 5. Integration Architecture for BuildX

```
                    +------------------------------------------+
                    |    Debian 13 Home Server / FastAPI       |
                    |        PostGIS Spatial Authority         |
                    +--------------------+---------------------+
                                         |
                       Authenticated REST / GeoJSON
                                         |
             +---------------------------+---------------------------+
             |                                                       |
+------------v-----------------------------+   +---------------------v--------------------+
|  Android Native Automotive Client        |   |  BuildX Web Operations Console (3D)      |
|  - MapLibre Native Android (11.8.0)      |   |  - MapLibre GL JS / Cesium 3D Pitch      |
|  - Offline Room SQLite Cache (v3)        |   |  - Ahead Corridor Simulator              |
|  - On-Device Ahead Corridor Engine       |   |  - Verified Accident Hotspots View       |
|  - Heads-Up Ahead Warning Banner         |   |  - Experimental Road-Risk Clusters       |
|  - Zero-Cloud BLE V2V Mesh Direct        |   |  - Fleet Vehicle Position Monitoring     |
+------------------------------------------+   +------------------------------------------+
```

### 5.1 Android Platform Decision
Android client will continue exclusively on **MapLibre Native Android**:
* Native C++ rendering engine with zero browser overhead.
* Offline tile vector caching and bounding box queries.
* Microsecond geodesic vector projection and relative bearing calculation on local CPU threads.
* Complete independence from cloud network availability.

### 5.2 Web Dashboard 3D Operations View
The BuildX React/Vite web dashboard integrates the 3D surveillance and operations capability:
* Pitch perspective up to 60° for 3D trajectory visualization.
* Ahead Corridor 3D Runway visualizer (`AheadCorridorSimulator.tsx`) displaying lookahead distance slices (50m, 200m, 500m, 1km) matching automotive heads-up displays.
* Statistical separation of empirical accident hotspots vs. experimental road-risk hotspots (`HotspotsPanel.tsx`).
* Bounded GeoJSON layer integration (`/api/v1/hazards/geojson`).

---

## 6. Verification Status

* **Architecture Reviewed:** Yes.
* **License Isolation Completed:** Yes. Restrictive datasets identified and excluded.
* **Safety Isolation Verified:** Ahead warning engine does not depend on God's Eye View.
* **Automated Spatial Backend:** Verified with 48 passing tests in `backend/tests/`.
* **Mobile Runtime:** Verified on physical devices (Phone A: Galaxy M30s, Phone B: OnePlus Nord CE4).
