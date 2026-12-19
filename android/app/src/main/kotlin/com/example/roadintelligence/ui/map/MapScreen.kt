package com.example.roadintelligence.ui.map

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.location.LocationManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.roadintelligence.ahead.AheadAlert
import com.example.roadintelligence.data.local.CachedHazardEntity
import com.example.roadintelligence.model.TelemetrySnapshot
import org.maplibre.android.MapLibre
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.annotations.PolygonOptions
import org.maplibre.android.annotations.PolylineOptions
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.Style
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

/**
 * State holding active layer toggles for the road hazard map.
 */
data class MapLayerToggles(
    val showPotholes: Boolean = true,
    val showSpeedBreakers: Boolean = true,
    val showRoadDamage: Boolean = true,
    val showAccidents: Boolean = true,
    val showNearMisses: Boolean = true,
    val showRoadRiskSegments: Boolean = true,
    val showVehicles: Boolean = true,
    val showAheadCorridor: Boolean = true,
    val showDemoData: Boolean = true
)

/** Alignment mode for vehicle tracker, heading indicator, and map perspective */
enum class TrackerAlignmentMode {
    ROAD_ALIGNED,   // Dynamic: Compass when slow/stationary, GPS track/bearing when moving
    COMPASS_SENSOR, // Uses real-time hardware orientation (Rotation Vector / Compass)
    NORTH_UP        // Fixed standard North-Up geographic perspective
}

/** Basemap visual theme */
enum class BasemapTheme {
    DARK_MATTER, // Sleek dark automotive HUD theme matching NIRA Dynamics
    VOYAGER      // Bright full-detail street & road basemap with labels
}

/** CartoDB API Key */
private const val CARTO_API_KEY = "cb1_525r_1_5abd508c965ce4cecbe69c62"

/** Dark automotive basemap style matching NIRA Dynamics reference */
private const val CARTO_DARK_MAP_STYLE_JSON = """
{
  "version": 8,
  "name": "BuildX Dark Automotive Basemap",
  "sources": {
    "carto-dark": {
      "type": "raster",
      "tiles": [
        "https://basemaps.cartocdn.com/rastertiles/dark_all/{z}/{x}/{y}.png?key=cb1_525r_1_5abd508c965ce4cecbe69c62"
      ],
      "tileSize": 256,
      "attribution": "© OpenStreetMap contributors, © CARTO"
    }
  },
  "layers": [
    {
      "id": "carto-dark-layer",
      "type": "raster",
      "source": "carto-dark",
      "minzoom": 0,
      "maxzoom": 20
    }
  ]
}
"""

/** Bright street basemap style with complete road labels and building footprints */
private const val CARTO_VOYAGER_MAP_STYLE_JSON = """
{
  "version": 8,
  "name": "BuildX CartoDB Voyager Road Map",
  "sources": {
    "carto-voyager": {
      "type": "raster",
      "tiles": [
        "https://basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}.png?key=cb1_525r_1_5abd508c965ce4cecbe69c62",
        "https://a.tile.openstreetmap.fr/hot/{z}/{x}/{y}.png"
      ],
      "tileSize": 256,
      "attribution": "© OpenStreetMap contributors, © CARTO"
    }
  },
  "layers": [
    {
      "id": "carto-voyager-layer",
      "type": "raster",
      "source": "carto-voyager",
      "minzoom": 0,
      "maxzoom": 20
    }
  ]
}
"""

/** Real OpenStreetMap roadway waypoints for B.S. Abdur Rahman Crescent Institute of Science and Technology, Vandalur, Chennai */
val REAL_CAMPUS_ROADWAY = listOf(
    LatLng(12.8732054, 80.0844084),
    LatLng(12.8737472, 80.0853016),
    LatLng(12.8745056, 80.0853109),
    LatLng(12.8748119, 80.0854671),
    LatLng(12.8754953, 80.0858154),
    LatLng(12.8757277, 80.0859338),
    LatLng(12.8761569, 80.0861490),
    LatLng(12.8765186, 80.0853891),
    LatLng(12.8769311, 80.0855903),
    LatLng(12.8773122, 80.0847049)
)

