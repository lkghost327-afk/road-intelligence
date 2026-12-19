package com.example.roadintelligence.v2v

/**
 * Direct BLE V2V connection state.
 */
enum class V2vConnectionState {
    DISCONNECTED,
    ADVERTISING,
    SCANNING,
    CONNECTING,
    CONNECTED
}

/**
 * Discovered BuildX V2V Peer.
 */
data class V2vPeer(
    val deviceAddress: String,
    val deviceName: String,
    val rssi: Int = 0,
    val lastSeenUtcMs: Long = System.currentTimeMillis()
)

/**
 * Operational transmission and latency metrics.
 */
data class V2vMetrics(
    val packetsSent: Long = 0L,
    val packetsReceived: Long = 0L,
    val messagesSent: Long = 0L,
    val messagesReceived: Long = 0L,
    val acksReceived: Long = 0L,
    val duplicatesDropped: Long = 0L,
    val expiredDropped: Long = 0L,
    val crcErrorsDropped: Long = 0L,
    val lastRoundTripLatencyMs: Long? = null
)

/**
 * Complete UI State for the Direct V2V Dashboard Screen.
 */
data class V2vUiState(
    val isBluetoothSupported: Boolean = true,
    val isBluetoothEnabled: Boolean = false,
    val hasPermissions: Boolean = false,
    val localDeviceId: String = "",
    val localDeviceName: String = "",
    val connectionState: V2vConnectionState = V2vConnectionState.DISCONNECTED,
    val isAdvertising: Boolean = false,
    val isScanning: Boolean = false,
    val connectedPeerAddress: String? = null,
    val connectedPeerName: String? = null,
    val negotiatedMtu: Int = 23,
    val discoveredPeers: List<V2vPeer> = emptyList(),
    val receivedWarnings: List<V2vMessage> = emptyList(),
    val receivedWarningEntities: List<com.example.roadintelligence.data.local.V2vReceivedWarningEntity> = emptyList(),
    val pendingOutgoingMessages: List<V2vMessage> = emptyList(),
    val sentMessages: List<V2vMessage> = emptyList(),
    val lastMessageSent: V2vMessage? = null,
    val lastMessageReceived: V2vMessage? = null,
    val lastAckReceived: V2vMessage? = null,
    val metrics: V2vMetrics = V2vMetrics(),
    val statusMessage: String = "Ready"
)
