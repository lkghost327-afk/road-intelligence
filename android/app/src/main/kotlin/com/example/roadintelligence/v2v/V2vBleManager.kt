package com.example.roadintelligence.v2v

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import android.os.SystemClock
import android.util.Log
import com.example.roadintelligence.data.local.RoadEventDao
import com.example.roadintelligence.data.local.V2vReceivedWarningEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Robust Bluetooth Low Energy GATT Manager for Direct Vehicle-to-Vehicle (V2V) Communication.
 *
 * Implements concurrent dual-role operation:
 * - Peripheral: GATT Server hosting BuildX V2V Service + BLE Advertising
 * - Central: BLE Scanner + GATT Client connection & notification listener
 */
@SuppressLint("MissingPermission")
class V2vBleManager(
    private val context: Context,
    private val database: RoadEventDao? = null,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO)
) {
    companion object {
        private const val TAG = "V2vBleManager"

        // Unique BuildX 128-bit Service and Characteristic UUIDs
        val SERVICE_UUID: UUID = UUID.fromString("4a58b11d-6b82-4f39-95e2-63b7e9b01234")
        val RX_CHAR_UUID: UUID = UUID.fromString("4a58b11d-6b82-4f39-95e2-63b7e9b01235") // Central Write
        val TX_CHAR_UUID: UUID = UUID.fromString("4a58b11d-6b82-4f39-95e2-63b7e9b01236") // Server Notify
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        private const val TARGET_ATT_MTU = 512
        private const val MAX_RETRY_COUNT = 3
        private const val ACK_TIMEOUT_MS = 1_500L
    }

    private val bluetoothManager: BluetoothManager? = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    val localDeviceId = "BUILDX-" + UUID.randomUUID().toString().take(6).uppercase()

    private val _uiState = MutableStateFlow(
        V2vUiState(
            isBluetoothSupported = bluetoothAdapter != null,
            isBluetoothEnabled = bluetoothAdapter?.isEnabled == true,
            localDeviceId = localDeviceId,
            localDeviceName = (bluetoothAdapter?.name ?: "BuildX-Node").take(16)
        )
    )
    val uiState: StateFlow<V2vUiState> = _uiState.asStateFlow()

    private val framer = V2vPacketFramer()

    // Deduplication Set: LRU or set of processed message and event IDs
    private val processedMessageIds = LinkedHashSet<String>()
    private val MAX_PROCESSED_HISTORY = 1000

    // Outgoing Message Queue & Transmitted Registry
    private val outgoingQueue = mutableListOf<V2vMessage>()
    private val transmittedMessageIds = mutableSetOf<String>()

    // Local telemetry coordinates for proximity/relevance calculation
    private var receiverLat: Double? = null
    private var receiverLon: Double? = null
    private var receiverAccuracyM: Float? = null

    // Peripheral Components
    private var gattServer: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var connectedCentralDevice: BluetoothDevice? = null

    // Central Components
    private var scanner: BluetoothLeScanner? = null
    private var clientGatt: BluetoothGatt? = null
    private var txCharacteristic: BluetoothGattCharacteristic? = null
    private var rxCharacteristic: BluetoothGattCharacteristic? = null

    // Pending Message Retry & ACK Tracking
    private var pendingAckMessage: V2vMessage? = null
    private var pendingAckTimestampMs: Long = 0L
    private var retryJob: Job? = null
    private var lastAutoConnectAttemptMs: Long = 0L

    init {
        updateBluetoothState()
        loadPersistedReceivedWarnings()
    }

    private fun loadPersistedReceivedWarnings() {
        database ?: return
        scope.launch {
            try {
                val persisted = database.getAllReceivedWarnings()
                synchronized(processedMessageIds) {
                    persisted.forEach {
                        processedMessageIds.add(it.messageId)
                        processedMessageIds.add(it.eventId)
                    }
                }
                _uiState.update {
                    it.copy(
                        receivedWarningEntities = persisted,
                        receivedWarnings = persisted.map { e -> e.toV2vMessage() }
                    )
                }
                Log.i(TAG, "Restored ${persisted.size} persisted direct V2V warnings from local database.")
            } catch (e: Exception) {
                Log.e(TAG, "Error restoring persisted V2V warnings", e)
            }
        }
    }

    fun updateReceiverLocation(lat: Double?, lon: Double?, accuracyM: Float?) {
        receiverLat = lat
        receiverLon = lon
        receiverAccuracyM = accuracyM
    }

    /**
     * Enqueues a locally persisted hazard event for automatic direct V2V transmission.
     */
    fun enqueueOutgoingHazard(message: V2vMessage) {
        synchronized(outgoingQueue) {
            if (outgoingQueue.any { it.messageId == message.messageId || it.eventId == message.eventId }) {
                Log.i(TAG, "Message ${message.messageId} already in outgoing queue; ignoring duplicate enqueue.")
                return
            }
            outgoingQueue.add(message)
        }
        _uiState.update { it.copy(pendingOutgoingMessages = outgoingQueue.toList()) }
        Log.i(TAG, "Enqueued outgoing V2V hazard: ${message.eventType} (ID: ${message.messageId}). Queue depth: ${outgoingQueue.size}")
        processOutgoingQueue()
    }

    /**
     * Checks BLE link state and dispatches the head of the outgoing queue if connected.
     */
    fun processOutgoingQueue() {
        if (_uiState.value.connectionState != V2vConnectionState.CONNECTED) {
            Log.d(TAG, "processOutgoingQueue: V2V link not connected (state=${_uiState.value.connectionState}); message queued.")
            return
        }

        scope.launch {
            val nextMessage = synchronized(outgoingQueue) { outgoingQueue.firstOrNull() } ?: return@launch

            // 1. Validate payload
            val validResult = nextMessage.validate()
            if (validResult.isFailure) {
                Log.e(TAG, "Dropping malformed outgoing V2V message: ${validResult.exceptionOrNull()?.message}")
                synchronized(outgoingQueue) { outgoingQueue.remove(nextMessage) }
                _uiState.update { it.copy(pendingOutgoingMessages = outgoingQueue.toList()) }
                return@launch
            }

            // 2. Expiry check
            if (nextMessage.isExpired()) {
                Log.w(TAG, "Dropping expired outgoing V2V message ${nextMessage.messageId}")
                synchronized(outgoingQueue) { outgoingQueue.remove(nextMessage) }
                _uiState.update { it.copy(pendingOutgoingMessages = outgoingQueue.toList()) }
                return@launch
            }

            // 3. Mark as transmitted and dispatch
            transmittedMessageIds.add(nextMessage.messageId)
            sendMessage(nextMessage)
        }
    }

    fun updateBluetoothState() {
        val isEnabled = bluetoothAdapter?.isEnabled == true
        _uiState.update { it.copy(isBluetoothEnabled = isEnabled) }
    }

    /**
     * Starts Direct V2V mode: initializes local GATT server, begins advertising, and scans for peers.
     */
    fun startV2v() {
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled) {
            _uiState.update { it.copy(statusMessage = "Bluetooth is disabled. Enable Bluetooth to start V2V.") }
            return
        }

        startGattServer()
        startAdvertising()
        startScanning()

        _uiState.update {
            it.copy(
                connectionState = V2vConnectionState.ADVERTISING,
                isAdvertising = true,
                isScanning = true,
                statusMessage = "Broadcasting & Scanning for BuildX Peers..."
            )
        }
    }

    /**
     * Stops Direct V2V mode and releases Bluetooth resources.
     */
    fun stopV2v() {
        stopScanning()
        stopAdvertising()
        disconnectGatt()
        closeGattServer()

        _uiState.update {
            it.copy(
                connectionState = V2vConnectionState.DISCONNECTED,
                isAdvertising = false,
                isScanning = false,
                connectedPeerAddress = null,
                connectedPeerName = null,
                statusMessage = "V2V Stopped"
            )
        }
    }

    // =========================================================================
    // GATT SERVER (Peripheral Role)
    // =========================================================================

    private fun startGattServer() {
        if (gattServer != null) return

        try {
            gattServer = bluetoothManager?.openGattServer(context, gattServerCallback)
            val service = BluetoothGattService(SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)

            // RX Characteristic (Central Writes)
            val rxChar = BluetoothGattCharacteristic(
                RX_CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                BluetoothGattCharacteristic.PERMISSION_WRITE
            )

            // TX Characteristic (Server Notifies)
            val txChar = BluetoothGattCharacteristic(
                TX_CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_READ
            )

            service.addCharacteristic(rxChar)
            service.addCharacteristic(txChar)

            val added = gattServer?.addService(service)
            Log.i(TAG, "GATT Server addService returned: $added for $SERVICE_UUID")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start GATT server", e)
        }
    }

    private fun closeGattServer() {
        try {
            gattServer?.close()
            gattServer = null
            connectedCentralDevice = null
        } catch (e: Exception) {
            Log.e(TAG, "Error closing GATT server", e)
        }
    }

    private val gattServerCallback = object : BluetoothGattServerCallback() {
        override fun onServiceAdded(status: Int, service: BluetoothGattService) {
            Log.i(TAG, "GATT Server onServiceAdded: status=$status, service=${service.uuid}")
        }

        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            Log.i(TAG, "GATT Server connection change: ${device.address}, status=$status, newState=$newState")
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                connectedCentralDevice = device
                _uiState.update {
                    it.copy(
                        connectionState = V2vConnectionState.CONNECTED,
                        connectedPeerAddress = device.address,
                        connectedPeerName = device.name ?: "BuildX Peer",
                        statusMessage = "Connected to Central: ${device.address}"
                    )
                }
                processOutgoingQueue()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                if (connectedCentralDevice?.address == device.address) {
                    connectedCentralDevice = null
                    _uiState.update {
                        it.copy(
                            connectionState = if (it.isAdvertising) V2vConnectionState.ADVERTISING else V2vConnectionState.DISCONNECTED,
                            connectedPeerAddress = null,
                            connectedPeerName = null,
                            statusMessage = "Peer Disconnected"
                        )
                    }
                }
            }
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray
        ) {
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
            }

            if (characteristic.uuid == RX_CHAR_UUID) {
                _uiState.update { it.copy(metrics = it.metrics.copy(packetsReceived = it.metrics.packetsReceived + 1)) }
                val reconstructedMsg = framer.processIncomingPacket(value)
                if (reconstructedMsg != null) {
                    handleIncomingMessage(reconstructedMsg, device)
                }
            }
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray
        ) {
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
            }
            Log.i(TAG, "GATT Server descriptor written on ${descriptor.uuid}")
        }
    }

    // =========================================================================
    // BLE ADVERTISING (Peripheral Role)
    // =========================================================================

    private var isAdvertisingActive = false

    private fun startAdvertising() {
        if (isAdvertisingActive) return
        advertiser = bluetoothAdapter?.bluetoothLeAdvertiser
        if (advertiser == null) {
            Log.w(TAG, "BluetoothLeAdvertiser not available on this device.")
            return
        }

        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setConnectable(true)
            .setTimeout(0)
            .build()

        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(ParcelUuid(SERVICE_UUID))
            .build()

        val scanResponse = AdvertiseData.Builder()
            .setIncludeDeviceName(true)
            .build()

        try {
            advertiser?.startAdvertising(settings, data, scanResponse, advertiseCallback)
            isAdvertisingActive = true
            Log.i(TAG, "BLE Advertising started for service $SERVICE_UUID")
        } catch (e: Exception) {
            isAdvertisingActive = false
            Log.e(TAG, "Failed to start BLE advertising", e)
        }
    }

    private fun stopAdvertising() {
        try {
            if (isAdvertisingActive) {
                advertiser?.stopAdvertising(advertiseCallback)
                isAdvertisingActive = false
            }
            advertiser = null
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping advertising", e)
        }
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            isAdvertisingActive = true
            Log.i(TAG, "BLE Advertisement successfully active.")
        }

        override fun onStartFailure(errorCode: Int) {
            isAdvertisingActive = false
            Log.e(TAG, "BLE Advertisement failed with error code: $errorCode")
            _uiState.update { it.copy(statusMessage = "Advertising Failed (code $errorCode)") }
        }
    }

    // =========================================================================
    // BLE SCANNING (Central Role)
    // =========================================================================

    private fun startScanning() {
        scanner = bluetoothAdapter?.bluetoothLeScanner
        if (scanner == null) {
            Log.w(TAG, "BluetoothLeScanner not available.")
            return
        }

        val filters = listOf(
            ScanFilter.Builder()
                .setServiceUuid(ParcelUuid(SERVICE_UUID))
                .build()
        )

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        try {
            scanner?.startScan(filters, settings, scanCallback)
            Log.i(TAG, "BLE Scanning started for service $SERVICE_UUID")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start BLE scan", e)
        }
    }

    private fun stopScanning() {
        try {
            scanner?.stopScan(scanCallback)
            scanner = null
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping scanner", e)
        }
    }

    private val scanCallback: ScanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val name = result.scanRecord?.deviceName ?: device.name ?: "BuildX Peer"
            val rssi = result.rssi

            _uiState.update { state ->
                val currentPeers = state.discoveredPeers.toMutableList()
                val existingIndex = currentPeers.indexOfFirst { it.deviceAddress == device.address }
                val updatedPeer = V2vPeer(
                    deviceAddress = device.address,
                    deviceName = name,
                    rssi = rssi,
                    lastSeenUtcMs = System.currentTimeMillis()
                )
                if (existingIndex >= 0) {
                    currentPeers[existingIndex] = updatedPeer
                } else {
                    currentPeers.add(updatedPeer)
                }
                state.copy(discoveredPeers = currentPeers)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            Log.e(TAG, "BLE Scan failed with code: $errorCode")
            _uiState.update { it.copy(statusMessage = "Scan Failed (code $errorCode)") }
            if (errorCode == ScanCallback.SCAN_FAILED_APPLICATION_REGISTRATION_FAILED) {
                scope.launch {
                    delay(1000L)
                    if (_uiState.value.isScanning) {
                        try {
                            scanner?.stopScan(scanCallback)
                        } catch (e: Exception) {
                            Log.w(TAG, "Error stopping scanner for retry", e)
                        }
                        delay(500L)
                        startScanning()
                    }
                }
            }
        }
    }

    // =========================================================================
    // GATT CLIENT CONNECTION (Central Role)
    // =========================================================================

    /**
     * Connects to a discovered BuildX peer as GATT Central.
     */
    fun connectToPeer(peerAddress: String) {
        val device = bluetoothAdapter?.getRemoteDevice(peerAddress) ?: return
        Log.i(TAG, "connectToPeer: connecting to ${device.name ?: peerAddress} at $peerAddress")
        disconnectGatt()

        _uiState.update {
            it.copy(
                connectionState = V2vConnectionState.CONNECTING,
                statusMessage = "Connecting to ${device.name ?: peerAddress}..."
            )
        }

        try {
            clientGatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                device.connectGatt(context, false, clientGattCallback, BluetoothDevice.TRANSPORT_LE)
            } else {
                device.connectGatt(context, false, clientGattCallback)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error connecting GATT to peer", e)
            _uiState.update { it.copy(statusMessage = "Connection Error: ${e.message}") }
        }
    }

    fun disconnectGatt() {
        try {
            clientGatt?.disconnect()
            clientGatt?.close()
            clientGatt = null
            rxCharacteristic = null
            txCharacteristic = null
        } catch (e: Exception) {
            Log.e(TAG, "Error disconnecting client GATT", e)
        }
    }

    private val clientGattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            Log.i(TAG, "GATT Client connection state: status=$status, newState=$newState")
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                _uiState.update {
                    it.copy(
                        connectionState = V2vConnectionState.CONNECTING,
                        connectedPeerAddress = gatt.device.address,
                        connectedPeerName = gatt.device.name ?: "BuildX Peer",
                        statusMessage = "Connected. Negotiating MTU..."
                    )
                }
                // Request higher ATT MTU for fast, reliable payload transfer
                gatt.requestMtu(TARGET_ATT_MTU)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                disconnectGatt()
                _uiState.update {
                    it.copy(
                        connectionState = if (it.isAdvertising) V2vConnectionState.ADVERTISING else V2vConnectionState.DISCONNECTED,
                        connectedPeerAddress = null,
                        connectedPeerName = null,
                        negotiatedMtu = 23,
                        statusMessage = "Peer Disconnected"
                    )
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            Log.i(TAG, "Negotiated ATT MTU: $mtu (status: $status)")
            _uiState.update {
                it.copy(
                    negotiatedMtu = mtu,
                    statusMessage = "MTU Negotiated ($mtu bytes). Discovering services..."
                )
            }
            gatt.discoverServices()
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                Log.e(TAG, "Service discovery failed with status $status")
                return
            }

            Log.i(TAG, "onServicesDiscovered: found ${gatt.services.size} services")
            for (s in gatt.services) {
                Log.i(TAG, " - Discovered service: ${s.uuid}")
            }

            val service = gatt.getService(SERVICE_UUID)
            if (service == null) {
                Log.w(TAG, "BuildX V2V service not found on peer. Retrying discovery in 600ms...")
                scope.launch {
                    delay(600L)
                    gatt.discoverServices()
                }
                return
            }

            rxCharacteristic = service.getCharacteristic(RX_CHAR_UUID)
            txCharacteristic = service.getCharacteristic(TX_CHAR_UUID)

            // Enable notifications on TX characteristic
            if (txCharacteristic != null) {
                gatt.setCharacteristicNotification(txCharacteristic, true)
                val descriptor = txCharacteristic?.getDescriptor(CCCD_UUID)
                if (descriptor != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        gatt.writeDescriptor(descriptor)
                    }
                }
            }

            _uiState.update {
                it.copy(
                    connectionState = V2vConnectionState.CONNECTED,
                    statusMessage = "V2V Link Established (Bidirectional)"
                )
            }
            Log.i(TAG, "V2V Link Established with ${gatt.device.address}")
            processOutgoingQueue()
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            val value = characteristic.value ?: return
            processIncomingTxPacket(gatt, characteristic, value)
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            processIncomingTxPacket(gatt, characteristic, value)
        }

        private fun processIncomingTxPacket(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == TX_CHAR_UUID) {
                _uiState.update { it.copy(metrics = it.metrics.copy(packetsReceived = it.metrics.packetsReceived + 1)) }
                val reconstructedMsg = framer.processIncomingPacket(value)
                if (reconstructedMsg != null) {
                    handleIncomingMessage(reconstructedMsg, gatt.device)
                }
            }
        }
    }

    // =========================================================================
    // BIDIRECTIONAL TRANSMISSION & RETRY
    // =========================================================================

    /**
     * Sends a V2V message across the active BLE link.
     */
    fun sendMessage(message: V2vMessage) {
        val mtu = _uiState.value.negotiatedMtu
        val maxPacketSize = (mtu - 3).coerceIn(20, 509)
        val packets = framer.frameMessage(message, maxPacketSize)

        scope.launch {
            dispatchPackets(packets)

            _uiState.update {
                it.copy(
                    lastMessageSent = message,
                    metrics = it.metrics.copy(
                        messagesSent = it.metrics.messagesSent + 1,
                        packetsSent = it.metrics.packetsSent + packets.size
                    )
                )
            }

            if (message.messageType == V2vMessageType.HAZARD_ALERT.name) {
                startAckWait(message)
            }
        }
    }

    private suspend fun dispatchPackets(packets: List<ByteArray>) {
        for (packet in packets) {
            // Case 1: If we have an active Client GATT connection, write to RX characteristic
            val client = clientGatt
            val rxChar = rxCharacteristic
            if (client != null && rxChar != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    client.writeCharacteristic(rxChar, packet, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
                } else {
                    @Suppress("DEPRECATION")
                    rxChar.value = packet
                    rxChar.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                    @Suppress("DEPRECATION")
                    client.writeCharacteristic(rxChar)
                }
                delay(15L) // Inter-packet pacing
                continue
            }

            // Case 2: If we are acting as Server to a connected Central, send notification on TX characteristic
            val server = gattServer
            val central = connectedCentralDevice
            if (server != null && central != null) {
                val service = server.getService(SERVICE_UUID)
                val txChar = service?.getCharacteristic(TX_CHAR_UUID)
                if (txChar != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        server.notifyCharacteristicChanged(central, txChar, false, packet)
                    } else {
                        @Suppress("DEPRECATION")
                        txChar.value = packet
                        @Suppress("DEPRECATION")
                        server.notifyCharacteristicChanged(central, txChar, false)
                    }
                    delay(15L)
                }
            }
        }
    }

    private fun startAckWait(message: V2vMessage) {
        retryJob?.cancel()
        pendingAckMessage = message
        pendingAckTimestampMs = System.currentTimeMillis()

        retryJob = scope.launch {
            var retries = 0
            while (retries < MAX_RETRY_COUNT) {
                delay(ACK_TIMEOUT_MS)
                if (pendingAckMessage == null) break // ACK received!

                retries++
                Log.w(TAG, "V2V ACK timeout for ${message.messageId}. Retry $retries/$MAX_RETRY_COUNT")
                val mtu = _uiState.value.negotiatedMtu
                val packets = framer.frameMessage(message, (mtu - 3).coerceIn(20, 509))
                dispatchPackets(packets)
            }
            if (pendingAckMessage != null) {
                val timedOutMsg = pendingAckMessage
                Log.e(TAG, "V2V Alert ${message.messageId} reached maximum retry limit ($MAX_RETRY_COUNT). Delivery unconfirmed.")
                pendingAckMessage = null

                synchronized(outgoingQueue) {
                    outgoingQueue.removeAll { it.messageId == timedOutMsg?.messageId }
                }

                if (timedOutMsg != null && database != null) {
                    scope.launch {
                        database.updateV2vStatus(
                            clientId = timedOutMsg.eventId,
                            transmitted = true,
                            acked = false,
                            latencyMs = null
                        )
                    }
                }

                _uiState.update {
                    it.copy(
                        pendingOutgoingMessages = outgoingQueue.toList(),
                        statusMessage = "Delivery Unconfirmed (Max Retries Exceeded)"
                    )
                }

                processOutgoingQueue()
            }
        }
    }

    private fun handleIncomingMessage(message: V2vMessage, remoteDevice: BluetoothDevice) {
        val now = System.currentTimeMillis()

        // 1. Expiry Check
        if (message.isExpired(now)) {
            Log.w(TAG, "Dropped expired V2V message: ${message.messageId}")
            _uiState.update { it.copy(metrics = it.metrics.copy(expiredDropped = it.metrics.expiredDropped + 1)) }
            return
        }

        // 2. Strict Schema Validation
        val validationResult = message.validate()
        if (validationResult.isFailure) {
            Log.e(TAG, "Dropped invalid V2V message ${message.messageId}: ${validationResult.exceptionOrNull()?.message}")
            return
        }

        // 3. Duplicate Check (In-memory + SQLite check)
        var isDuplicate = false
        synchronized(processedMessageIds) {
            if (processedMessageIds.contains(message.messageId) || processedMessageIds.contains(message.eventId)) {
                isDuplicate = true
            }
        }

        if (isDuplicate) {
            Log.i(TAG, "Duplicate V2V message ignored: ${message.messageId} (event: ${message.eventId})")
            _uiState.update { it.copy(metrics = it.metrics.copy(duplicatesDropped = it.metrics.duplicatesDropped + 1)) }
            // Resend ACK so sender stops retry loop
            if (message.messageType == V2vMessageType.HAZARD_ALERT.name) {
                val ack = V2vMessage.createAck(message, localDeviceId)
                scope.launch { sendMessage(ack) }
            }
            return
        }

        synchronized(processedMessageIds) {
            processedMessageIds.add(message.messageId)
            processedMessageIds.add(message.eventId)
            if (processedMessageIds.size > MAX_PROCESSED_HISTORY) {
                val iterator = processedMessageIds.iterator()
                if (iterator.hasNext()) {
                    iterator.next()
                    iterator.remove()
                }
            }
        }

        // 4. Process Message Type
        when (message.messageType) {
            V2vMessageType.ACK.name -> {
                Log.i(TAG, "Received ACK for reference: ${message.acknowledgementReference}")
                var latency: Long? = null
                var ackedMessage: V2vMessage? = null

                if (pendingAckMessage?.messageId == message.acknowledgementReference) {
                    latency = now - pendingAckTimestampMs
                    ackedMessage = pendingAckMessage
                    pendingAckMessage = null
                    retryJob?.cancel()

                    synchronized(outgoingQueue) {
                        outgoingQueue.removeAll { it.messageId == ackedMessage?.messageId }
                    }

                    if (ackedMessage != null && database != null) {
                        val eventId = ackedMessage.eventId
                        val measuredLatency = latency
                        scope.launch {
                            database.updateV2vStatus(
                                clientId = eventId,
                                transmitted = true,
                                acked = true,
                                latencyMs = measuredLatency
                            )
                        }
                    }
                }

                _uiState.update {
                    val updatedSent = if (ackedMessage != null && !it.sentMessages.any { m -> m.messageId == ackedMessage.messageId }) {
                        listOf(ackedMessage) + it.sentMessages
                    } else it.sentMessages

                    it.copy(
                        lastAckReceived = message,
                        sentMessages = updatedSent,
                        pendingOutgoingMessages = outgoingQueue.toList(),
                        metrics = it.metrics.copy(
                            acksReceived = it.metrics.acksReceived + 1,
                            lastRoundTripLatencyMs = latency ?: it.metrics.lastRoundTripLatencyMs
                        ),
                        statusMessage = "ACK Received! RTT: ${latency ?: 0} ms"
                    )
                }

                // Process next message in outgoing queue
                processOutgoingQueue()
            }

            V2vMessageType.HAZARD_ALERT.name -> {
                Log.i(TAG, "Received Hazard Alert: ${message.eventType} (Sev: ${message.severity}) from ${message.senderDeviceId}")

                // Evaluate Geographic Relevance against receiver GPS
                val relevance = V2vLocationRelevance.evaluateRelevance(
                    hazardLat = message.latitude,
                    hazardLon = message.longitude,
                    hazardGpsAccuracyM = message.gpsAccuracyM,
                    receiverLat = receiverLat,
                    receiverLon = receiverLon,
                    receiverGpsAccuracyM = receiverAccuracyM
                )

                val entity = V2vReceivedWarningEntity.fromV2vMessage(
                    msg = message,
                    distanceMeters = relevance.distanceMeters,
                    relativeBearingDeg = relevance.relativeBearingDeg,
                    relevanceStatus = relevance.relevanceDescription
                )

                // Persist to local SQLite database BEFORE sending ACK
                scope.launch {
                    var persisted = false
                    try {
                        if (database != null) {
                            persisted = database.insertReceivedWarning(entity)
                            Log.i(TAG, "Persisted direct V2V hazard alert ${message.eventId} to SQLite: $persisted")
                        } else {
                            persisted = true
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to persist direct V2V hazard alert ${message.eventId} to SQLite; withholding ACK", e)
                        persisted = false
                    }

                    if (persisted) {
                        // Send ACK back to sender ONLY AFTER SQLite persistence has completed successfully
                        val ack = V2vMessage.createAck(message, localDeviceId)
                        sendMessage(ack)
                        Log.i(TAG, "Dispatched V2V ACK for ${message.eventId} after SQLite persistence confirmed.")
                    } else {
                        Log.e(TAG, "Suppressed V2V ACK for ${message.eventId}: SQLite persistence did not succeed.")
                    }

                    _uiState.update {
                        val updatedEntities = listOf(entity) + it.receivedWarningEntities
                        val updatedList = listOf(message) + it.receivedWarnings
                        it.copy(
                            lastMessageReceived = message,
                            receivedWarningEntities = updatedEntities.take(50),
                            receivedWarnings = updatedList.take(50),
                            metrics = it.metrics.copy(messagesReceived = it.metrics.messagesReceived + 1),
                            statusMessage = "Hazard Alert Received: ${message.eventType} (${relevance.relevanceDescription})"
                        )
                    }
                }
            }

            else -> {
                _uiState.update {
                    it.copy(
                        lastMessageReceived = message,
                        metrics = it.metrics.copy(messagesReceived = it.metrics.messagesReceived + 1)
                    )
                }
            }
        }
    }
}