/**
 * Stage 1.10.2 — Live Road Intelligence Map Screen.
 * Implements NIRA Dynamics 3D Ahead-of-Vehicle Warning Corridor HUD + Interactive MapLibre Native Map.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    telemetry: TelemetrySnapshot,
    cachedHazards: List<CachedHazardEntity>,
    aheadAlerts: List<AheadAlert>,
    modifier: Modifier = Modifier,
    onRefreshHazards: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

    var maplibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var isMapStyleReady by remember { mutableStateOf(false) }
    var selectedHazard by remember { mutableStateOf<CachedHazardEntity?>(null) }
    var layerToggles by remember { mutableStateOf(MapLayerToggles()) }
    var isFollowingVehicle by remember { mutableStateOf(true) }
    var alignmentMode by remember { mutableStateOf(TrackerAlignmentMode.ROAD_ALIGNED) }
    var basemapTheme by remember { mutableStateOf(BasemapTheme.DARK_MATTER) }
    var showAheadCorridorHud by remember { mutableStateOf(true) } // Visible by default for NIRA Dynamics experience
    var showJunctionSheet by remember { mutableStateOf(false) }

    // MapView lifecycle management
    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context).apply {
            onCreate(null)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }

    // Determine current live coordinates:
    // 1. Direct live telemetry snapshot
    // 2. Fallback to system LocationManager last known location
    // 3. Fallback to campus coordinates
    val (rawLat, rawLon, hasGpsFix) = remember(telemetry.latitude, telemetry.longitude) {
        if (telemetry.latitude != null && telemetry.longitude != null && telemetry.latitude != 0.0) {
            Triple(telemetry.latitude!!, telemetry.longitude!!, true)
        } else {
            val lastLoc = getSystemLastKnownLocation(context)
            if (lastLoc != null && lastLoc.latitude != 0.0) {
                Triple(lastLoc.latitude, lastLoc.longitude, true)
            } else {
                Triple(12.875560, 80.085130, false)
            }
        }
    }

    val speedKmh = telemetry.speedKmh ?: 0.0f
    val accuracyM = telemetry.accuracyMeters ?: 5.0f

    // Vehicle position is ALWAYS the phone's true geographic location!
    // Never overwrite car position with a distant waypoint.
    val carLat = rawLat
    val carLon = rawLon

    // Calculate nearest road tangent bearing from campus network or forward movement
    val roadTangentBearing = remember(carLat, carLon) {
        calculateNearestRoadBearing(carLat, carLon, REAL_CAMPUS_ROADWAY)
    }

    // Dynamic Heading Calculation:
    // When moving (> 1.5 km/h), align with GPS course over ground / bearing.
    // When stationary or walking, align with the phone's hardware compass sensor!
    val currentHeading = when (alignmentMode) {
        TrackerAlignmentMode.ROAD_ALIGNED -> {
            if (speedKmh > 1.5f && (telemetry.bearingDegrees != null || telemetry.courseOverGroundDegrees != null)) {
                telemetry.courseOverGroundDegrees ?: telemetry.bearingDegrees!!
            } else {
                telemetry.deviceHeadingDegrees ?: telemetry.bearingDegrees ?: roadTangentBearing
            }
        }
        TrackerAlignmentMode.COMPASS_SENSOR -> {
            telemetry.deviceHeadingDegrees ?: telemetry.bearingDegrees ?: roadTangentBearing
        }
        TrackerAlignmentMode.NORTH_UP -> 0.0f
    }

    // Curated hazards aligned ahead along the vehicle's direction of travel
    val demoHazards = remember(carLat, carLon, currentHeading) {
        generateCuratedRoadHazards(carLat, carLon, currentHeading)
    }

    // Combined active hazard dataset based on toggles
    val activeHazards = remember(cachedHazards, demoHazards, layerToggles.showDemoData) {
        if (layerToggles.showDemoData) {
            cachedHazards + demoHazards
        } else {
            cachedHazards
        }
    }

    // Switch map style when basemapTheme changes
    LaunchedEffect(basemapTheme, maplibreMap) {
        val map = maplibreMap ?: return@LaunchedEffect
        isMapStyleReady = false
        val styleJson = when (basemapTheme) {
            BasemapTheme.DARK_MATTER -> CARTO_DARK_MAP_STYLE_JSON
            BasemapTheme.VOYAGER -> CARTO_VOYAGER_MAP_STYLE_JSON
        }
        map.setStyle(Style.Builder().fromJson(styleJson)) { _ ->
            isMapStyleReady = true
        }
    }

    // Render vehicle marker, forward pathways, lookahead corridor, and hazard pins
    LaunchedEffect(maplibreMap, isMapStyleReady, activeHazards, aheadAlerts, layerToggles, alignmentMode, carLat, carLon, currentHeading) {
        val map = maplibreMap ?: return@LaunchedEffect
        if (!isMapStyleReady) return@LaunchedEffect
        map.clear()

        val carLatLng = LatLng(carLat, carLon)

        // 1. Draw Aligned Road Pathway emanating from the vehicle position
        if (layerToggles.showRoadRiskSegments) {
            val routePoints = generateRouteCorridorPoints(carLat, carLon, currentHeading)

            // Outer Emerald Glow Buffer (14f)
            map.addPolyline(
                PolylineOptions()
                    .addAll(routePoints)
                    .color(AndroidColor.argb(160, 5, 150, 105))
                    .width(12f)
            )
            // Vibrant Mint Core Line (6f) - matching NIRA Dynamics route line
            map.addPolyline(
                PolylineOptions()
                    .addAll(routePoints)
                    .color(AndroidColor.argb(255, 52, 211, 153))
                    .width(6f)
            )

            // Trailing / Current Vehicle Highlight Segment (White / Purple)
            val trailPoints = listOf(
                projectForward(carLat, carLon, currentHeading, -30.0, 0.0),
                carLatLng
            )
            map.addPolyline(
                PolylineOptions()
                    .addAll(trailPoints)
                    .color(AndroidColor.argb(230, 167, 139, 250)) // Purple trail
                    .width(8f)
            )
        }

        // 2. Draw 3D Ahead-of-Vehicle Lookahead Corridor Strip (projecting forward 500m)
        if (layerToggles.showAheadCorridor) {
            val corridorPolygon = calculateForwardCorridorPolygon(
                carLat = carLat,
                carLon = carLon,
                headingDeg = currentHeading,
                lookaheadM = 480.0,
                halfWidthM = 12.0
            )
            map.addPolygon(
                PolygonOptions()
                    .addAll(corridorPolygon)
                    .fillColor(AndroidColor.argb(35, 59, 130, 246)) // Translucent Blue
                    .strokeColor(AndroidColor.argb(160, 96, 165, 250))
            )
        }

        // 3. Vehicle Directional Forward Vision Beam Cone
        val beamPoints = listOf(
            carLatLng,
            projectForward(carLat, carLon, currentHeading - 15f, 60.0, 0.0),
            projectForward(carLat, carLon, currentHeading + 15f, 60.0, 0.0),
            carLatLng
        )
        map.addPolygon(
            PolygonOptions()
                .addAll(beamPoints)
                .fillColor(AndroidColor.argb(90, 56, 189, 248)) // Sky blue vision cone
                .strokeColor(AndroidColor.argb(200, 14, 165, 233))
        )

        // 4. GPS Accuracy Circle around vehicle
        if (hasGpsFix && accuracyM > 0) {
            val circlePoints = generateCircleCoordinates(carLat, carLon, accuracyM.toDouble().coerceIn(3.0, 30.0))
            map.addPolygon(
                PolygonOptions()
                    .addAll(circlePoints)
                    .fillColor(AndroidColor.argb(20, 59, 130, 246))
                    .strokeColor(AndroidColor.argb(60, 59, 130, 246))
            )
        }

        // 5. High-Visibility Vehicle Tracker Marker (Purple circle with forward heading arrow)
        val statusSnippet = if (hasGpsFix) {
            "Heading: ${currentHeading.roundToInt()}° | Speed: ${speedKmh.roundToInt()} km/h | Acc: ±${accuracyM.roundToInt()}m"
        } else {
            "STANDBY POSITION | Heading: ${currentHeading.roundToInt()}°"
        }
        map.addMarker(
            MarkerOptions()
                .position(carLatLng)
                .title(if (hasGpsFix) "🚗 LIVE VEHICLE (THIS DEVICE)" else "📍 STANDBY VEHICLE")
                .snippet(statusSnippet)
        )

        // 6. Draw Hazard Markers along the road and surroundings
        for (h in activeHazards) {
            val t = h.eventType.lowercase()
            val shouldShow = when {
                "pothole" in t -> layerToggles.showPotholes
                "speed" in t -> layerToggles.showSpeedBreakers
                "crack" in t || "damage" in t -> layerToggles.showRoadDamage
                "accident" in t -> layerToggles.showAccidents
                "near_miss" in t || "braking" in t -> layerToggles.showNearMisses
                else -> true
            }
            if (!shouldShow) continue

            val isDemo = h.isSimulated || h.isDiagnostic || h.hazardId.startsWith("demo_")
            val prefix = if (isDemo) "[DEMO] " else ""
            val title = when {
                "pothole" in t -> "${prefix}🕳️ POTHOLE"
                "speed" in t -> "${prefix}⚠️ SPEED BREAKER"
                "crack" in t || "damage" in t -> "${prefix}⚡ ROAD DAMAGE"
                "accident" in t -> "${prefix}🚨 ACCIDENT"
                "near_miss" in t || "braking" in t -> "${prefix}🛑 NEAR-MISS"
                else -> "${prefix}⚠️ HAZARD"
            }
            val dist = calculateGeodesicDistance(carLat, carLon, h.latitude, h.longitude).roundToInt()
            val snippet = "${dist}m ahead | Conf: ${(h.confidence * 100).roundToInt()}% | Status: ${h.status}"

            map.addMarker(
                MarkerOptions()
                    .position(LatLng(h.latitude, h.longitude))
                    .title(title)
                    .snippet(snippet)
            )
        }

        // 7. Dynamic Camera Auto-Centering and Heading Tilt
        if (isFollowingVehicle) {
            val mapBearing = if (alignmentMode == TrackerAlignmentMode.NORTH_UP) 0.0 else currentHeading.toDouble()
            val cameraPosition = CameraPosition.Builder()
                .target(carLatLng)
                .zoom(17.2)
                .bearing(mapBearing)
                .tilt(38.0) // 3D Driving Perspective
                .build()
            map.animateCamera(CameraUpdateFactory.newCameraPosition(cameraPosition), 600)
        }
    }

    // Set marker click listener
    LaunchedEffect(maplibreMap, activeHazards) {
        val map = maplibreMap ?: return@LaunchedEffect
        map.setOnMarkerClickListener { marker ->
            val pos = marker.position
            val match = activeHazards.minByOrNull {
                hypot(it.latitude - pos.latitude, it.longitude - pos.longitude)
            }
            if (match != null && hypot(match.latitude - pos.latitude, match.longitude - pos.longitude) < 0.0008) {
                selectedHazard = match
            }
            true // Consumed
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // MapLibre Android View with Carto Basemap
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
        }

        // Top Controls Bar: Location info, Alignment toggle, Theme toggle, Junction report button
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(top = 8.dp)
        ) {
            // High-Tech Live Location & GPS Status Bar
            Surface(
                color = Color(0xFF0F172A).copy(alpha = 0.94f),
                contentColor = Color.White,
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF334155)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (hasGpsFix) Color(0xFF22C55E) else Color(0xFFEAB308))
                        )
                        Column {
                            Text(
                                text = if (hasGpsFix) "LIVE GPS LOCK" else "STANDBY POSITION",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Black,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.5.sp,
                                    color = if (hasGpsFix) Color(0xFF4ADE80) else Color(0xFFFDE047)
                                )
                            )
                            Text(
                                text = String.format(Locale.US, "%.5f°N, %.5f°E • ±%.0fm", carLat, carLon, accuracyM),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp,
                                    color = Color.LightGray
                                )
                            )
                        }
                    }

                    // Mode, Theme & Junction Reporting Controls
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Basemap Theme Toggle (Dark Matter / Voyager)
                        Surface(
                            color = Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF64748B)),
                            modifier = Modifier.clickable {
                                basemapTheme = if (basemapTheme == BasemapTheme.DARK_MATTER) BasemapTheme.VOYAGER else BasemapTheme.DARK_MATTER
                            }
                        ) {
                            Text(
                                text = if (basemapTheme == BasemapTheme.DARK_MATTER) "🌙 DARK" else "☀️ MAP",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = Color(0xFF38BDF8)
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }

                        // Alignment Selector Pill
                        Surface(
                            color = Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF3B82F6)),
                            modifier = Modifier.clickable {
                                alignmentMode = when (alignmentMode) {
                                    TrackerAlignmentMode.ROAD_ALIGNED -> TrackerAlignmentMode.COMPASS_SENSOR
                                    TrackerAlignmentMode.COMPASS_SENSOR -> TrackerAlignmentMode.NORTH_UP
                                    TrackerAlignmentMode.NORTH_UP -> TrackerAlignmentMode.ROAD_ALIGNED
                                }
                            }
                        ) {
                            Text(
                                text = when (alignmentMode) {
                                    TrackerAlignmentMode.ROAD_ALIGNED -> "🛣️ ROAD"
                                    TrackerAlignmentMode.COMPASS_SENSOR -> "🧭 COMPASS"
                                    TrackerAlignmentMode.NORTH_UP -> "⬆️ NORTH"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = Color(0xFF60A5FA)
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }

                        // Junction Reporting Button Pill
                        Surface(
                            color = if (showJunctionSheet) Color(0xFF0284C7) else Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF38BDF8)),
                            modifier = Modifier.clickable { showJunctionSheet = true }
                        ) {
                            Text(
                                text = "📍 JUNCTION",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = Color.White
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }

                        // Ahead HUD Toggle Button (NIRA Dynamics View)
                        Surface(
                            color = if (showAheadCorridorHud) Color(0xFF4F46E5) else Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF6366F1)),
                            modifier = Modifier.clickable { showAheadCorridorHud = !showAheadCorridorHud }
                        ) {
                            Text(
                                text = "👁️ HUD",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp,
                                    color = Color.White
                                ),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Horizontal Layer Filter Carousel
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LayerFilterPill(
                    label = "DEMO DATA",
                    active = layerToggles.showDemoData,
                    color = Color(0xFF8B5CF6),
                    onClick = { layerToggles = layerToggles.copy(showDemoData = !layerToggles.showDemoData) }
                )
                LayerFilterPill(
                    label = "Potholes",
                    active = layerToggles.showPotholes,
                    color = Color(0xFFF97316),
                    onClick = { layerToggles = layerToggles.copy(showPotholes = !layerToggles.showPotholes) }
                )
                LayerFilterPill(
                    label = "Speed Breakers",
                    active = layerToggles.showSpeedBreakers,
                    color = Color(0xFFEAB308),
                    onClick = { layerToggles = layerToggles.copy(showSpeedBreakers = !layerToggles.showSpeedBreakers) }
                )
                LayerFilterPill(
                    label = "Road Damage",
                    active = layerToggles.showRoadDamage,
                    color = Color(0xFFFB923C),
                    onClick = { layerToggles = layerToggles.copy(showRoadDamage = !layerToggles.showRoadDamage) }
                )
                LayerFilterPill(
                    label = "Accidents",
                    active = layerToggles.showAccidents,
                    color = Color(0xFFEF4444),
                    onClick = { layerToggles = layerToggles.copy(showAccidents = !layerToggles.showAccidents) }
                )
                LayerFilterPill(
                    label = "Near Misses",
                    active = layerToggles.showNearMisses,
                    color = Color(0xFF06B6D4),
                    onClick = { layerToggles = layerToggles.copy(showNearMisses = !layerToggles.showNearMisses) }
                )
                LayerFilterPill(
                    label = "Pathways",
                    active = layerToggles.showRoadRiskSegments,
                    color = Color(0xFF10B981),
                    onClick = { layerToggles = layerToggles.copy(showRoadRiskSegments = !layerToggles.showRoadRiskSegments) }
                )
                LayerFilterPill(
                    label = "Corridor",
                    active = layerToggles.showAheadCorridor,
                    color = Color(0xFF3B82F6),
                    onClick = { layerToggles = layerToggles.copy(showAheadCorridor = !layerToggles.showAheadCorridor) }
                )
            }
        }

        // NIRA Dynamics Style 3D Ahead-of-Vehicle Warning Corridor HUD
        // Directly matches user reference image media_1793796843877_ecdd551e.jpg
        AnimatedVisibility(
            visible = showAheadCorridorHud,
            enter = slideInHorizontally(initialOffsetX = { -it }),
            exit = slideOutHorizontally(targetOffsetX = { -it }),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = if (isLandscape) 12.dp else 94.dp, start = 8.dp)
                .width(if (isLandscape) 260.dp else 195.dp)
        ) {
            NiraAheadCorridorHud(
                primaryAlert = aheadAlerts.firstOrNull(),
                activeHazards = activeHazards,
                onDismiss = { showAheadCorridorHud = false }
            )
        }

        // Floating Action Buttons (Recenter, Zoom In, Zoom Out)
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Recenter / Follow Button
            FloatingActionButton(
                onClick = {
                    isFollowingVehicle = true
                    val mapBearing = if (alignmentMode == TrackerAlignmentMode.NORTH_UP) 0.0 else currentHeading.toDouble()
                    maplibreMap?.animateCamera(
                        CameraUpdateFactory.newCameraPosition(
                            CameraPosition.Builder()
                                .target(LatLng(carLat, carLon))
                                .zoom(17.2)
                                .bearing(mapBearing)
                                .tilt(38.0)
                                .build()
                        ),
                        600
                    )
                },
                containerColor = if (isFollowingVehicle) MaterialTheme.colorScheme.primary else Color(0xFF1E293B),
                contentColor = Color.White,
                modifier = Modifier.size(46.dp)
            ) {
                Text(text = "🎯", fontSize = 18.sp)
            }

            // Zoom In
            FloatingActionButton(
                onClick = { maplibreMap?.animateCamera(CameraUpdateFactory.zoomIn()) },
                containerColor = Color(0xFF1E293B),
                contentColor = Color.White,
                modifier = Modifier.size(46.dp)
            ) {
                Text(text = "+", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }

            // Zoom Out
            FloatingActionButton(
                onClick = { maplibreMap?.animateCamera(CameraUpdateFactory.zoomOut()) },
                containerColor = Color(0xFF1E293B),
                contentColor = Color.White,
                modifier = Modifier.size(46.dp)
            ) {
                Text(text = "−", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Attribution Pill (MapLibre requirement)
        Surface(
            color = Color.Black.copy(alpha = 0.65f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 8.dp, bottom = 8.dp)
                .clip(RoundedCornerShape(4.dp))
        ) {
            Text(
                text = "MapLibre Native | © OpenStreetMap contributors | © CARTO",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    color = Color.LightGray
                ),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        // Selected Marker Detail Bottom Sheet Modal
        AnimatedVisibility(
            visible = selectedHazard != null,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            selectedHazard?.let { h ->
                HazardDetailModalSheet(
                    hazard = h,
                    currentVehicleLat = carLat,
                    currentVehicleLon = carLon,
                    onClose = { selectedHazard = null }
                )
            }
        }

        // Stage 1.10: Junction Hazard Reporting & Streamlit Submission Modal Sheet
        if (showJunctionSheet) {
            JunctionReportingSheet(
                initialLat = carLat,
                initialLon = carLon,
                cachedHazards = activeHazards,
                onDismiss = { showJunctionSheet = false }
            )
        }
    }
}

/**
 * NIRA Dynamics Style 3D Ahead-of-Vehicle Warning Corridor HUD
 * Directly matching user attachment media_1793796843877_ecdd551e.jpg
 */
