package com.example.roadintelligence.ui.dashboard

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.roadintelligence.location.MotionState
import com.example.roadintelligence.model.CameraStatus
import com.example.roadintelligence.model.GpsStatus
import com.example.roadintelligence.model.NetworkStatus
import com.example.roadintelligence.model.RoadEventUiModel
import com.example.roadintelligence.model.SensorStatus
import com.example.roadintelligence.model.SessionState
import com.example.roadintelligence.model.TelemetrySnapshot
import com.example.roadintelligence.ui.components.BadgeTone
import com.example.roadintelligence.ui.components.PermissionBanner
import com.example.roadintelligence.ui.components.StatusBadge
import java.util.Locale

@Composable
fun DashboardScreen(
    sessionState: SessionState,
    sessionDurationSeconds: Long,
    cameraStatus: CameraStatus,
    gpsStatus: GpsStatus,
    sensorStatus: SensorStatus,
    networkStatus: NetworkStatus,
    pendingUploadCount: Int,
    telemetry: TelemetrySnapshot,
    recentEvents: List<RoadEventUiModel>,
    hasCameraPermission: Boolean,
    hasLocationPermission: Boolean,
    onStartMonitoring: () -> Unit,
    onStopMonitoring: () -> Unit,
    onRequestPermissions: () -> Unit,
    onLogTestEvent: () -> Unit,
    onSyncNow: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Permission Warning Banner if missing
        item {
            PermissionBanner(
                hasCameraPermission = hasCameraPermission,
                hasLocationPermission = hasLocationPermission,
                onRequestPermissions = onRequestPermissions
            )
        }

        // 2. Primary Automotive Session Control Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (sessionState == SessionState.ACTIVE)
                        Color(0xFF1E293B)
                    else
                        MaterialTheme.colorScheme.surfaceVariant
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Session Status Indicator
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val indicatorColor = if (sessionState == SessionState.ACTIVE) Color(0xFF22C55E) else Color(0xFF94A3B8)
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(indicatorColor)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (sessionState == SessionState.ACTIVE) "MONITORING ACTIVE" else "SESSION STANDBY",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            ),
                            color = if (sessionState == SessionState.ACTIVE) Color(0xFF4ADE80) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Session Duration Counter
                    val hours = sessionDurationSeconds / 3600
                    val minutes = (sessionDurationSeconds % 3600) / 60
                    val seconds = sessionDurationSeconds % 60
                    val durationText = String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)

                    Text(
                        text = durationText,
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 2.sp
                        ),
                        color = if (sessionState == SessionState.ACTIVE) Color.White else MaterialTheme.colorScheme.onSurface
                    )

                    Text(
                        text = "DRIVING SESSION ELAPSED",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = if (sessionState == SessionState.ACTIVE) Color(0xFF94A3B8) else MaterialTheme.colorScheme.outline
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    // Automotive Big Touch Target Start/Stop Button
                    if (sessionState == SessionState.ACTIVE) {
                        Button(
                            onClick = onStopMonitoring,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFDC2626)
                            )
                        ) {
                            Text(
                                text = "STOP MONITORING",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                ),
                                color = Color.White
                            )
                        }
                    } else {
                        Button(
                            onClick = onStartMonitoring,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = RoundedCornerShape(14.dp),
                            enabled = hasCameraPermission && hasLocationPermission,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF16A34A)
                            )
                        ) {
                            Text(
                                text = "START MONITORING",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                ),
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }

        // 3. Live KPI Status Grid
        item {
            Text(
                text = "SYSTEM TELEMETRY STATUS",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.outline
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val (camValue, camTone) = when (cameraStatus) {
                    CameraStatus.ACTIVE -> "Active (Rear)" to BadgeTone.SUCCESS
                    CameraStatus.READY -> "Ready" to BadgeTone.SUCCESS
                    CameraStatus.PERMISSION_REQUIRED -> "Perm Req" to BadgeTone.WARNING
                    CameraStatus.ERROR -> "Fault" to BadgeTone.CRITICAL
                }
                StatusBadge(
                    title = "Camera",
                    value = camValue,
                    tone = camTone,
                    modifier = Modifier.weight(1f)
                )

                val (gpsValue, gpsTone) = when (gpsStatus) {
                    GpsStatus.LOCKED -> "Locked ±${telemetry.accuracyMeters?.let { "%.1fm".format(Locale.US, it) } ?: "OK"}" to BadgeTone.SUCCESS
                    GpsStatus.ACQUIRING -> "Acquiring..." to BadgeTone.WARNING
                    GpsStatus.NO_FIX -> "No Fix" to BadgeTone.CRITICAL
                    GpsStatus.PERMISSION_REQUIRED -> "Perm Req" to BadgeTone.WARNING
                }
                StatusBadge(
                    title = "GPS",
                    value = gpsValue,
                    tone = gpsTone,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val (sensorValue, sensorTone) = when (sensorStatus) {
                    SensorStatus.ACTIVE -> "Acc/Gyro OK" to BadgeTone.SUCCESS
                    SensorStatus.IDLE -> "Standby" to BadgeTone.NEUTRAL
                    SensorStatus.UNAVAILABLE -> "Unavailable" to BadgeTone.CRITICAL
                }
                StatusBadge(
                    title = "Sensors",
                    value = sensorValue,
                    tone = sensorTone,
                    modifier = Modifier.weight(1f)
                )

                val (netValue, netTone) = when (networkStatus) {
                    NetworkStatus.ONLINE -> "Online" to BadgeTone.SUCCESS
                    NetworkStatus.OFFLINE -> "Offline" to BadgeTone.WARNING
                }
                StatusBadge(
                    title = "Network",
                    value = netValue,
                    tone = netTone,
                    modifier = Modifier.weight(1f)
                )

                val queueTone = if (pendingUploadCount > 0) BadgeTone.WARNING else BadgeTone.SUCCESS
                StatusBadge(
                    title = "Sync Queue",
                    value = if (pendingUploadCount > 0) "$pendingUploadCount (Sync)" else "Synced",
                    tone = queueTone,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSyncNow() }
                )
            }
        }

        // 4. Live Motion / Driving Telemetry Strip
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 1. SPEED (km/h)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "SPEED",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                        val speedDisplay = when (telemetry.motionState) {
                            MotionState.STATIONARY -> "0"
                            MotionState.MOVING -> telemetry.speedKmh?.let { "%.0f".format(Locale.US, it) } ?: "0"
                            MotionState.UNKNOWN -> telemetry.speedKmh?.let { "%.0f".format(Locale.US, it) } ?: "0"
                        }
                        Text(
                            text = speedDisplay,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        val (speedLabel, speedColor) = when (telemetry.motionState) {
                            MotionState.STATIONARY -> "Stationary" to Color(0xFF16A34A)
                            MotionState.MOVING -> "km/h" to MaterialTheme.colorScheme.outline
                            MotionState.UNKNOWN -> "km/h" to MaterialTheme.colorScheme.outline
                        }
                        Text(
                            text = speedLabel,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, fontWeight = if (telemetry.motionState == MotionState.STATIONARY) FontWeight.Bold else FontWeight.Normal),
                            color = speedColor
                        )
                    }

                    // 2. COURSE (COG) - Physical travel direction
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "COURSE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                        val courseDisplay = if (telemetry.motionState == MotionState.MOVING) {
                            (telemetry.courseOverGroundDegrees ?: telemetry.bearingDegrees)?.let { "%.0f°".format(Locale.US, it) } ?: "--°"
                        } else {
                            "--°"
                        }
                        Text(
                            text = courseDisplay,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        val courseSubtext = when (telemetry.motionState) {
                            MotionState.STATIONARY -> {
                                telemetry.lastTrustedCourseDegrees?.let { "Last: %.0f°".format(Locale.US, it) } ?: "Stationary"
                            }
                            MotionState.MOVING -> "Travel COG"
                            MotionState.UNKNOWN -> "COG"
                        }
                        Text(
                            text = courseSubtext,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.outline
                        )
                    }

                    // 3. DEVICE HEADING - Compass orientation
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "HEADING",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                        val headingDisplay = telemetry.deviceHeadingDegrees?.let { "%.0f°".format(Locale.US, it) } ?: "--°"
                        Text(
                            text = headingDisplay,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Compass",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.outline
                        )
                    }

                    // 4. VERTICAL ACCELERATION
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "VERT ACCEL",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                        Text(
                            text = "%.2f".format(Locale.US, telemetry.linearAccelZ),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = if (kotlin.math.abs(telemetry.linearAccelZ) > 3.0f) Color(0xFFDC2626) else MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "m/s²",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }
        }

        // 5. Test Action & Simulation Trigger
        item {
            OutlinedButton(
                onClick = onLogTestEvent,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Log Diagnostic Road Hazard (Test Trigger)")
            }
        }

        // 6. Recent Road Events
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "RECENT DETECTIONS (${recentEvents.size})",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.outline
                )
            }
        }

        if (recentEvents.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No road hazards detected in current session.\nDrive with camera pointed forward to capture telemetry.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(recentEvents.take(5)) { event ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = event.eventType.replace("_", " "),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "Lat: %.5f, Lon: %.5f".format(Locale.US, event.latitude, event.longitude),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Sev: %.1f".format(Locale.US, event.severity * 100),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = if (event.severity >= 0.7) Color(0xFFDC2626) else Color(0xFFEAB308)
                            )
                            Text(
                                text = event.syncStatus.name,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = if (event.syncStatus == com.example.roadintelligence.model.SyncStatus.SENT) Color(0xFF16A34A) else Color(0xFF94A3B8)
                            )
                        }
                    }
                }
            }
        }
    }
}
