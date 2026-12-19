package com.example.roadintelligence.ui.v2v

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material3.Surface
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
import com.example.roadintelligence.model.TelemetrySnapshot
import com.example.roadintelligence.v2v.V2vConnectionState
import com.example.roadintelligence.v2v.V2vMessage
import com.example.roadintelligence.v2v.V2vMessageType
import com.example.roadintelligence.v2v.V2vPeer
import com.example.roadintelligence.v2v.V2vUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun V2vScreen(
    v2vState: V2vUiState,
    telemetry: TelemetrySnapshot,
    onStartV2v: () -> Unit,
    onStopV2v: () -> Unit,
    onConnectPeer: (String) -> Unit,
    onDisconnectPeer: () -> Unit,
    onSendAlert: (V2vMessage) -> Unit,
    onLogDiagnosticHazard: (eventType: String, severity: Double, confidence: Double) -> Unit,
    simulatedVehicle: com.example.roadintelligence.simulation.SimulatedVehicle? = null,
    modifier: Modifier = Modifier
) {
    val dateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Header & Architecture Boundary Banner
        item {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "DIRECT V2V COMMUNICATION",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF2563EB))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "BLE GATT",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = Color.White)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Direct Phone-to-Phone Mesh (Operates fully offline, independent of Cloud/FCM)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }
        }

        // 1.5 Simulation Mode Status Card (when simulation active)
        if (simulatedVehicle != null) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF7ED)), // Light Amber/Orange
                    border = androidx.compose.foundation.BorderStroke(2.dp, Color(0xFFEA580C))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    color = Color(0xFFEA580C),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "SIMULATED VEHICLE",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Black,
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        color = Color.White
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = simulatedVehicle.vehicleId,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Black,
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    color = Color(0xFFC2410C)
                                )
                            }
                            Surface(
                                color = when (simulatedVehicle.movementState) {
                                    com.example.roadintelligence.simulation.SimulatedMovementState.EMERGENCY_BRAKING -> Color(0xFFDC2626)
                                    com.example.roadintelligence.simulation.SimulatedMovementState.BRAKING -> Color(0xFFF59E0B)
                                    com.example.roadintelligence.simulation.SimulatedMovementState.ACCELERATING -> Color(0xFF2563EB)
                                    com.example.roadintelligence.simulation.SimulatedMovementState.CRUISING -> Color(0xFF16A34A)
                                    com.example.roadintelligence.simulation.SimulatedMovementState.TURNING -> Color(0xFF7C3AED)
                                    com.example.roadintelligence.simulation.SimulatedMovementState.STOPPED -> Color(0xFF6B7280)
                                },
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = simulatedVehicle.movementState.name,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "SIMULATED SPEED",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = MaterialTheme.colorScheme.outline
                                )
                                Text(
                                    text = String.format(Locale.US, "%.1f km/h (%.1f m/s)", simulatedVehicle.speedKmh, simulatedVehicle.speedMps),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "HEADING / COURSE",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = MaterialTheme.colorScheme.outline
                                )
                                Text(
                                    text = String.format(Locale.US, "%05.1f°", simulatedVehicle.headingDegrees),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "SIMULATED GPS POSITION",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = MaterialTheme.colorScheme.outline
                                )
                                Text(
                                    text = String.format(Locale.US, "%.6f, %.6f", simulatedVehicle.latitude, simulatedVehicle.longitude),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "BRAKE STATE",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = MaterialTheme.colorScheme.outline
                                )
                                Text(
                                    text = simulatedVehicle.brakeState.name,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    color = if (simulatedVehicle.brakeState != com.example.roadintelligence.simulation.SimulatedBrakeState.NONE) Color(0xFFDC2626) else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        if (simulatedVehicle.lastInjectedEvent != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                color = Color(0xFFFED7AA),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "LAST GENERATED EVENT:",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = Color(0xFF9A3412)
                                    )
                                    Text(
                                        text = "${simulatedVehicle.lastInjectedEvent} (${simulatedVehicle.lastInjectedEventId?.take(8)}...)",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = Color(0xFF9A3412)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Hardware Status & Mode Toggle Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "LOCAL V2V NODE",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.outline
                            )
                            Text(
                                text = v2vState.localDeviceId,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        val isV2vActive = v2vState.isAdvertising || v2vState.isScanning || v2vState.connectionState == V2vConnectionState.CONNECTED
                        if (isV2vActive) {
                            Button(
                                onClick = onStopV2v,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                            ) {
                                Text("STOP V2V")
                            }
                        } else {
                            Button(
                                onClick = onStartV2v,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A))
                            ) {
                                Text("START V2V")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(12.dp))

                    V2vRow("Bluetooth State", if (v2vState.isBluetoothEnabled) "Enabled (Ready)" else "Disabled")
                    V2vRow("Advertising", if (v2vState.isAdvertising) "Active (Peripheral)" else "Idle")
                    V2vRow("Scanning", if (v2vState.isScanning) "Active (Central)" else "Idle")
                    V2vRow("Negotiated MTU", "${v2vState.negotiatedMtu} bytes")
                    V2vRow("Status", v2vState.statusMessage)
                }
            }
        }

        // 3. Active Connection Card
        item {
            val isConnected = v2vState.connectionState == V2vConnectionState.CONNECTED
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isConnected) Color(0xFF1E293B) else MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val dotColor = if (isConnected) Color(0xFF22C55E) else Color(0xFFEAB308)
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "CONNECTION STATE",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (isConnected) Color(0xFF94A3B8) else MaterialTheme.colorScheme.outline
                            )
                        }

                        Text(
                            text = v2vState.connectionState.name,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (isConnected) Color(0xFF4ADE80) else Color(0xFFEAB308)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (isConnected) {
                        Text(
                            text = v2vState.connectedPeerName ?: "BuildX Peer",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, color = Color.White)
                        )
                        Text(
                            text = v2vState.connectedPeerAddress ?: "",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, color = Color(0xFF94A3B8))
                        )

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text(
                                text = "RTT: ${v2vState.metrics.lastRoundTripLatencyMs?.let { "${it}ms" } ?: "--"}",
                                style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFF38BDF8), fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "Msgs Sent: ${v2vState.metrics.messagesSent}",
                                style = MaterialTheme.typography.bodySmall.copy(color = Color.White)
                            )
                            Text(
                                text = "ACKs: ${v2vState.metrics.acksReceived}",
                                style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFF4ADE80))
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onDisconnectPeer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Disconnect Peer", color = Color.White)
                        }
                    } else {
                        Text(
                            text = "No direct peer currently connected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }
        }

        // 4. Test Transmission Trigger Buttons
        item {
            Text(
                text = "END-TO-END DIAGNOSTIC HAZARD PIPELINE",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.outline
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Action: Log to Room SQLite → Enqueue → BLE Transmit → Peer Display & ACK",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.outline
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        onLogDiagnosticHazard("POTHOLE_DIAGNOSTIC", 0.85, 0.92)
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEA580C))
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Log & Send Pothole", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                        Text("(Room → BLE)", style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp))
                    }
                }

                Button(
                    onClick = {
                        onLogDiagnosticHazard("COLLISION_WARNING_DIAGNOSTIC", 0.95, 0.98)
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Log & Send Collision", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                        Text("(Room → BLE)", style = MaterialTheme.typography.bodySmall.copy(fontSize = 9.sp))
                    }
                }
            }
        }

        // 5. Pending Outgoing Queue Section
        item {
            Text(
                text = "PENDING OUTGOING QUEUE (${v2vState.pendingOutgoingMessages.size})",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = if (v2vState.pendingOutgoingMessages.isNotEmpty()) Color(0xFFEAB308) else MaterialTheme.colorScheme.outline
            )
        }

        if (v2vState.pendingOutgoingMessages.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Outgoing queue empty. All persisted events transmitted.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }
        } else {
            items(v2vState.pendingOutgoingMessages) { pending ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF451A03))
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
                                text = pending.eventType,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = Color(0xFFFDBA74))
                            )
                            Text(
                                text = "Event ID: ${pending.eventId.take(8)}... (Queued)",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                                color = Color.White
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFFEA580C))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (v2vState.connectionState == V2vConnectionState.CONNECTED) "Transmitting..." else "Awaiting Peer",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, color = Color.White)
                            )
                        }
                    }
                }
            }
        }

        // 6. Sent Messages & ACK Status Section
        item {
            Text(
                text = "SENT MESSAGES & ACK CONFIRMATIONS (${v2vState.sentMessages.size})",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.outline
            )
        }

        if (v2vState.sentMessages.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "No outgoing messages transmitted in this session.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }
        } else {
            items(v2vState.sentMessages) { sent ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = sent.eventType,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = Color(0xFF16A34A))
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF16A34A))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "ACK CONFIRMED",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, color = Color.White)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Message ID: ${sent.messageId}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.outline
                        )
                        Text(
                            text = "Event ID: ${sent.eventId} (Persisted in Room)",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp),
                            color = Color(0xFF2563EB)
                        )
                    }
                }
            }
        }

        // 7. Discovered BuildX Peers Section
        item {
            Text(
                text = "NEARBY BUILDX PEERS (${v2vState.discoveredPeers.size})",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.outline
            )
        }

        if (v2vState.discoveredPeers.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = if (v2vState.isScanning) "Scanning for nearby BuildX nodes..." else "Start V2V mode to scan for peers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }
        } else {
            items(v2vState.discoveredPeers) { peer ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = peer.deviceName,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = peer.deviceAddress,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.outline
                            )
                            Text(
                                text = "RSSI: ${peer.rssi} dBm",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                                color = Color(0xFF2563EB)
                            )
                        }

                        val isConnectedToThis = v2vState.connectedPeerAddress == peer.deviceAddress
                        if (isConnectedToThis) {
                            Button(
                                onClick = onDisconnectPeer,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                            ) {
                                Text("Disconnect", style = MaterialTheme.typography.labelSmall)
                            }
                        } else {
                            Button(
                                onClick = { onConnectPeer(peer.deviceAddress) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A))
                            ) {
                                Text("Connect", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        // 8. Received Warnings Feed
        item {
            Text(
                text = "RECEIVED DIRECT V2V WARNINGS (${v2vState.receivedWarningEntities.size})",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.outline
            )
        }

        if (v2vState.receivedWarningEntities.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Box(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "No direct V2V warnings received yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                }
            }
        } else {
            items(v2vState.receivedWarningEntities) { warning ->
                val ageSeconds = ((System.currentTimeMillis() - warning.createdAtUtc) / 1000L).coerceAtLeast(0L)
                val remainingTtlSeconds = ((warning.expiresAtUtc - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = warning.eventType,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFEF4444)
                                    )
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFFD97706))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "DIAGNOSTIC / TEST",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 9.sp,
                                            color = Color.White
                                        )
                                    )
                                }
                            }
                            Text(
                                text = "${ageSeconds}s ago",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.outline
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Source Device: ${warning.senderDeviceId}",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold, color = Color.White)
                        )
                        Text(
                            text = "Severity: %.0f%% • Confidence: %.0f%%".format(Locale.US, warning.severity * 100, warning.confidence * 100),
                            style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFFFBBF24))
                        )
                        Text(
                            text = "Coords: %.6f, %.6f (±%.1fm)".format(Locale.US, warning.latitude, warning.longitude, warning.gpsAccuracyM),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.outline
                        )

                        val cogText = warning.courseOverGroundDeg?.let { "%.0f° COG".format(Locale.US, it) } ?: "Stationary/No COG"
                        val headingText = warning.deviceHeadingDeg?.let { "%.0f° Compass".format(Locale.US, it) } ?: "No Heading"
                        Text(
                            text = "Speed: %.1f km/h • %s • %s".format(Locale.US, warning.speedMps * 3.6f, cogText, headingText),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.outline
                        )

                        Spacer(modifier = Modifier.height(4.dp))
                        // Location relevance & proximity
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF0F172A))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Proximity: ${warning.relevanceStatus}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = Color(0xFF38BDF8)
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Event ID: ${warning.eventId.take(8)}... (Persisted in SQLite)",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 9.sp),
                                color = Color(0xFF10B981)
                            )
                            Text(
                                text = "TTL Remaining: ${remainingTtlSeconds}s",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 9.sp),
                                color = if (remainingTtlSeconds > 5) Color.White else Color(0xFFEF4444)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun V2vRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        Text(text = value, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace))
    }
}