@Composable
fun NiraAheadCorridorHud(
    primaryAlert: AheadAlert?,
    activeHazards: List<CachedHazardEntity>,
    onDismiss: () -> Unit
) {
    Surface(
        color = Color(0xFF07111D).copy(alpha = 0.96f),
        contentColor = Color.White,
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF1E293B)),
        shadowElevation = 10.dp
    ) {
        Column(
            modifier = Modifier
                .padding(8.dp)
                .fillMaxWidth()
        ) {
            // Top Navigation Banner: "6 min | 7.1 km" with Exit button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0F1D2F), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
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
                    )
                }

                Surface(
                    color = Color(0xFF1E293B),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.clickable { onDismiss() }
                ) {
                    Text(
                        text = "Exit",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFCBD5E1)
                        ),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 3D Perspective Ahead Corridor Ribbon (0m to 1km)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .background(Color(0xFF040A10), RoundedCornerShape(8.dp))
                    .clip(RoundedCornerShape(8.dp))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height

                    // Horizon perspective road corridor
                    val topWidth = w * 0.36f
                    val bottomWidth = w * 0.88f
                    val topX = (w - topWidth) / 2f
                    val bottomX = (w - bottomWidth) / 2f

                    // Road background surface with terrain risk gradient
                    val roadPath = Path().apply {
                        moveTo(bottomX, h)
                        lineTo(topX, 15f)
                        lineTo(topX + topWidth, 15f)
                        lineTo(bottomX + bottomWidth, h)
                        close()
                    }
                    drawPath(
                        path = roadPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF091422),
                                Color(0xFF132F3D).copy(alpha = 0.6f),
                                Color(0xFF064E3B).copy(alpha = 0.8f),
                                Color(0xFF047857)
                            )
                        )
                    )

                    // Lateral Roadside Warning Shoulder Bands (Orange & Red)
                    // Far hazard band (orange)
                    val yFarTop = 15f + (h - 15f) * 0.22f
                    val yFarBot = 15f + (h - 15f) * 0.32f
                    val wFarTop = topWidth + (bottomWidth - topWidth) * 0.22f
                    val wFarBot = topWidth + (bottomWidth - topWidth) * 0.32f
                    val xFarLTop = (w - wFarTop) / 2f
                    val xFarLBot = (w - wFarBot) / 2f
                    val xFarRTop = xFarLTop + wFarTop
                    val xFarRBot = xFarLBot + wFarBot

                    // Left & Right orange shoulder warning bands (~800m)
                    drawPath(
                        path = Path().apply {
                            moveTo(xFarLTop - 6f, yFarTop)
                            lineTo(xFarLTop, yFarTop)
                            lineTo(xFarLBot, yFarBot)
                            lineTo(xFarLBot - 8f, yFarBot)
                            close()
                        },
                        color = Color(0xFFF59E0B)
                    )
                    drawPath(
                        path = Path().apply {
                            moveTo(xFarRTop, yFarTop)
                            lineTo(xFarRTop + 6f, yFarTop)
                            lineTo(xFarRBot + 8f, yFarBot)
                            lineTo(xFarRBot, yFarBot)
                            close()
                        },
                        color = Color(0xFFF59E0B)
                    )

                    // Mid hazard band (red - slippery) (~450m)
                    val yMidTop = 15f + (h - 15f) * 0.44f
                    val yMidBot = 15f + (h - 15f) * 0.54f
                    val wMidTop = topWidth + (bottomWidth - topWidth) * 0.44f
                    val wMidBot = topWidth + (bottomWidth - topWidth) * 0.54f
                    val xMidLTop = (w - wMidTop) / 2f
                    val xMidLBot = (w - wMidBot) / 2f
                    val xMidRTop = xMidLTop + wMidTop
                    val xMidRBot = xMidLBot + wMidBot

                    drawPath(
                        path = Path().apply {
                            moveTo(xMidLTop - 8f, yMidTop)
                            lineTo(xMidLTop, yMidTop)
                            lineTo(xMidLBot, yMidBot)
                            lineTo(xMidLBot - 10f, yMidBot)
                            close()
                        },
                        color = Color(0xFFEF4444)
                    )
                    drawPath(
                        path = Path().apply {
                            moveTo(xMidRTop, yMidTop)
                            lineTo(xMidRTop + 8f, yMidTop)
                            lineTo(xMidRBot + 10f, yMidBot)
                            lineTo(xMidRBot, yMidBot)
                            close()
                        },
                        color = Color(0xFFEF4444)
                    )

                    // Near hazard band (amber - road damage) (~150m)
                    val yNearTop = 15f + (h - 15f) * 0.68f
                    val yNearBot = 15f + (h - 15f) * 0.82f
                    val wNearTop = topWidth + (bottomWidth - topWidth) * 0.68f
                    val wNearBot = topWidth + (bottomWidth - topWidth) * 0.82f
                    val xNearLTop = (w - wNearTop) / 2f
                    val xNearLBot = (w - wNearBot) / 2f
                    val xNearRTop = xNearLTop + wNearTop
                    val xNearRBot = xNearLBot + wNearBot

                    drawPath(
                        path = Path().apply {
                            moveTo(xNearLTop - 9f, yNearTop)
                            lineTo(xNearLTop, yNearTop)
                            lineTo(xNearLBot, yNearBot)
                            lineTo(xNearLBot - 11f, yNearBot)
                            close()
                        },
                        color = Color(0xFFF97316)
                    )
                    drawPath(
                        path = Path().apply {
                            moveTo(xNearRTop, yNearTop)
                            lineTo(xNearRTop + 9f, yNearTop)
                            lineTo(xNearRBot + 11f, yNearBot)
                            lineTo(xNearRBot, yNearBot)
                            close()
                        },
                        color = Color(0xFFF97316)
                    )

                    // Road contour horizontal perspective wave lines (NIRA topology style)
                    val bands = listOf(0.12f, 0.24f, 0.36f, 0.48f, 0.60f, 0.72f, 0.84f)
                    for (b in bands) {
                        val y = 15f + (h - 15f) * b
                        val currW = topWidth + (bottomWidth - topWidth) * b
                        val currX = (w - currW) / 2f
                        val lineColor = when {
                            b < 0.30f -> Color(0xFF10B981).copy(alpha = 0.35f)
                            b < 0.55f -> Color(0xFFEAB308).copy(alpha = 0.50f)
                            b < 0.80f -> Color(0xFF059669).copy(alpha = 0.60f)
                            else -> Color(0xFF7C3AED).copy(alpha = 0.70f)
                        }
                        drawLine(
                            color = lineColor,
                            start = Offset(currX, y),
                            end = Offset(currX + currW, y),
                            strokeWidth = 1.6f
                        )
                    }

                    // 0m baseline
                    drawLine(
                        color = Color.White.copy(alpha = 0.95f),
                        start = Offset(bottomX, h - 8f),
                        end = Offset(bottomX + bottomWidth, h - 8f),
                        strokeWidth = 2.5f
                    )

                    // Vehicle chevron at 0m base (Purple badge with white arrow)
                    val chevX = w / 2f
                    val chevY = h - 14f
                    val chevPath = Path().apply {
                        moveTo(chevX, chevY - 10f)
                        lineTo(chevX - 7f, chevY + 3f)
                        lineTo(chevX, chevY - 2f)
                        lineTo(chevX + 7f, chevY + 3f)
                        close()
                    }
                    drawPath(path = chevPath, color = Color(0xFFA78BFA))
                }

                // Distance labels overlay on right edge
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .align(Alignment.CenterEnd)
                        .padding(end = 4.dp, top = 14.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "1 km", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, color = Color(0xFF94A3B8)))
                    Text(text = "500 m", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, color = Color(0xFF94A3B8)))
                    Text(text = "200 m", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, color = Color(0xFF94A3B8)))
                    Text(text = "0 m", style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, color = Color.White, fontWeight = FontWeight.Black))
                }

                // Forward Hazard Badges placed along the 3D ribbon
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Pothole / Road Damage at ~800m
                    AheadHazardPill(label = "⚡ Road Damage", color = Color(0xFFD97706))
                    // Slippery Road at ~450m
                    AheadHazardPill(label = "🔴 Slippery", color = Color(0xFFDC2626))
                    // Road Damage at ~120m
                    AheadHazardPill(label = "⚡ Road Damage", color = Color(0xFFEA580C))
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Primary Driver Warning Alert Card (matching NIRA Dynamics reference)
            Surface(
                color = Color(0xFF131F2E),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF97316)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFF97316).copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = "⚡", fontSize = 13.sp)
                    }

                    Column {
                        Text(
                            text = "Road Damage",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = 11.sp,
                                color = Color(0xFFFB923C)
                            )
                        )
                        Text(
                            text = "Be aware of the road conditions",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.sp,
                                color = Color(0xFFCBD5E1)
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Brand mark footer
            Text(
                text = "NIRA DYNAMICS  •  BUILDX AI",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 7.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF64748B),
                    letterSpacing = 1.sp
                ),
                modifier = Modifier.padding(start = 2.dp)
            )
        }
    }
}

