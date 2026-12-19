package com.example.roadintelligence.ui.simulation

import android.graphics.Color as AndroidColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.example.roadintelligence.simulation.SimulatedBrakeState
import com.example.roadintelligence.simulation.VehicleSimulationCoordinator
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.annotations.PolygonOptions
import org.maplibre.android.annotations.PolylineOptions
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import java.util.Locale
import kotlin.math.*

private const val SIM_MAP_STYLE_JSON = """
{
  "version": 8,
  "name": "BuildX Sim Map",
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
      "maxzoom": 19
    }
  ]
}
"""

// Virtual roadway track coordinates
val SIM_ROUTE_WAYPOINTS = listOf(
    LatLng(12.875150, 80.084850),
    LatLng(12.875320, 80.084940),
    LatLng(12.875500, 80.085050),
    LatLng(12.875700, 80.085180),
    LatLng(12.875910, 80.085320),
    LatLng(12.876120, 80.085460),
    LatLng(12.876350, 80.085600),
    LatLng(12.876580, 80.085750),
    LatLng(12.876800, 80.085900),
    LatLng(12.877020, 80.086050)
)

enum class SimulationScenario {
    POTHOLE_EMERGENCY,
    SUDDEN_BRAKING,
    NORMAL_DRIVING
}

enum class CameraFollowMode(val label: String) {
    AUTO_FIT("AUTO-FIT"),
    FOLLOW_CAR_A("CAR A"),
    FOLLOW_CAR_B("CAR B"),
    FULL_ROUTE("ROUTE")
}

enum class CollisionRiskLevel(val label: String, val color: Color, val hexInt: Int) {
    NORMAL("NORMAL", Color(0xFF10B981), AndroidColor.argb(255, 16, 185, 129)),
    CAUTION("CAUTION", Color(0xFFF59E0B), AndroidColor.argb(255, 245, 158, 11)),
    HIGH_RISK("HIGH RISK", Color(0xFFEF4444), AndroidColor.argb(255, 239, 68, 68)),
    CRITICAL("CRITICAL", Color(0xFFDC2626), AndroidColor.argb(255, 220, 38, 38))
}

