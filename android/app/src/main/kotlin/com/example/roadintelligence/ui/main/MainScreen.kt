package com.example.roadintelligence.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.roadintelligence.model.SessionState
import com.example.roadintelligence.ui.camera.CameraScreen
import com.example.roadintelligence.ui.dashboard.DashboardScreen
import com.example.roadintelligence.ui.events.EventsScreen
import com.example.roadintelligence.ui.settings.SettingsScreen
import com.example.roadintelligence.ui.telemetry.TelemetryScreen
import com.example.roadintelligence.ui.map.MapScreen
import com.example.roadintelligence.ui.components.AheadWarningBanner
import com.example.roadintelligence.ahead.AheadHazardEngine
import com.example.roadintelligence.data.local.CachedHazardEntity
import androidx.compose.runtime.mutableStateOf
import java.util.Locale

enum class AutomotiveNavTab(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    DASHBOARD("Dash", Icons.Default.Dashboard),
    MAP("Map", Icons.Default.Map),
    SIMULATION("Sim", Icons.Default.DirectionsCar),
    V2V("V2V", Icons.Default.WifiTethering),
    CAMERA("Camera", Icons.Default.Videocam),
    TELEMETRY("Telem", Icons.Default.Speed),
    EVENTS("Events", Icons.Default.Warning),
    SETTINGS("Config", Icons.Default.Settings)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    viewModel: MainScreenViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clockSynchronizer = remember { com.example.roadintelligence.sync.ClockSynchronizer() }
    val locationTracker = remember { com.example.roadintelligence.location.LocationTracker(context, clockSynchronizer) }
    val motionSensorTracker = remember { com.example.roadintelligence.sensor.MotionSensorTracker(context, clockSynchronizer) }
    val orientationTracker = remember { com.example.roadintelligence.sensor.OrientationTracker(context, clockSynchronizer) }
    val cameraManager = remember { com.example.roadintelligence.camera.CameraManager(context) }
    val database = remember { com.example.roadintelligence.data.local.RoadDatabase(context) }
    val v2vBleManager = remember { com.example.roadintelligence.v2v.V2vBleManager(context, database = database) }
    val v2vState by v2vBleManager.uiState.collectAsStateWithLifecycle()
    val isSimulationActive by com.example.roadintelligence.simulation.VehicleSimulationCoordinator.isSimulationActive.collectAsStateWithLifecycle()
    val simulatedVehicle by com.example.roadintelligence.simulation.VehicleSimulationCoordinator.simulatedVehicle.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(AutomotiveNavTab.DASHBOARD.ordinal) }

    val requestedNavTab by com.example.roadintelligence.ActiveAppNavigation.requestedTab.collectAsStateWithLifecycle()
    val requestedRole by com.example.roadintelligence.ActiveAppNavigation.requestedRole.collectAsStateWithLifecycle()

    LaunchedEffect(requestedNavTab) {
        requestedNavTab?.let { tabStr ->
            when (tabStr.uppercase()) {
                "SIM", "SIMULATION" -> selectedTab = AutomotiveNavTab.SIMULATION.ordinal
                "MAP" -> selectedTab = AutomotiveNavTab.MAP.ordinal
                "DASH", "DASHBOARD" -> selectedTab = AutomotiveNavTab.DASHBOARD.ordinal
                "V2V" -> selectedTab = AutomotiveNavTab.V2V.ordinal
                "CAMERA" -> selectedTab = AutomotiveNavTab.CAMERA.ordinal
                "TELEMETRY", "TELEM" -> selectedTab = AutomotiveNavTab.TELEMETRY.ordinal
                "EVENTS" -> selectedTab = AutomotiveNavTab.EVENTS.ordinal
                "SETTINGS", "CONFIG" -> selectedTab = AutomotiveNavTab.SETTINGS.ordinal
            }
        }
    }

    // Stage 1.8: Ahead-of-Vehicle Hazard Engine & Local Cache
    val aheadEngine = remember { AheadHazardEngine(database = database) }
    val aheadAlerts by aheadEngine.activeAlerts.collectAsStateWithLifecycle()
    val primaryAheadAlert by aheadEngine.primaryAlert.collectAsStateWithLifecycle()
    var cachedHazards by remember { mutableStateOf<List<CachedHazardEntity>>(emptyList()) }

    // Pre-seed sample road hazards if local database cache is empty
    LaunchedEffect(database) {
        val existing = database.getAllCachedHazards()
        if (existing.isEmpty()) {
            val sampleHazards = listOf(
                CachedHazardEntity(
                    hazardId = "pothole-sample-1",
                    eventType = "pothole",
                    latitude = 12.9738,
                    longitude = 77.6070,
                    status = "VERIFIED",
                    riskScore = 88,
                    riskCategory = "CRITICAL",
                    confidence = 0.94,
                    severity = 0.85,
                    gpsUncertaintyM = 3.5f,
                    reportCount = 4,
                    deviceCount = 3,
                    source = "CAMERA_AI"
                ),
                CachedHazardEntity(
                    hazardId = "speedhump-sample-2",
                    eventType = "speed_breaker",
                    latitude = 12.9752,
                    longitude = 77.6105,
                    status = "VERIFIED",
                    riskScore = 65,
                    riskCategory = "MODERATE",
                    confidence = 0.91,
                    severity = 0.60,
                    gpsUncertaintyM = 4.0f,
                    reportCount = 6,
                    deviceCount = 4,
                    source = "CAMERA_AI"
                ),
                CachedHazardEntity(
                    hazardId = "crack-sample-3",
                    eventType = "road_damage",
                    latitude = 12.9725,
                    longitude = 77.6040,
                    status = "UNVERIFIED",
                    riskScore = 52,
                    riskCategory = "MODERATE",
                    confidence = 0.78,
                    severity = 0.50,
                    gpsUncertaintyM = 5.0f,
                    reportCount = 2,
                    deviceCount = 1,
                    source = "CAMERA_AI"
                ),
                CachedHazardEntity(
                    hazardId = "accident-sample-4",
                    eventType = "accident",
                    latitude = 12.9770,
                    longitude = 77.6130,
                    status = "VERIFIED",
                    riskScore = 95,
                    riskCategory = "CRITICAL",
                    confidence = 0.98,
                    severity = 0.95,
                    gpsUncertaintyM = 2.0f,
                    reportCount = 5,
                    deviceCount = 4,
                    source = "EXTERNAL_VERIFIED"
                )
            )
            database.upsertCachedHazards(sampleHazards)
            cachedHazards = sampleHazards
        } else {
            cachedHazards = existing
        }
    }

    // Evaluate ahead hazards on vehicle kinematics updates
    val vehicleHeading = uiState.telemetry.deviceHeadingDegrees ?: uiState.telemetry.bearingDegrees ?: 0.0f
    val vehicleSpeedMps = (uiState.telemetry.speedKmh ?: 0.0f) / 3.6f
    LaunchedEffect(uiState.telemetry.latitude, uiState.telemetry.longitude, vehicleHeading, vehicleSpeedMps) {
        aheadEngine.evaluate(
            vehicleLat = uiState.telemetry.latitude,
            vehicleLon = uiState.telemetry.longitude,
            vehicleHeadingDeg = vehicleHeading,
            speedMps = vehicleSpeedMps,
            gpsAccuracyM = uiState.telemetry.accuracyMeters ?: 5.0f
        )
    }

    // Sync simulation state with ViewModel
    LaunchedEffect(isSimulationActive, simulatedVehicle) {
        viewModel.updateSimulationState(isSimulationActive, simulatedVehicle)
    }

    // Update local telemetry coordinates in V2V manager for receiver relevance calculations
    LaunchedEffect(uiState.telemetry.latitude, uiState.telemetry.longitude, uiState.telemetry.accuracyMeters) {
        v2vBleManager.updateReceiverLocation(
            lat = uiState.telemetry.latitude,
            lon = uiState.telemetry.longitude,
            accuracyM = uiState.telemetry.accuracyMeters
        )
    }

    // Connect local event persistence to automatic V2V transmission queue
    LaunchedEffect(v2vBleManager) {
        viewModel.onEventPersistedForV2v = { entity ->
            val v2vMsg = com.example.roadintelligence.v2v.V2vMessage(
                senderDeviceId = v2vBleManager.localDeviceId,
                eventId = entity.clientEventId,
                eventType = entity.eventType,
                latitude = entity.latitude,
                longitude = entity.longitude,
                gpsAccuracyM = entity.gpsAccuracyM,
                speedMps = (uiState.telemetry.speedKmh ?: 0.0f) / 3.6f,
                courseOverGroundDeg = uiState.telemetry.courseOverGroundDegrees,
                deviceHeadingDeg = uiState.telemetry.deviceHeadingDegrees,
                severity = entity.severity,
                confidence = entity.confidence,
                createdAtUtc = entity.timestampUtcMs,
                messageType = com.example.roadintelligence.v2v.V2vMessageType.HAZARD_ALERT.name
            )
            v2vBleManager.enqueueOutgoingHazard(v2vMsg)
        }
    }

    // Sync camera manager sampling rate with settings
    LaunchedEffect(uiState.settings.samplingFps) {
        cameraManager.frameSampler.targetFps = uiState.settings.samplingFps
    }

    // Start location and compass tracking whenever permission is granted (active for map & navigation)
    // Constraint: Real and simulated sensor sources must never run simultaneously!
    LaunchedEffect(uiState.hasLocationPermission, isSimulationActive) {
        if (uiState.hasLocationPermission && !isSimulationActive) {
            locationTracker.startTracking { loc ->
                clockSynchronizer.calibrateWithGps(loc.timestampUtcMs, loc.elapsedRealtimeNs)
                viewModel.updateGpsLocation(loc)
            }
            orientationTracker.startListening { orientation ->
                viewModel.updateDeviceOrientation(orientation)
            }
        } else if (isSimulationActive) {
            locationTracker.stopTracking()
            orientationTracker.stopListening()
        }
    }

    // Motion sensor (shock / accelerometer) active during driving session
    LaunchedEffect(uiState.sessionState, isSimulationActive) {
        if (uiState.sessionState == SessionState.ACTIVE && !isSimulationActive) {
            motionSensorTracker.startListening { motion ->
                viewModel.updateMotionSensor(motion)
            }
        } else {
            motionSensorTracker.stopListening()
        }
    }

    // Bridge VehicleSimulationCoordinator to active UI pipeline
    androidx.compose.runtime.DisposableEffect(Unit) {
        com.example.roadintelligence.simulation.VehicleSimulationCoordinator.attachUi(
            onLocation = { simLoc ->
                locationTracker.processAndroidLocation(simLoc) { filtered ->
                    viewModel.updateGpsLocation(filtered)
                }
            },
            onMotion = { simMotion ->
                viewModel.updateMotionSensor(simMotion)
            },
            onOrientation = { simOrientation ->
                viewModel.updateDeviceOrientation(simOrientation)
            },
            onHazard = { eventType, severity, confidence, eventId, expired, lat, lon ->
                viewModel.logDiagnosticEvent(
                    eventType = eventType,
                    severity = severity,
                    confidence = confidence,
                    customEventId = eventId,
                    isExpired = expired,
                    sourceDeviceId = "SIMULATOR",
                    overrideLat = lat,
                    overrideLon = lon
                )
            }
        )
        onDispose {
            com.example.roadintelligence.simulation.VehicleSimulationCoordinator.detachUi()
            locationTracker.stopTracking()
            motionSensorTracker.stopListening()
            orientationTracker.stopListening()
            v2vBleManager.stopV2v()
            cameraManager.shutdown()
        }
    }

    // Required Permissions Array
    val permissionsToRequest = remember {
        val list = mutableListOf(
            Manifest.permission.CAMERA,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list.add(Manifest.permission.BLUETOOTH_SCAN)
            list.add(Manifest.permission.BLUETOOTH_ADVERTISE)
            list.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        list.toTypedArray()
    }

    // Permission Launcher
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val cameraOk = results[Manifest.permission.CAMERA] ?: (
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
        val locationOk = (results[Manifest.permission.ACCESS_FINE_LOCATION] == true) ||
                (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)

        viewModel.updatePermissions(cameraGranted = cameraOk, locationGranted = locationOk)
    }

    // Check permissions on initial load and request if not granted
    LaunchedEffect(Unit) {
        val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        viewModel.updatePermissions(hasCam, hasLoc)
        if (!hasCam || !hasLoc) {
            permissionLauncher.launch(permissionsToRequest)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ROAD INTELLIGENCE",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.sp
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))

                        // Active Session Badge
                        if (uiState.sessionState == SessionState.ACTIVE) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF22C55E))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                val s = uiState.sessionDurationSeconds
                                val m = (s % 3600) / 60
                                val sec = s % 60
                                Text(
                                    text = String.format(Locale.US, "REC %02d:%02d", m, sec),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    ),
                                    color = Color.White
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AutomotiveNavTab.entries.forEach { tab ->
                        val isSelected = selectedTab == tab.ordinal
                        val itemColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable { selectedTab = tab.ordinal }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier.size(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                    modifier = Modifier.size(20.dp),
                                    tint = itemColor
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Box(
                                modifier = Modifier.height(14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = itemColor,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Prominent simulation mode indicator banner across other tabs
            if (isSimulationActive && simulatedVehicle != null && selectedTab != AutomotiveNavTab.SIMULATION.ordinal) {
                val v = simulatedVehicle!!
                Surface(
                    color = Color(0xFFC2410C), // Orange-700
                    contentColor = Color.White,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        // Header row: Vehicle ID, Movement, Brake State & BLE Connection State
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "SIMULATION MODE: ${v.vehicleId}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Black,
                                        fontFamily = FontFamily.Monospace
                                    )
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "[${v.movementState.name}]",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "BRK:${v.brakeState.name}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        color = if (v.brakeState == com.example.roadintelligence.simulation.SimulatedBrakeState.EMERGENCY) Color.Yellow else Color.White
                                    )
                                )
                            }
                            // BLE Connection State
                            Surface(
                                color = if (v2vState.connectionState == com.example.roadintelligence.v2v.V2vConnectionState.CONNECTED)
                                    Color(0xFF16A34A) else Color(0xFF4B5563),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = "BLE: ${v2vState.connectionState.name}",
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp
                                    )
                                )
                            }
                        }

                        // Telemetry details: GPS, Speed, Heading, Acceleration
                        Text(
                            text = String.format(
                                Locale.US,
                                "GPS: %.6f, %.6f | %.1f km/h | %03.0f° | Acc: %+.1f m/s²",
                                v.latitude, v.longitude, v.speedKmh, v.headingDegrees, v.accelerationMps2
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                        )

                        // Events row: Last Injected Event & Last Received Warning
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Last Injected: ${v.lastInjectedEvent ?: "None"}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = Color.White.copy(alpha = 0.9f)
                                )
                            )
                            val lastWarn = v2vState.lastMessageReceived?.let { "${it.eventType} (${it.senderDeviceId})" } ?: "None"
                            Text(
                                text = "Last Warning: $lastWarn",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (v2vState.lastMessageReceived != null) Color.Yellow else Color.White.copy(alpha = 0.9f)
                                )
                            )
                        }
                    }
                }
            }

            // Ahead-of-Vehicle Warning Heads-Up Display Card (Phase 5)
            AheadWarningBanner(
                alert = primaryAheadAlert,
                onDismiss = { aheadEngine.dismissPrimaryAlert() },
                onClick = { selectedTab = AutomotiveNavTab.MAP.ordinal }
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (AutomotiveNavTab.entries[selectedTab]) {
                    AutomotiveNavTab.DASHBOARD -> {
                        DashboardScreen(
                            sessionState = uiState.sessionState,
                            sessionDurationSeconds = uiState.sessionDurationSeconds,
                            cameraStatus = uiState.cameraStatus,
                            gpsStatus = uiState.gpsStatus,
                            sensorStatus = uiState.sensorStatus,
                            networkStatus = uiState.networkStatus,
                            pendingUploadCount = uiState.pendingUploadCount,
                            telemetry = uiState.telemetry,
                            recentEvents = uiState.events,
                            hasCameraPermission = uiState.hasCameraPermission,
                            hasLocationPermission = uiState.hasLocationPermission,
                            onStartMonitoring = { viewModel.startMonitoring() },
                            onStopMonitoring = { viewModel.stopMonitoring() },
                            onRequestPermissions = { permissionLauncher.launch(permissionsToRequest) },
                            onLogTestEvent = { viewModel.logDiagnosticEvent() },
                            onSyncNow = { viewModel.triggerSync() }
                        )
                    }

                    AutomotiveNavTab.MAP -> {
                        MapScreen(
                            telemetry = uiState.telemetry,
                            cachedHazards = cachedHazards,
                            aheadAlerts = aheadAlerts,
                            onRefreshHazards = {
                                // Refresh cached hazards
                            }
                        )
                    }

                    AutomotiveNavTab.SIMULATION -> {
                        com.example.roadintelligence.ui.simulation.SimulationScreen(
                            initialVehicleRole = requestedRole
                        )
                    }

                    AutomotiveNavTab.V2V -> {
                        com.example.roadintelligence.ui.v2v.V2vScreen(
                            v2vState = v2vState,
                            telemetry = uiState.telemetry,
                            simulatedVehicle = uiState.simulatedVehicle,
                            onStartV2v = { v2vBleManager.startV2v() },
                            onStopV2v = { v2vBleManager.stopV2v() },
                            onConnectPeer = { addr -> v2vBleManager.connectToPeer(addr) },
                            onDisconnectPeer = { v2vBleManager.disconnectGatt() },
                            onSendAlert = { msg -> v2vBleManager.sendMessage(msg) },
                            onLogDiagnosticHazard = { type, sev, conf -> viewModel.logDiagnosticEvent(type, sev, conf) }
                        )
                    }

                AutomotiveNavTab.CAMERA -> {
                    CameraScreen(
                        sessionState = uiState.sessionState,
                        cameraStatus = uiState.cameraStatus,
                        targetFps = uiState.settings.samplingFps,
                        hasCameraPermission = uiState.hasCameraPermission,
                        cameraManager = cameraManager,
                        onConfirmedHazard = { hazard ->
                            viewModel.recordCameraAiHazard(hazard)
                        },
                        onRequestCameraPermission = { permissionLauncher.launch(permissionsToRequest) }
                    )
                }

                AutomotiveNavTab.TELEMETRY -> {
                    TelemetryScreen(
                        telemetry = uiState.telemetry,
                        gpsStatus = uiState.gpsStatus,
                        sensorStatus = uiState.sensorStatus
                    )
                }

                AutomotiveNavTab.EVENTS -> {
                    EventsScreen(
                        events = uiState.events,
                        onTriggerSync = { viewModel.triggerSync() }
                    )
                }

                AutomotiveNavTab.SETTINGS -> {
                    SettingsScreen(
                        settings = uiState.settings,
                        onUpdateSettings = { viewModel.updateSettings(it) }
                    )
                }
            }
        }
    }
}
}