@Composable
fun AheadHazardPill(label: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.88f),
        shape = RoundedCornerShape(12.dp),
        shadowElevation = 3.dp
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 8.sp,
                color = Color.White
            ),
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun LayerFilterPill(
    label: String,
    active: Boolean,
    color: Color,
    onClick: () -> Unit
) {
    Surface(
        color = if (active) color.copy(alpha = 0.85f) else Color(0xFF1E293B).copy(alpha = 0.85f),
        contentColor = Color.White,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .border(
                1.dp,
                if (active) color else Color.Gray.copy(alpha = 0.5f),
                RoundedCornerShape(20.dp)
            )
            .clickable { onClick() }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (active) FontWeight.Black else FontWeight.Normal,
                fontSize = 11.sp
            ),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
fun HazardDetailModalSheet(
    hazard: CachedHazardEntity,
    currentVehicleLat: Double,
    currentVehicleLon: Double,
    onClose: () -> Unit
) {
    val distMeters = calculateGeodesicDistance(
        currentVehicleLat, currentVehicleLon,
        hazard.latitude, hazard.longitude
    ).roundToInt()

    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US) }
    val isDemoOrSim = hazard.isSimulated || hazard.isDiagnostic || hazard.hazardId.startsWith("demo_")

    Surface(
        color = Color(0xFF0F172A),
        contentColor = Color.White,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .border(1.dp, Color(0xFF334155), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            // Prominent Demonstration / Simulation Warning Badge
            if (isDemoOrSim) {
                Surface(
                    color = Color(0xFF7C2D12),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            text = "⚠️ ILLUSTRATIVE DEMO DATA — NOT A VERIFIED ACCIDENT RECORD",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Black,
                                fontSize = 10.sp,
                                color = Color(0xFFFDE047)
                            )
                        )
                        Text(
                            text = "Generated for spatial evaluation. Strictly excluded from public accident statistics.",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                        )
                    }
                }
            }

            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = hazard.eventType.uppercase(),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.sp
                        ),
                        color = if (isDemoOrSim) Color(0xFFA78BFA) else Color(0xFFF97316)
                    )
                    Text(
                        text = "ID: ${hazard.hazardId.take(16)}...",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            color = Color.Gray
                        )
                    )
                }

                IconButton(onClick = onClose) {
                    Text(text = "✕", fontSize = 16.sp, color = Color.White)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Key Metrics Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricCard(
                    label = "SEVERITY",
                    value = String.format(Locale.US, "%.2f", hazard.severity),
                    color = Color(0xFFEF4444),
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    label = "CONFIDENCE",
                    value = "${(hazard.confidence * 100).roundToInt()}%",
                    color = Color(0xFF10B981),
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    label = "DISTANCE",
                    value = "${distMeters}m",
                    color = Color(0xFF3B82F6),
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    label = "STATUS",
                    value = hazard.status,
                    color = Color(0xFFEAB308),
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Metadata Breakdown
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1E293B), RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MetadataRow(
                    label = "Source Classification",
                    value = if (isDemoOrSim) "SIMULATOR / DEMO" else hazard.source
                )
                MetadataRow(
                    label = "GPS Coordinates",
                    value = String.format(Locale.US, "%.6f, %.6f (±%.1fm)", hazard.latitude, hazard.longitude, hazard.gpsUncertaintyM)
                )
                MetadataRow(
                    label = "Report Reports / Devices",
                    value = "${hazard.reportCount} reports from ${hazard.deviceCount} device(s)"
                )
                MetadataRow(
                    label = "Last Observed",
                    value = dateFormat.format(Date(hazard.lastSeenUtcMs))
                )
                MetadataRow(
                    label = "Risk Classification",
                    value = "${hazard.riskCategory ?: "MODERATE"} (${hazard.riskScore ?: 50}/100)"
                )
            }
        }
    }
}