@Composable
fun SimulationScreen(
    initialVehicleRole: String = "CAR_A",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var activeRole by remember { mutableStateOf(initialVehicleRole.uppercase()) } // CAR_A or CAR_B
    var selectedScenario by remember { mutableStateOf(SimulationScenario.POTHOLE_EMERGENCY) }
    var isSimPlaying by remember { mutableStateOf(true) }
    var hasResponseOccurred by remember { mutableStateOf(false) }
    var riskAvertedState by remember { mutableStateOf(false) }
    var cameraMode by remember { mutableStateOf(CameraFollowMode.AUTO_FIT) }
    var showLegend by remember { mutableStateOf(false) }
    var showTimeline by remember { mutableStateOf(true) }

    // Dynamic Simulation Event Timeline
    val simTimeline = remember { mutableStateListOf<String>() }

    fun recordTimelineEvent(msg: String) {
        if (!simTimeline.contains(msg)) {
            simTimeline.add(0, msg)
            if (simTimeline.size > 20) simTimeline.removeLast()
        }
    }

    // Car A State (Lead vehicle)
    var carALat by remember { mutableDoubleStateOf(12.875700) }
    var carALon by remember { mutableDoubleStateOf(80.085180) }
    var carASpeedKmh by remember { mutableFloatStateOf(45.0f) }
    var carAHeading by remember { mutableFloatStateOf(28.5f) }
    var carAAccel by remember { mutableFloatStateOf(0.0f) }
    var carABrakeState by remember { mutableStateOf("CRUISING") }
    var carAV2vSent by remember { mutableIntStateOf(0) }

    // Car B State (Approaching vehicle)
    var carBLat by remember { mutableDoubleStateOf(12.875320) }
    var carBLon by remember { mutableDoubleStateOf(80.084940) }
    var carBSpeedKmh by remember { mutableFloatStateOf(52.0f) }
    var carBHeading by remember { mutableFloatStateOf(28.5f) }
    var carBAccel by remember { mutableFloatStateOf(0.0f) }
    var carBBrakeState by remember { mutableStateOf("CRUISING") }
    var carBV2vReceived by remember { mutableIntStateOf(0) }

    // Hazard State
    var hazardLat by remember { mutableDoubleStateOf(12.876120) }
    var hazardLon by remember { mutableDoubleStateOf(80.085460) }
    var hazardDetectedByA by remember { mutableStateOf(false) }

    // Collision Risk Metrics
    var distanceGapM by remember { mutableDoubleStateOf(45.0) }
    var relativeSpeedKmh by remember { mutableFloatStateOf(7.0f) }
    var closingSpeedKmh by remember { mutableFloatStateOf(7.0f) }
    var ttcSeconds by remember { mutableStateOf<Double?>(23.1) }
    var currentRiskLevel by remember { mutableStateOf(CollisionRiskLevel.NORMAL) }

    var comparisonPanelVisible by remember { mutableStateOf(false) }

    var mapLibreMapInstance by remember { mutableStateOf<MapLibreMap?>(null) }
    var isMapStyleReady by remember { mutableStateOf(false) }

    // Initial timeline record
    LaunchedEffect(Unit) {
        recordTimelineEvent("[00:00.0] Shared session active on Crescent Campus roadway corridor")
    }

    // Simulation Physics & Kinematics Loop (10 Hz)
    LaunchedEffect(isSimPlaying, selectedScenario, hasResponseOccurred) {
        if (!isSimPlaying) return@LaunchedEffect

        var simTick = 0
        while (isSimPlaying) {
            delay(100)
            simTick++

            val headingRad = Math.toRadians(28.5)
            val cosH = cos(headingRad)
            val sinH = sin(headingRad)
            val mPerDegLat = 111139.0
            val mPerDegLon = 111139.0 * cos(Math.toRadians(12.875))

            // Step 1: Scenario Progression
            if (simTick > 25 && !hazardDetectedByA) {
                hazardDetectedByA = true
                carABrakeState = "EMERGENCY"
                carAAccel = -6.5f
                carAV2vSent++
                carBV2vReceived++
                recordTimelineEvent("[T=2.5s] Car A detected severe POTHOLE ahead (35m)")
                recordTimelineEvent("[T=2.6s] Car A emergency braking engaged (-6.5 m/s²)")
                recordTimelineEvent("[T=2.7s] V2V hazard alert broadcast transmitted by Car A")
                recordTimelineEvent("[T=2.8s] Phone B received V2V hazard alert & persisted to DB")
            }

            // Step 2: Car A decelerates upon hazard detection
            if (hazardDetectedByA) {
                carASpeedKmh = max(0.0f, carASpeedKmh + (carAAccel * 0.1f * 3.6f))
                if (carASpeedKmh <= 0.5f) {
                    carABrakeState = "STATIONARY"
                    carAAccel = 0.0f
                }
            }

            // Step 3: Car B reaction
            if (hasResponseOccurred) {
                carBBrakeState = "BRAKING"
                carBAccel = -5.5f
                carBSpeedKmh = max(0.0f, carBSpeedKmh + (carBAccel * 0.1f * 3.6f))
                if (carBSpeedKmh <= 0.5f) {
                    carBBrakeState = "STATIONARY"
                    carBAccel = 0.0f
                }
            }

            // Advance coordinates based on speed
            val distStepA = (carASpeedKmh / 3.6) * 0.1
            carALat += (distStepA * cosH) / mPerDegLat
            carALon += (distStepA * sinH) / mPerDegLon

            val distStepB = (carBSpeedKmh / 3.6) * 0.1
            carBLat += (distStepB * cosH) / mPerDegLat
            carBLon += (distStepB * sinH) / mPerDegLon

            // Step 4: Deterministic Collision-Risk Estimation
            val dLat = Math.toRadians(carALat - carBLat)
            val dLon = Math.toRadians(carALon - carBLon)
            val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(carBLat)) * cos(Math.toRadians(carALat)) * sin(dLon / 2).pow(2)
            val c = 2 * atan2(sqrt(a), sqrt(max(0.0, 1.0 - a)))
            distanceGapM = max(1.0, 6371000.0 * c)

            val vAMps = carASpeedKmh / 3.6f
            val vBMps = carBSpeedKmh / 3.6f
            val relMps = vBMps - vAMps
            relativeSpeedKmh = relMps * 3.6f
            val closingMps = max(0.0f, relMps)
            closingSpeedKmh = closingMps * 3.6f

            if (closingMps > 0.4f) {
                val ttc = distanceGapM / closingMps
                ttcSeconds = round(ttc * 10.0) / 10.0
            } else {
                ttcSeconds = null
            }

            // Evaluate Risk Levels
            val ttcVal = ttcSeconds
            val prevRisk = currentRiskLevel
            if (distanceGapM < 12.0 && vBMps > 4.0) {
                currentRiskLevel = CollisionRiskLevel.CRITICAL
            } else if (ttcVal != null && ttcVal < 2.5) {
                currentRiskLevel = CollisionRiskLevel.CRITICAL
            } else if (ttcVal != null && ttcVal < 4.5) {
                currentRiskLevel = CollisionRiskLevel.HIGH_RISK
            } else if (ttcVal != null && ttcVal < 6.5 || closingSpeedKmh > 15.0f) {
                currentRiskLevel = CollisionRiskLevel.CAUTION
            } else {
                currentRiskLevel = CollisionRiskLevel.NORMAL
            }

            if (currentRiskLevel != prevRisk) {
                recordTimelineEvent("[T=${String.format(Locale.US, "%.1f", simTick*0.1)}s] Collision risk transitioned to ${currentRiskLevel.label} (Gap: ${String.format(Locale.US, "%.1f", distanceGapM)}m, TTC: ${ttcSeconds ?: 0.0}s)")
            }

            // Trigger safe automated response in Scenario B
            if (selectedScenario == SimulationScenario.POTHOLE_EMERGENCY && hazardDetectedByA && !hasResponseOccurred && simTick > 35) {
                hasResponseOccurred = true
                recordTimelineEvent("[T=3.5s] Car B driver alerted by BuildX! Applied simulated braking (-5.5 m/s²)")
            }

            // Step 5: Check Risk Averted Condition
            if (hasResponseOccurred && carASpeedKmh <= 1.0f && carBSpeedKmh <= 10.0f && distanceGapM > 25.0) {
                if (!riskAvertedState) {
                    riskAvertedState = true
                    recordTimelineEvent("[T=${String.format(Locale.US, "%.1f", simTick*0.1)}s] RISK AVERTED — Safe vehicle separation restored (Gap: ${String.format(Locale.US, "%.1f", distanceGapM)}m)")
                }
            }

            // Update Map Visuals
            if (isMapStyleReady && mapLibreMapInstance != null) {
                updateMapVisuals(
                    map = mapLibreMapInstance,
                    carALatLng = LatLng(carALat, carALon),
                    carBLatLng = LatLng(carBLat, carBLon),
                    hazardLatLng = LatLng(hazardLat, hazardLon),
                    hazardDetected = hazardDetectedByA,
                    riskLevel = currentRiskLevel,
                    distanceGap = distanceGapM,
                    closingSpeed = closingSpeedKmh,
                    ttc = ttcSeconds,
                    cameraMode = cameraMode
                )
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color(0xFF0F172A)
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // 1. Mandatory Persistent Banner: SIMULATION MODE — DEMONSTRATION ONLY
            Surface(
                color = Color(0xFFB45309), // Amber / Dark Orange
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Sim Mode",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "SIMULATION MODE — DEMO ONLY",
                            maxLines = 1,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.5.sp,
                                fontSize = 10.sp,
                                color = Color.White
                            )
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Role Chip (CAR_A vs CAR_B)
                    Surface(
                        color = if (activeRole == "CAR_A") Color(0xFF059669) else Color(0xFF2563EB),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = if (activeRole == "CAR_A") "PHONE A: CAR A (LEAD)" else "PHONE B: CAR B (APPROACHING)",
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                fontSize = 10.sp
                            )
                        )
                    }
                }
            }

            // 2. MapLibre Virtual Simulation Map
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.0f)
            ) {
                AndroidView(
                    factory = { ctx ->
                        MapLibre.getInstance(ctx)
                        MapView(ctx).apply {
                            onCreate(null)
                            getMapAsync { map ->
                                mapLibreMapInstance = map
                                map.setStyle(Style.Builder().fromJson(SIM_MAP_STYLE_JSON)) { _ ->
                                    isMapStyleReady = true
                                    map.uiSettings.isLogoEnabled = false
                                    map.uiSettings.isAttributionEnabled = true
                                    map.uiSettings.isRotateGesturesEnabled = true
                                    map.uiSettings.isTiltGesturesEnabled = true

                                    // Initial camera center
                                    map.cameraPosition = CameraPosition.Builder()
                                        .target(LatLng(12.875600, 80.085150))
                                        .zoom(17.8)
                                        .bearing(28.5)
                                        .build()

                                    updateMapVisuals(
                                        map = map,
                                        carALatLng = LatLng(carALat, carALon),
                                        carBLatLng = LatLng(carBLat, carBLon),
                                        hazardLatLng = LatLng(hazardLat, hazardLon),
                                        hazardDetected = hazardDetectedByA,
                                        riskLevel = currentRiskLevel,
                                        distanceGap = distanceGapM,
                                        closingSpeed = closingSpeedKmh,
                                        ttc = ttcSeconds,
                                        cameraMode = cameraMode
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // Top Floating Camera Mode Selector
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CameraFollowMode.entries.forEach { mode ->
                        Surface(
                            color = if (cameraMode == mode) Color(0xFF2563EB) else Color(0xCC0F172A),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.clickable { cameraMode = mode }
                        ) {
                            Text(
                                text = mode.label,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Legend Toggle
                    Surface(
                        color = if (showLegend) Color(0xFFD97706) else Color(0xCC0F172A),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.clickable { showLegend = !showLegend }
                    ) {
                        Text(
                            text = "LEGEND",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }

                // Collapsible Legend Overlay
                if (showLegend) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xEE090D16)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(top = 42.dp, start = 8.dp)
                            .width(220.dp)
                            .border(1.dp, Color(0xFF334155), RoundedCornerShape(8.dp))
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("MAP SYMBOL LEGEND", fontSize = 10.sp, fontWeight = FontWeight.Black, color = Color(0xFF38BDF8))
                            Text("🚗 Car A (Lead, Blue): Spots hazards", fontSize = 9.sp, color = Color.White)
                            Text("🚙 Car B (Approaching, Purple): Evaluates risk", fontSize = 9.sp, color = Color.White)
                            Text("⚠️ Pothole (Black/Amber): Road hazard", fontSize = 9.sp, color = Color.Yellow)
                            Text("🛡️ Forward Corridor: 100m lookahead zone", fontSize = 9.sp, color = Color(0xFF38BDF8))
                            Text("🟢 Green Line: Safe separation (>40m)", fontSize = 9.sp, color = Color(0xFF34D399))
                            Text("🔴 Red Line: Critical conflict zone", fontSize = 9.sp, color = Color(0xFFF87171))
                        }
                    }
                }

                // Conflict Risk Badge (Top End)
                Surface(
                    color = currentRiskLevel.color.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = currentRiskLevel.label,
                            fontWeight = FontWeight.Black,
                            fontSize = 10.sp,
                            color = Color.White
                        )
                    }
                }

                // Dynamic Collision Risk Warning Banner (Targeted to Car B)
                if ((activeRole == "CAR_B" || activeRole == "BOTH") &&
                    (currentRiskLevel == CollisionRiskLevel.HIGH_RISK || currentRiskLevel == CollisionRiskLevel.CRITICAL) &&
                    !riskAvertedState
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 46.dp)
                            .padding(horizontal = 10.dp)
                    ) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFDC2626).copy(alpha = 0.95f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(2.dp, Color.White, RoundedCornerShape(12.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Dangerous, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "COLLISION RISK AHEAD",
                                        fontWeight = FontWeight.Black,
                                        fontSize = 14.sp,
                                        color = Color.White
                                    )
                                }
                                Text(
                                    text = "Vehicle ahead braking suddenly",
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.9f)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceAround
                                ) {
                                    Text(
                                        text = String.format(Locale.US, "Gap: %.1f m", distanceGapM),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = Color.Yellow
                                    )
                                    Text(
                                        text = String.format(Locale.US, "Closing: %.1f km/h", closingSpeedKmh),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = Color.Yellow
                                    )
                                    Text(
                                        text = String.format(Locale.US, "TTC: %.1f s", ttcSeconds ?: 0.0),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = Color.Yellow
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "RECOMMENDATION: BRAKE AND INCREASE FOLLOWING DISTANCE",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 10.sp,
                                    color = Color.White,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                // Risk Averted Banner
                if (riskAvertedState) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 46.dp)
                            .padding(horizontal = 10.dp)
                    ) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF059669).copy(alpha = 0.95f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(2.dp, Color(0xFF34D399), RoundedCornerShape(12.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "RISK AVERTED — SAFE SEPARATION RESTORED",
                                        fontWeight = FontWeight.Black,
                                        fontSize = 12.sp,
                                        color = Color.White
                                    )
                                    Text(
                                        text = String.format(Locale.US, "Car B braked safely. Final gap: %.1f m. Safe separation maintained.", distanceGapM),
                                        fontSize = 10.sp,
                                        color = Color.White.copy(alpha = 0.9f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Telemetry HUD and Multi-Car Dashboard
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1E293B))
                    .padding(8.dp)
            ) {
                // Top Telemetry Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "COLLISION RISK ESTIMATION",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.LightGray
                        ),
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )

                    // Toggle Role button
                    TextButton(
                        onClick = {
                            activeRole = if (activeRole == "CAR_A") "CAR_B" else "CAR_A"
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.height(24.dp)
                    ) {
                        Text(
                            text = "Switch (${activeRole})",
                            fontSize = 9.sp,
                            color = Color(0xFF38BDF8)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Telemetry Metric Cards
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SimMetricBox(
                        title = "INTER-VEHICLE GAP",
                        value = String.format(Locale.US, "%.1f m", distanceGapM),
                        highlightColor = if (distanceGapM < 15.0) Color(0xFFEF4444) else Color(0xFF10B981),
                        modifier = Modifier.weight(1f)
                    )
                    SimMetricBox(
                        title = "CLOSING SPEED",
                        value = String.format(Locale.US, "%.1f km/h", closingSpeedKmh),
                        highlightColor = if (closingSpeedKmh > 20.0f) Color(0xFFF59E0B) else Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    SimMetricBox(
                        title = "ESTIMATED TTC",
                        value = if (ttcSeconds != null) String.format(Locale.US, "%.1f s", ttcSeconds) else "SAFE / N/A",
                        highlightColor = if (ttcSeconds != null && ttcSeconds!! < 3.0) Color(0xFFDC2626) else Color(0xFF38BDF8),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Vehicle A vs Vehicle B telemetry rows
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Car A Panel
                    VehicleStatusCard(
                        roleTitle = "CAR A (LEAD VEHICLE)",
                        speedKmh = carASpeedKmh,
                        headingDeg = carAHeading,
                        accelMps2 = carAAccel,
                        brakeState = carABrakeState,
                        isCurrentPhone = (activeRole == "CAR_A"),
                        themeColor = Color(0xFF059669),
                        modifier = Modifier.weight(1f)
                    )

                    // Car B Panel
                    VehicleStatusCard(
                        roleTitle = "CAR B (APPROACHING)",
                        speedKmh = carBSpeedKmh,
                        headingDeg = carBHeading,
                        accelMps2 = carBAccel,
                        brakeState = carBBrakeState,
                        isCurrentPhone = (activeRole == "CAR_B"),
                        themeColor = Color(0xFF2563EB),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Scenario Controls & Prevention Demonstration
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = {
                            hasResponseOccurred = false
                            riskAvertedState = false
                            hazardDetectedByA = false
                            carASpeedKmh = 45.0f
                            carBSpeedKmh = 52.0f
                            carALat = 12.875700
                            carALon = 80.085180
                            carBLat = 12.875320
                            carBLon = 80.084940
                            isSimPlaying = true
                            recordTimelineEvent("[RESET] Scenario A selected (Baseline without V2V response)")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF475569)),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f).height(34.dp)
                    ) {
                        Text("Scenario A (No Resp)", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = {
                            hasResponseOccurred = true
                            riskAvertedState = false
                            hazardDetectedByA = true
                            carASpeedKmh = 25.0f
                            carBSpeedKmh = 48.0f
                            carABrakeState = "EMERGENCY"
                            carAAccel = -6.0f
                            carBBrakeState = "BRAKING"
                            carBAccel = -5.5f
                            isSimPlaying = true
                            recordTimelineEvent("[RESET] Scenario B selected (BuildX V2V Collision Avoidance)")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        modifier = Modifier.weight(1f).height(34.dp)
                    ) {
                        Text("Scenario B (BuildX Avert)", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }

                    IconButton(
                        onClick = { isSimPlaying = !isSimPlaying },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = if (isSimPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = Color.White
                        )
                    }

                    IconButton(
                        onClick = { showTimeline = !showTimeline },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ListAlt,
                            contentDescription = "Timeline",
                            tint = if (showTimeline) Color(0xFF38BDF8) else Color.Gray
                        )
                    }
                }

                // Dynamic Simulation Event Timeline Panel
                if (showTimeline && simTimeline.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        color = Color(0xFF090D16),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 70.dp)
                            .border(1.dp, Color(0xFF334155), RoundedCornerShape(6.dp))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            simTimeline.take(5).forEach { ev ->
                                Text(
                                    text = ev,
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (ev.contains("AVERTED") || ev.contains("restored")) Color(0xFF34D399)
                                           else if (ev.contains("POTHOLE") || ev.contains("braking") || ev.contains("risk")) Color(0xFFFCD34D)
                                           else Color.LightGray
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SimMetricBox(
    title: String,
    value: String,
    highlightColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = title, fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color.Gray, maxLines = 1)
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = value, fontSize = 12.sp, fontWeight = FontWeight.Black, color = highlightColor, maxLines = 1)
        }
    }
}

@Composable
private fun VehicleStatusCard(
    roleTitle: String,
    speedKmh: Float,
    headingDeg: Float,
    accelMps2: Float,
    brakeState: String,
    isCurrentPhone: Boolean,
    themeColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier.border(
            width = if (isCurrentPhone) 1.5.dp else 0.5.dp,
            color = if (isCurrentPhone) themeColor else Color(0xFF334155),
            shape = RoundedCornerShape(8.dp)
        )
    ) {
        Column(modifier = Modifier.padding(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = roleTitle,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Black,
                    color = themeColor,
                    maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isCurrentPhone) {
                    Surface(
                        color = Color(0xFF854D0E),
                        shape = RoundedCornerShape(3.dp)
                    ) {
                        Text(
                            text = "YOU",
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Black,
                            color = Color(0xFFFEF08A),
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = String.format(Locale.US, "%.1f km/h", speedKmh), fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color.White)
                Text(text = String.format(Locale.US, "%.0f°", headingDeg), fontSize = 10.sp, color = Color.LightGray)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = String.format(Locale.US, "Accel: %+.1f m/s²", accelMps2), fontSize = 9.sp, color = if (accelMps2 < 0f) Color(0xFFEF4444) else Color.LightGray)
                Text(text = brakeState, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = if (brakeState == "EMERGENCY") Color(0xFFEF4444) else Color.White)
            }
        }
    }
}

fun updateMapVisuals(
    map: MapLibreMap?,
    carALatLng: LatLng,
    carBLatLng: LatLng,
    hazardLatLng: LatLng,
    hazardDetected: Boolean,
    riskLevel: CollisionRiskLevel,
    distanceGap: Double,
    closingSpeed: Float = 0.0f,
    ttc: Double? = null,
    cameraMode: CameraFollowMode = CameraFollowMode.AUTO_FIT
) {
    if (map == null) return
    try {
        map.clear()

        // 1. Draw Virtual Road Asphalt Base
        map.addPolyline(
            PolylineOptions()
                .addAll(SIM_ROUTE_WAYPOINTS)
                .color(AndroidColor.argb(255, 30, 41, 59)) // Dark Slate Asphalt Road
                .width(26f)
        )

        // 2. Draw Center Lane Divider
        map.addPolyline(
            PolylineOptions()
                .addAll(SIM_ROUTE_WAYPOINTS)
                .color(AndroidColor.argb(255, 252, 211, 77)) // Yellow Lane Markings
                .width(3f)
        )

        // 3. Draw Forward Lookahead Corridor Polygon for Car A & Car B
        val headingRad = Math.toRadians(28.5)
        val cosH = cos(headingRad)
        val sinH = sin(headingRad)
        val mLat = 111139.0
        val mLon = 111139.0 * cos(Math.toRadians(carALatLng.latitude))
        val halfW = 12.0 / mLon // 12m corridor half-width
        val lookahead = 70.0 / mLat // 70m lookahead distance

        val corridorPoly = PolygonOptions()
            .add(LatLng(carALatLng.latitude, carALatLng.longitude - halfW))
            .add(LatLng(carALatLng.latitude + lookahead * cosH, carALatLng.longitude + lookahead * sinH - halfW))
            .add(LatLng(carALatLng.latitude + lookahead * cosH, carALatLng.longitude + lookahead * sinH + halfW))
            .add(LatLng(carALatLng.latitude, carALatLng.longitude + halfW))
            .fillColor(AndroidColor.argb(40, 56, 189, 248)) // Cyan semi-transparent corridor
            .strokeColor(AndroidColor.argb(120, 56, 189, 248))

        map.addPolygon(corridorPoly)

        // 4. Inter-Vehicle Gap Line connecting Car B to Car A
        val connectorWidth = when (riskLevel) {
            CollisionRiskLevel.CRITICAL -> 10f
            CollisionRiskLevel.HIGH_RISK -> 8f
            CollisionRiskLevel.CAUTION -> 6f
            else -> 4f
        }
        map.addPolyline(
            PolylineOptions()
                .add(carBLatLng, carALatLng)
                .color(riskLevel.hexInt)
                .width(connectorWidth)
        )

        // 5. Simulated Hazard Marker
        map.addMarker(
            MarkerOptions()
                .position(hazardLatLng)
                .title("⚠️ POTHOLE HAZARD")
                .snippet(if (hazardDetected) "DETECTED BY CAR A — V2V ALERT BROADCAST" else "AHEAD IN FORWARD CORRIDOR")
        )

        // 6. Car A Marker (Lead Vehicle)
        map.addMarker(
            MarkerOptions()
                .position(carALatLng)
                .title("🚗 CAR A (LEAD VEHICLE — BLUE)")
                .snippet("Heading 29° | Spots hazards & initiates V2V broadcast")
        )

        // 7. Car B Marker (Approaching Vehicle)
        val ttcStr = if (ttc != null) String.format(Locale.US, "%.1fs", ttc) else "SAFE"
        map.addMarker(
            MarkerOptions()
                .position(carBLatLng)
                .title("🚙 CAR B (APPROACHING — PURPLE)")
                .snippet("Gap: ${String.format(Locale.US, "%.1fm", distanceGap)} | Close: ${String.format(Locale.US, "%.1fkm/h", closingSpeed)} | TTC: $ttcStr")
        )

        // Dynamic Camera Handling
        when (cameraMode) {
            CameraFollowMode.AUTO_FIT -> {
                val bounds = LatLngBounds.Builder()
                    .include(carALatLng)
                    .include(carBLatLng)
                    .include(hazardLatLng)
                    .build()
                map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 80), 250)
            }
            CameraFollowMode.FOLLOW_CAR_A -> {
                map.animateCamera(CameraUpdateFactory.newLatLng(carALatLng), 200)
            }
            CameraFollowMode.FOLLOW_CAR_B -> {
                map.animateCamera(CameraUpdateFactory.newLatLng(carBLatLng), 200)
            }
            CameraFollowMode.FULL_ROUTE -> {
                val routeBounds = LatLngBounds.Builder()
                    .include(SIM_ROUTE_WAYPOINTS.first())
                    .include(SIM_ROUTE_WAYPOINTS.last())
                    .build()
                map.animateCamera(CameraUpdateFactory.newLatLngBounds(routeBounds, 60), 300)
            }
        }
    } catch (_: Exception) {
        // Concurrency guard
    }
}
