import os

def patch_mapscreen_step2():
    path = r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\map\MapScreen.kt"
    with open(path, "r", encoding="utf-8") as f:
        content = f.read()

    # 1. Add state variables for zero-flicker markers & camera
    old_state = """    var showAheadCorridorHud by remember { mutableStateOf(true) } // Visible by default for NIRA Dynamics experience
    var showJunctionSheet by remember { mutableStateOf(false) }"""

    new_state = """    var showAheadCorridorHud by remember { mutableStateOf(true) } // Visible by default for NIRA Dynamics experience
    var showJunctionSheet by remember { mutableStateOf(false) }

    // Stable marker references & jitter dampeners (Zero-Flicker Architecture)
    var liveVehicleMarker by remember { mutableStateOf<Marker?>(null) }
    val hazardMarkersMap = remember { mutableMapOf<String, Marker>() }
    var lastRenderedLat by remember { mutableDoubleStateOf(0.0) }
    var lastRenderedLon by remember { mutableDoubleStateOf(0.0) }
    var lastRenderedHeading by remember { mutableFloatStateOf(-999.0f) }
    var lastCameraTarget by remember { mutableStateOf<LatLng?>(null) }
    var lastCameraBearing by remember { mutableDoubleStateOf(-999.0) }

    // Reset marker cache when style reloads (e.g. basemap theme switch)
    LaunchedEffect(isMapStyleReady) {
        if (isMapStyleReady) {
            liveVehicleMarker = null
            hazardMarkersMap.clear()
            lastRenderedLat = 0.0
            lastRenderedLon = 0.0
            lastRenderedHeading = -999.0f
        }
    }"""

    assert old_state in content, "old_state not found"
    content = content.replace(old_state, new_state, 1)

    # 2. Replace LaunchedEffect(maplibreMap, isMapStyleReady... with zero-flicker GeoJSON & incremental marker update
    # Find start and end of LaunchedEffect
    start_tag = "    // Render vehicle marker, forward pathways, lookahead corridor, and hazard pins"
    end_tag = "    // Set marker click listener"

    start_idx = content.find(start_tag)
    end_idx = content.find(end_tag)
    assert start_idx != -1 and end_idx != -1, f"Could not find bounds: {start_idx}, {end_idx}"

    new_launched_effect = """    // Render vehicle marker, forward pathways, lookahead corridor, and hazard pins
    // ZERO-FLICKER ATOMIC ARCHITECTURE: Uses persistent MapLibre GeoJSON sources and native GL layers
    LaunchedEffect(maplibreMap, isMapStyleReady, activeHazards, aheadAlerts, layerToggles, alignmentMode, carLat, carLon, currentHeading) {
        val map = maplibreMap ?: return@LaunchedEffect
        if (!isMapStyleReady) return@LaunchedEffect
        val style = map.style ?: return@LaunchedEffect

        val carLatLng = LatLng(carLat, carLon)

        // Jitter & oscillation suppression: only rebuild geometry when vehicle moves > 0.4m or turns > 1.2 degrees
        val distMovedM = calculateGeodesicDistance(lastRenderedLat, lastRenderedLon, carLat, carLon)
        val headingDelta = abs(currentHeading - lastRenderedHeading)
        val shouldUpdateGeometry = distMovedM > 0.4 || headingDelta > 1.2f

        if (shouldUpdateGeometry) {
            lastRenderedLat = carLat
            lastRenderedLon = carLon
            lastRenderedHeading = currentHeading

            // 1. Aligned Road Pathway GeoJSON Update
            if (layerToggles.showRoadRiskSegments) {
                val routePoints = generateRouteCorridorPoints(carLat, carLon, currentHeading)
                val linePoints = routePoints.map { Point.fromLngLat(it.longitude, it.latitude) }
                style.getSourceAs<GeoJsonSource>(SRC_ROUTE)?.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(linePoints)))
            }

            // 2. 3D Ahead-of-Vehicle Lookahead Corridor Strip GeoJSON Update (480m forward)
            if (layerToggles.showAheadCorridor) {
                val corridorPolygon = calculateForwardCorridorPolygon(
                    carLat = carLat,
                    carLon = carLon,
                    headingDeg = currentHeading,
                    lookaheadM = 480.0,
                    halfWidthM = 12.0
                )
                val corridorRing = listOf(corridorPolygon.map { Point.fromLngLat(it.longitude, it.latitude) })
                style.getSourceAs<GeoJsonSource>(SRC_LOOKAHEAD_CORRIDOR)?.setGeoJson(Feature.fromGeometry(Polygon.fromLngLats(corridorRing)))
            }

            // 3. Directional Forward Vision Beam Cone GeoJSON Update (60m cone)
            val beamPoints = listOf(
                carLatLng,
                projectForward(carLat, carLon, currentHeading - 15f, 60.0, 0.0),
                projectForward(carLat, carLon, currentHeading + 15f, 60.0, 0.0),
                carLatLng
            )
            val beamRing = listOf(beamPoints.map { Point.fromLngLat(it.longitude, it.latitude) })
            style.getSourceAs<GeoJsonSource>(SRC_VISION_BEAM)?.setGeoJson(Feature.fromGeometry(Polygon.fromLngLats(beamRing)))

            // 4. GPS Accuracy Circle GeoJSON Update
            if (hasGpsFix && accuracyM > 0) {
                val circlePoints = generateCircleCoordinates(carLat, carLon, accuracyM.toDouble().coerceIn(3.0, 30.0))
                val circleRing = listOf(circlePoints.map { Point.fromLngLat(it.longitude, it.latitude) })
                style.getSourceAs<GeoJsonSource>(SRC_GPS_ACCURACY)?.setGeoJson(Feature.fromGeometry(Polygon.fromLngLats(circleRing)))
            }
        }

        // Toggle layer visibilities instantaneously via style properties (no geometry re-allocation)
        style.getLayer(LAYER_ROUTE_GLOW)?.setProperties(
            PropertyFactory.visibility(if (layerToggles.showRoadRiskSegments) Property.VISIBLE else Property.NONE)
        )
        style.getLayer(LAYER_ROUTE_CORE)?.setProperties(
            PropertyFactory.visibility(if (layerToggles.showRoadRiskSegments) Property.VISIBLE else Property.NONE)
        )
        style.getLayer(LAYER_CORRIDOR_FILL)?.setProperties(
            PropertyFactory.visibility(if (layerToggles.showAheadCorridor) Property.VISIBLE else Property.NONE)
        )
        style.getLayer(LAYER_CORRIDOR_STROKE)?.setProperties(
            PropertyFactory.visibility(if (layerToggles.showAheadCorridor) Property.VISIBLE else Property.NONE)
        )

        // 5. Vehicle Tracker Marker: Update in-place (no map.clear()!)
        val statusSnippet = if (hasGpsFix) {
            "Heading: ${currentHeading.roundToInt()}° | Speed: ${speedKmh.roundToInt()} km/h | Acc: ±${accuracyM.roundToInt()}m"
        } else {
            "STANDBY POSITION | Heading: ${currentHeading.roundToInt()}°"
        }
        if (liveVehicleMarker == null) {
            liveVehicleMarker = map.addMarker(
                MarkerOptions()
                    .position(carLatLng)
                    .title(if (hasGpsFix) "🚗 LIVE VEHICLE (THIS DEVICE)" else "📍 STANDBY VEHICLE")
                    .snippet(statusSnippet)
            )
        } else {
            liveVehicleMarker?.position = carLatLng
            liveVehicleMarker?.snippet = statusSnippet
        }

        // 6. Hazard Markers: Incremental update & prune (no map.clear()!)
        val visibleHazards = activeHazards.filter { h ->
            val t = h.eventType.lowercase()
            when {
                "pothole" in t -> layerToggles.showPotholes
                "speed" in t -> layerToggles.showSpeedBreakers
                "crack" in t || "damage" in t -> layerToggles.showRoadDamage
                "accident" in t -> layerToggles.showAccidents
                "near_miss" in t || "braking" in t -> layerToggles.showNearMisses
                else -> true
            }
        }
        val visibleIds = visibleHazards.map { it.hazardId }.toSet()

        // Prune removed markers
        val staleKeys = hazardMarkersMap.keys.filter { it !in visibleIds }
        for (k in staleKeys) {
            hazardMarkersMap.remove(k)?.let { map.removeMarker(it) }
        }

        // Add or update visible markers
        for (h in visibleHazards) {
            val isDemo = h.isSimulated || h.isDiagnostic || h.hazardId.startsWith("demo_")
            val prefix = if (isDemo) "[DEMO] " else ""
            val title = when {
                "pothole" in h.eventType.lowercase() -> "${prefix}🕳️ POTHOLE"
                "speed" in h.eventType.lowercase() -> "${prefix}⚠️ SPEED BREAKER"
                "crack" in h.eventType.lowercase() || "damage" in h.eventType.lowercase() -> "${prefix}⚡ ROAD DAMAGE"
                "accident" in h.eventType.lowercase() -> "${prefix}🚨 ACCIDENT"
                "near_miss" in h.eventType.lowercase() || "braking" in h.eventType.lowercase() -> "${prefix}🛑 NEAR-MISS"
                else -> "${prefix}⚠️ HAZARD"
            }
            val dist = calculateGeodesicDistance(carLat, carLon, h.latitude, h.longitude).roundToInt()
            val snippet = "${dist}m ahead | Conf: ${(h.confidence * 100).roundToInt()}% | Status: ${h.status}"

            val existing = hazardMarkersMap[h.hazardId]
            if (existing != null) {
                existing.position = LatLng(h.latitude, h.longitude)
                existing.snippet = snippet
            } else {
                val m = map.addMarker(
                    MarkerOptions()
                        .position(LatLng(h.latitude, h.longitude))
                        .title(title)
                        .snippet(snippet)
                )
                if (m != null) {
                    hazardMarkersMap[h.hazardId] = m
                }
            }
        }

        // 7. Dynamic Camera Auto-Centering (Smoothed with threshold check to prevent animation fight)
        if (isFollowingVehicle) {
            val mapBearing = if (alignmentMode == TrackerAlignmentMode.NORTH_UP) 0.0 else currentHeading.toDouble()
            val distFromCamM = lastCameraTarget?.let {
                calculateGeodesicDistance(it.latitude, it.longitude, carLat, carLon)
            } ?: 999.0
            val bearingDelta = abs(mapBearing - lastCameraBearing)

            if (distFromCamM > 1.5 || bearingDelta > 2.5) {
                lastCameraTarget = carLatLng
                lastCameraBearing = mapBearing
                val cameraPosition = CameraPosition.Builder()
                    .target(carLatLng)
                    .zoom(17.2)
                    .bearing(mapBearing)
                    .tilt(38.0)
                    .build()
                map.easeCamera(CameraUpdateFactory.newCameraPosition(cameraPosition), 350)
            }
        }
    }

"""
    content = content[:start_idx] + new_launched_effect + content[end_idx:]

    # 3. Fix AndroidView duplicate setStyle and add OnMoveListener
    old_android_view = """        // MapLibre Android View with Carto Basemap
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize()
        ) { mv ->
            mv.getMapAsync { map ->
                maplibreMap = map
                val styleJson = when (basemapTheme) {
                    BasemapTheme.DARK_MATTER -> CARTO_DARK_MAP_STYLE_JSON
                    BasemapTheme.VOYAGER -> CARTO_VOYAGER_MAP_STYLE_JSON
                }
                map.setStyle(Style.Builder().fromJson(styleJson)) { _ ->
                    isMapStyleReady = true
                }

                // Handle manual drag/pan by user to disable auto-centering
                map.addOnCameraMoveStartedListener { reason ->
                    if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                        isFollowingVehicle = false
                    }
                }
            }
        }"""

    new_android_view = """        // MapLibre Android View with Carto Basemap (Lifecycle-Stable)
        AndroidView(
            factory = { mv ->
                mv.getMapAsync { map ->
                    maplibreMap = map
                    val styleJson = when (basemapTheme) {
                        BasemapTheme.DARK_MATTER -> CARTO_DARK_MAP_STYLE_JSON
                        BasemapTheme.VOYAGER -> CARTO_VOYAGER_MAP_STYLE_JSON
                    }
                    map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                        setupStableMapSourcesAndLayers(style)
                        isMapStyleReady = true
                    }

                    // Suspend auto-follow when user manually drags or touches the map
                    map.addOnCameraMoveStartedListener { reason ->
                        if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                            isFollowingVehicle = false
                        }
                    }
                }
                mv
            },
            modifier = Modifier.fillMaxSize()
        )"""

    assert old_android_view in content, "old_android_view not found"
    content = content.replace(old_android_view, new_android_view, 1)

    # 4. Fix Top Navigation Banner distinction: "7.1 km ahead" -> "Route: 7.1 km to destination"
    old_nav_banner = """                    Text(
                        text = "6 min",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Black,
                            fontSize = 13.sp,
                            color = Color.White
                        )
                    )
                    Text(
                        text = "7.1 km ahead",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            color = Color(0xFF94A3B8)
                        )
                    )"""

    new_nav_banner = """                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = Color(0xFF2563EB),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Text(
                                text = "DESTINATION ROUTE",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Black,
                                    fontSize = 8.sp,
                                    color = Color.White
                                ),
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = "6 min ETA",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = 12.sp,
                                color = Color.White
                            )
                        )
                    }
                    Text(
                        text = "7.1 km remaining to destination",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            color = Color(0xFF94A3B8)
                        )
                    )"""

    assert old_nav_banner in content, "old_nav_banner not found"
    content = content.replace(old_nav_banner, new_nav_banner, 1)

    # 5. Add V2V Test Button to action pills row
    old_hud_pill = """                        // Ahead HUD Toggle Button (NIRA Dynamics View)
                        Surface(
                            color = if (showAheadCorridorHud) Color(0xFF4F46E5) else Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF6366F1)),
                            modifier = Modifier.clickable { showAheadCorridorHud = !showAheadCorridorHud }
                        ) {
                            Text(
                                text = if (showAheadCorridorHud) "👁️ HUD [ON]" else "👁️ HUD [OFF]",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = Color.White
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }"""

    new_hud_pill = """                        // Ahead HUD Toggle Button (NIRA Dynamics View)
                        Surface(
                            color = if (showAheadCorridorHud) Color(0xFF4F46E5) else Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF6366F1)),
                            modifier = Modifier.clickable { showAheadCorridorHud = !showAheadCorridorHud }
                        ) {
                            Text(
                                text = if (showAheadCorridorHud) "👁️ HUD [ON]" else "👁️ HUD [OFF]",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = Color.White
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }

                        // Normal-Mode Direct V2V Test Hazard Trigger
                        Surface(
                            color = Color(0xFFDC2626),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFEF4444)),
                            modifier = Modifier.clickable {
                                onTriggerTestV2vHazard()
                            }
                        ) {
                            Text(
                                text = "🚨 V2V TEST",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Black,
                                    fontSize = 9.sp,
                                    color = Color.White
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }"""

    assert old_hud_pill in content, "old_hud_pill not found"
    content = content.replace(old_hud_pill, new_hud_pill, 1)

    with open(path, "w", encoding="utf-8") as f:
        f.write(content)
    print("MapScreen.kt part 2 patched successfully!")

if __name__ == "__main__":
    patch_mapscreen_step2()