@Composable
fun MetricCard(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF1E293B),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = Color.LightGray
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                ),
                color = color
            )
        }
    }
}

@Composable
fun MetadataRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(color = Color.Gray)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                color = Color.White
            )
        )
    }
}

/**
 * Calculates the segment tangent bearing of the nearest road segment.
 */
fun calculateNearestRoadBearing(lat: Double, lon: Double, roadway: List<LatLng>): Float {
    if (roadway.size < 2) return 26.4f

    var minDist = Double.MAX_VALUE
    var bestBearing = 26.4f

    for (i in 0 until roadway.size - 1) {
        val p1 = roadway[i]
        val p2 = roadway[i + 1]

        val segBearing = computeBearing(p1.latitude, p1.longitude, p2.latitude, p2.longitude)
        val midLat = (p1.latitude + p2.latitude) / 2.0
        val midLon = (p1.longitude + p2.longitude) / 2.0
        val d = calculateGeodesicDistance(lat, lon, midLat, midLon)

        if (d < minDist) {
            minDist = d
            bestBearing = segBearing
        }
    }

    return bestBearing
}

/**
 * Computes the initial forward bearing between two coordinates in degrees [0, 360).
 */
fun computeBearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
    val dLon = Math.toRadians(lon2 - lon1)
    val rLat1 = Math.toRadians(lat1)
    val rLat2 = Math.toRadians(lat2)

    val y = sin(dLon) * cos(rLat2)
    val x = cos(rLat1) * sin(rLat2) - sin(rLat1) * cos(rLat2) * cos(dLon)
    val b = Math.toDegrees(atan2(y, x)).toFloat()
    return (b + 360.0f) % 360.0f
}

