package com.example.roadintelligence.ui.telemetry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.roadintelligence.location.MotionState
import com.example.roadintelligence.model.GpsStatus
import com.example.roadintelligence.model.SensorStatus
import com.example.roadintelligence.model.TelemetrySnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TelemetryScreen(
    telemetry: TelemetrySnapshot,
    gpsStatus: GpsStatus,
    sensorStatus: SensorStatus,
    modifier: Modifier = Modifier
) {
    val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    val formattedTimestamp = dateFormat.format(Date(telemetry.timestampUtcMs))

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "REAL-TIME SENSOR TELEMETRY",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "GPS & IMU 9-DOF High-Frequency Diagnostic Stream",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline
            )
        }

        // 1. Primary GPS Location Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "GPS LOCATION SUBSYSTEM",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.outline
                        )
                        Text(
                            text = gpsStatus.name,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (gpsStatus == GpsStatus.LOCKED) Color(0xFF16A34A) else Color(0xFFEAB308)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    TelemetryDataRow("Latitude", telemetry.latitude?.let { "%.6f°".format(Locale.US, it) } ?: "Unavailable")
                    TelemetryDataRow("Longitude", telemetry.longitude?.let { "%.6f°".format(Locale.US, it) } ?: "Unavailable")
                    TelemetryDataRow("Horiz Accuracy", telemetry.accuracyMeters?.let { "±%.2f m".format(Locale.US, it) } ?: "Unavailable")
                    TelemetryDataRow("Displayed Speed", telemetry.speedKmh?.let { "%.1f km/h".format(Locale.US, it) } ?: "Unavailable")
                    TelemetryDataRow("Course Over Ground", telemetry.courseOverGroundDegrees?.let { "%.1f°".format(Locale.US, it) } ?: (if (telemetry.motionState == MotionState.STATIONARY) "Stationary (--°)" else "Unavailable"))
                    TelemetryDataRow("Device Heading", telemetry.deviceHeadingDegrees?.let { "%.1f°".format(Locale.US, it) } ?: "Unavailable")
                    TelemetryDataRow("Altitude (WGS84)", telemetry.altitudeMeters?.let { "%.1f m".format(Locale.US, it) } ?: "Unavailable")
                }
            }
        }

        // 2. Diagnostic GPS Speed & Bearing Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "DIAGNOSTIC GPS SPEED & BEARING",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.outline
                        )
                        val (motionColor, motionText) = when (telemetry.motionState) {
                            MotionState.STATIONARY -> Color(0xFF16A34A) to "STATIONARY"
                            MotionState.MOVING -> Color(0xFF2563EB) to "MOVING"
                            MotionState.UNKNOWN -> Color(0xFFEAB308) to "UNKNOWN"
                        }
                        Text(
                            text = motionText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = motionColor
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    TelemetryDataRow(
                        "Raw Speed (m/s)",
                        telemetry.rawSpeedMps?.let { "%.3f m/s (%.2f km/h)".format(Locale.US, it, it * 3.6f) } ?: "No raw speed"
                    )
                    TelemetryDataRow(
                        "Speed Accuracy",
                        telemetry.speedAccuracyMps?.let { "±%.2f m/s".format(Locale.US, it) } ?: (if (telemetry.hasSpeed) "Present (N/A)" else "None")
                    )
                    TelemetryDataRow(
                        "Speed Trusted",
                        if (telemetry.isSpeedTrusted) "YES (Passing Gating)" else "NO (Untrusted)"
                    )
                    TelemetryDataRow(
                        "Raw GNSS Bearing",
                        telemetry.rawBearingDegrees?.let { "%.1f°".format(Locale.US, it) } ?: "None"
                    )
                    TelemetryDataRow(
                        "Bearing Accuracy",
                        telemetry.bearingAccuracyDegrees?.let { "±%.1f°".format(Locale.US, it) } ?: "None"
                    )
                    TelemetryDataRow(
                        "Course Trusted",
                        if (telemetry.isCourseTrusted) "YES (Moving >= 1.5 m/s)" else "NO (Stationary / Degraded)"
                    )
                    TelemetryDataRow(
                        "Last Trusted Course",
                        telemetry.lastTrustedCourseDegrees?.let { "%.1f°".format(Locale.US, it) } ?: "None"
                    )
                    TelemetryDataRow(
                        "Fix Age",
                        "${telemetry.locationAgeMs} ms"
                    )
                    TelemetryDataRow(
                        "Provider",
                        telemetry.locationProvider
                    )
                }
            }
        }

        // 3. Motion Sensors (Accelerometer & Gyroscope)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "INERTIAL MEASUREMENT UNIT (IMU)",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.outline
                        )
                        Text(
                            text = sensorStatus.name,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (sensorStatus == SensorStatus.ACTIVE) Color(0xFF16A34A) else Color(0xFF757575)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = "Accelerometer (Gravity + Dynamic)",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    TelemetryDataRow("X (Lateral)", "%.3f m/s²".format(Locale.US, telemetry.accelX))
                    TelemetryDataRow("Y (Longitudinal)", "%.3f m/s²".format(Locale.US, telemetry.accelY))
                    TelemetryDataRow("Z (Vertical)", "%.3f m/s²".format(Locale.US, telemetry.accelZ))
                    TelemetryDataRow("Linear Z (Spike)", "%.3f m/s²".format(Locale.US, telemetry.linearAccelZ))

                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                    Text(
                        text = "Angular Velocity Rates (ωx, ωy, ωz in rad/s)",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    TelemetryDataRow("ωx (Pitch Rate)", "%.3f rad/s".format(Locale.US, telemetry.gyroRateX))
                    TelemetryDataRow("ωy (Roll Rate)", "%.3f rad/s".format(Locale.US, telemetry.gyroRateY))
                    TelemetryDataRow("ωz (Yaw Rate)", "%.3f rad/s".format(Locale.US, telemetry.gyroRateZ))
                }
            }
        }

        // 4. Device Physical Orientation (Rotation Vector Sensor Fusion)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Text(
                        text = "DEVICE ORIENTATION (ROTATION VECTOR)",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.outline
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    TelemetryDataRow(
                        "Compass Heading (Azimuth)",
                        telemetry.deviceHeadingDegrees?.let { "%.1f° (North Ref)".format(Locale.US, it) } ?: "Unavailable"
                    )
                    TelemetryDataRow(
                        "Pitch Angle (Forward/Back)",
                        telemetry.devicePitchDegrees?.let { "%.1f°".format(Locale.US, it) } ?: "Unavailable"
                    )
                    TelemetryDataRow(
                        "Roll Angle (Lateral Tilt)",
                        telemetry.deviceRollDegrees?.let { "%.1f°".format(Locale.US, it) } ?: "Unavailable"
                    )
                    TelemetryDataRow(
                        "Sensor Fusion Source",
                        "Sensor.TYPE_ROTATION_VECTOR"
                    )
                }
            }
        }

        // 5. Timestamp & Clock Alignment
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Text(
                        text = "CLOCK SYNCHRONISATION",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.outline
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    TelemetryDataRow("Synchronised UTC", formattedTimestamp)
                    TelemetryDataRow("Epoch Timestamp", "${telemetry.timestampUtcMs} ms")
                    TelemetryDataRow("Time Source", "System UTC aligned with Monotonic Clock")
                }
            }
        }
    }
}

@Composable
private fun TelemetryDataRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}