/**
 * Generates dynamic route corridor points starting at the vehicle's actual location
 * and projecting forward along the direction of travel and road curves.
 */
fun generateRouteCorridorPoints(
    carLat: Double,
    carLon: Double,
    headingDeg: Float
): List<LatLng> {
    val pts = mutableListOf<LatLng>()
    // Start 30m behind vehicle to show connected path
    pts.add(projectForward(carLat, carLon, headingDeg, -30.0, 0.0))
    // Current vehicle point
    pts.add(LatLng(carLat, carLon))
    // Project forward 600m along the heading curve
    for (d in 25..600 step 25) {
        pts.add(projectForward(carLat, carLon, headingDeg, d.toDouble(), 0.0))
    }
    return pts
}

/**
 * Projects a point forward and laterally along heading degrees.
 */
fun projectForward(carLat: Double, carLon: Double, headingDeg: Float, forwardM: Double, lateralM: Double): LatLng {
    val headingRad = Math.toRadians(headingDeg.toDouble())
    val perpRad = headingRad + Math.PI / 2.0

    val cosLat = cos(Math.toRadians(carLat))
    val mPerDegLat = 111132.954
    val mPerDegLon = 111412.84 * cosLat

    val fwdLon = (forwardM * sin(headingRad)) / mPerDegLon
    val fwdLat = (forwardM * cos(headingRad)) / mPerDegLat

    val latLon = (lateralM * sin(perpRad)) / mPerDegLon
    val latLat = (lateralM * cos(perpRad)) / mPerDegLat

    return LatLng(carLat + fwdLat + latLat, carLon + fwdLon + latLon)
}

/**
 * Generates curated demo hazards along the vehicle's forward travel path:
 * - 3 Potholes
 * - 3 Speed Breakers
 * - 2 Road Damage (Cracks)
 * - 2 Near-Misses (Hard Braking)
 */
private fun generateCuratedRoadHazards(
    lat: Double,
    lon: Double,
    headingDeg: Float
): List<CachedHazardEntity> {
    val now = System.currentTimeMillis()

    val cd1 = projectForward(lat, lon, headingDeg, 120.0, 0.0) // Road damage
    val p1 = projectForward(lat, lon, headingDeg, 190.0, 1.2)  // Pothole
    val sb1 = projectForward(lat, lon, headingDeg, 270.0, 0.0) // Speed breaker
    val nm1 = projectForward(lat, lon, headingDeg, 350.0, 0.0) // Slippery / near miss
    val cd2 = projectForward(lat, lon, headingDeg, 430.0, -1.2) // Road damage
    val p2 = projectForward(lat, lon, headingDeg, 510.0, 1.5)  // Pothole
    val sb2 = projectForward(lat, lon, headingDeg, 600.0, 0.0) // Speed breaker

    return listOf(
        CachedHazardEntity(
            hazardId = "demo_damage_1",
            eventType = "ROAD_DAMAGE",
            severity = 0.75,
            confidence = 0.95,
            latitude = cd1.latitude,
            longitude = cd1.longitude,
            gpsUncertaintyM = 2.0f,
            status = "VERIFIED_DEMO",
            source = "SIMULATOR",
            isSimulated = true,
            isDiagnostic = true,
            reportCount = 4,
            deviceCount = 3,
            firstSeenUtcMs = now - 3600_000,
            lastSeenUtcMs = now,
            riskScore = 80,
            riskCategory = "HIGH"
        ),
        CachedHazardEntity(
            hazardId = "demo_pothole_1",
            eventType = "POTHOLE",
            severity = 0.88,
            confidence = 0.94,
            latitude = p1.latitude,
            longitude = p1.longitude,
            gpsUncertaintyM = 2.5f,
            status = "VERIFIED_DEMO",
            source = "SIMULATOR",
            isSimulated = true,
            isDiagnostic = true,
            reportCount = 3,
            deviceCount = 2,
            firstSeenUtcMs = now - 3600_000,
            lastSeenUtcMs = now,
            riskScore = 85,
            riskCategory = "HIGH"
        ),
        CachedHazardEntity(
            hazardId = "demo_speed_breaker_1",
            eventType = "SPEED_BREAKER",
            severity = 0.65,
            confidence = 0.95,
            latitude = sb1.latitude,
            longitude = sb1.longitude,
            gpsUncertaintyM = 1.8f,
            status = "VERIFIED_DEMO",
            source = "SIMULATOR",
            isSimulated = true,
            isDiagnostic = true,
            reportCount = 5,
            deviceCount = 4,
            firstSeenUtcMs = now - 86400_000,
            lastSeenUtcMs = now,
            riskScore = 60,
            riskCategory = "MODERATE"
        ),
        CachedHazardEntity(
            hazardId = "demo_near_miss_1",
            eventType = "NEAR_MISS",
            severity = 0.85,
            confidence = 0.93,
            latitude = nm1.latitude,
            longitude = nm1.longitude,
            gpsUncertaintyM = 2.0f,
            status = "VERIFIED_DEMO",
            source = "SIMULATOR",
            isSimulated = true,
            isDiagnostic = true,
            reportCount = 2,
            deviceCount = 2,
            firstSeenUtcMs = now - 600_000,
            lastSeenUtcMs = now,
            riskScore = 80,
            riskCategory = "HIGH"
        ),
        CachedHazardEntity(
            hazardId = "demo_damage_2",
            eventType = "ROAD_DAMAGE",
            severity = 0.70,
            confidence = 0.90,
            latitude = cd2.latitude,
            longitude = cd2.longitude,
            gpsUncertaintyM = 2.8f,
            status = "VERIFIED_DEMO",
            source = "SIMULATOR",
            isSimulated = true,
            isDiagnostic = true,
            reportCount = 3,
            deviceCount = 2,
            firstSeenUtcMs = now - 14400_000,
            lastSeenUtcMs = now,
            riskScore = 65,
            riskCategory = "MODERATE"
        ),
        CachedHazardEntity(
            hazardId = "demo_pothole_2",
            eventType = "POTHOLE",
            severity = 0.72,
            confidence = 0.91,
            latitude = p2.latitude,
            longitude = p2.longitude,
            gpsUncertaintyM = 3.0f,
            status = "UNVERIFIED_DEMO",
            source = "SIMULATOR",
            isSimulated = true,
            isDiagnostic = true,
            reportCount = 1,
            deviceCount = 1,
            firstSeenUtcMs = now - 1800_000,
            lastSeenUtcMs = now,
            riskScore = 68,
            riskCategory = "MODERATE"
        ),
        CachedHazardEntity(
            hazardId = "demo_speed_breaker_2",
            eventType = "SPEED_BREAKER",
            severity = 0.78,
            confidence = 0.92,
            latitude = sb2.latitude,
            longitude = sb2.longitude,
            gpsUncertaintyM = 2.2f,
            status = "VERIFIED_DEMO",
            source = "SIMULATOR",
            isSimulated = true,
            isDiagnostic = true,
            reportCount = 2,
            deviceCount = 2,
            firstSeenUtcMs = now - 43200_000,
            lastSeenUtcMs = now,
            riskScore = 72,
            riskCategory = "HIGH"
        )
    )
}

/**
 * Calculates a forward corridor polygon (cone / strip) extending from vehicle.
 */
private fun calculateForwardCorridorPolygon(
    carLat: Double,
    carLon: Double,
    headingDeg: Float,
    lookaheadM: Double,
    halfWidthM: Double
): List<LatLng> {
    val cosLat = cos(Math.toRadians(carLat))
    val mPerDegLat = 111132.954
    val mPerDegLon = 111412.84 * cosLat

    val headingRad = Math.toRadians(headingDeg.toDouble())
    val perpRad = headingRad + Math.PI / 2.0

    val leftBaseLon = carLon - (halfWidthM * cos(perpRad)) / mPerDegLon
    val leftBaseLat = carLat - (halfWidthM * sin(perpRad)) / mPerDegLat
    val rightBaseLon = carLon + (halfWidthM * cos(perpRad)) / mPerDegLon
    val rightBaseLat = carLat + (halfWidthM * sin(perpRad)) / mPerDegLat

    val farCenterLon = carLon + (lookaheadM * sin(headingRad)) / mPerDegLon
    val farCenterLat = carLat + (lookaheadM * cos(headingRad)) / mPerDegLat

    val farLeftLon = farCenterLon - (halfWidthM * 1.5 * cos(perpRad)) / mPerDegLon
    val farLeftLat = farCenterLat - (halfWidthM * 1.5 * sin(perpRad)) / mPerDegLat
    val farRightLon = farCenterLon + (halfWidthM * 1.5 * cos(perpRad)) / mPerDegLon
    val farRightLat = farCenterLat + (halfWidthM * 1.5 * sin(perpRad)) / mPerDegLat

    return listOf(
        LatLng(leftBaseLat, leftBaseLon),
        LatLng(farLeftLat, farLeftLon),
        LatLng(farRightLat, farRightLon),
        LatLng(rightBaseLat, rightBaseLon),
        LatLng(leftBaseLat, leftBaseLon)
    )
}

private fun generateCircleCoordinates(lat: Double, lon: Double, radiusM: Double, points: Int = 24): List<LatLng> {
    val cosLat = cos(Math.toRadians(lat))
    val mPerDegLat = 111132.954
    val mPerDegLon = 111412.84 * cosLat
    val result = mutableListOf<LatLng>()
    for (i in 0 until points) {
        val angle = 2.0 * Math.PI * i / points
        val dLat = (radiusM * cos(angle)) / mPerDegLat
        val dLon = (radiusM * sin(angle)) / mPerDegLon
        result.add(LatLng(lat + dLat, lon + dLon))
    }
    if (result.isNotEmpty()) {
        result.add(result.first())
    }
    return result
}

private fun calculateGeodesicDistance(
    lat1: Double, lon1: Double, lat2: Double, lon2: Double
): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    val c = 2 * atan2(sqrt(a), sqrt(max(0.0, 1.0 - a)))
    return 6371000.0 * c
}

/**
 * Queries Android LocationManager directly for the freshest available location fix
 * across GPS, Network, and Passive providers.
 */
@SuppressLint("MissingPermission")
private fun getSystemLastKnownLocation(context: Context): android.location.Location? {
    return try {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        var freshest: android.location.Location? = null
        for (p in providers) {
            if (lm.isProviderEnabled(p)) {
                val loc = lm.getLastKnownLocation(p) ?: continue
                if (freshest == null || loc.time > freshest.time) {
                    freshest = loc
                }
            }
        }
        freshest
    } catch (_: Exception) {
        null
    }
}
