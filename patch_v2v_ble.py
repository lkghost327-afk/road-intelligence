path_ble = r'C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\v2v\V2vBleManager.kt'
with open(path_ble, 'r', encoding='utf-8') as f:
    text_ble = f.read()

# 1. Update onScanResult deduplication & pruning in V2vBleManager.kt
old_scan_result = """        override fun onScanResult(callbackType: Int, result: ScanResult) {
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
            }"""

new_scan_result = """        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device ?: return
            val rawName = result.scanRecord?.deviceName ?: device.name
            val name = if (!rawName.isNullOrBlank()) rawName else "BuildX Peer"
            val rssi = result.rssi
            val now = System.currentTimeMillis()

            _uiState.update { state ->
                // 1. Prune stale peers not heard from in > 15 seconds
                val activePeers = state.discoveredPeers.filter { (now - it.lastSeenUtcMs) < 15_000L }.toMutableList()

                // 2. Deduplicate: match by deviceAddress OR match by distinct non-generic deviceName (prevents RPA rotation clones)
                val existingIndex = activePeers.indexOfFirst {
                    it.deviceAddress == device.address ||
                    (name != "BuildX Peer" && it.deviceName == name)
                }

                val updatedPeer = V2vPeer(
                    deviceAddress = device.address, // Update to latest active RPA MAC
                    deviceName = name,
                    rssi = rssi,
                    lastSeenUtcMs = now
                )

                if (existingIndex >= 0) {
                    activePeers[existingIndex] = updatedPeer
                } else {
                    activePeers.add(updatedPeer)
                }
                state.copy(discoveredPeers = activePeers)
            }"""

if old_scan_result in text_ble:
    text_ble = text_ble.replace(old_scan_result, new_scan_result)
    print("Updated onScanResult deduplication and pruning in V2vBleManager.kt")
else:
    print("old_scan_result not found!")

# 2. Update connectToPeer in V2vBleManager.kt
old_connect = """    fun connectToPeer(peerAddress: String) {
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
    }"""

new_connect = """    fun connectToPeer(peerAddress: String) {
        val device = bluetoothAdapter?.getRemoteDevice(peerAddress) ?: return
        val devName = device.name ?: peerAddress
        Log.i(TAG, "connectToPeer: initiating connection to $devName at $peerAddress")

        // 1. CRITICAL: Stop scanning before connectGatt to eliminate BLE radio collisions / GATT 133
        try {
            scanner?.stopScan(scanCallback)
        } catch (e: Exception) {
            Log.w(TAG, "Error pausing scanner before connectGatt", e)
        }

        // 2. Disconnect any prior GATT client session
        disconnectGatt()

        // 3. Update UI state immediately so user sees 'Connecting...' feedback
        _uiState.update {
            it.copy(
                connectionState = V2vConnectionState.CONNECTING,
                connectedPeerAddress = peerAddress,
                connectedPeerName = devName,
                statusMessage = "Connecting to $devName..."
            )
        }

        scope.launch(Dispatchers.IO) {
            try {
                // Brief pause to allow Bluetooth controller stack to finish scan shutdown
                delay(150L)
                clientGatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    device.connectGatt(context, false, clientGattCallback, BluetoothDevice.TRANSPORT_LE)
                } else {
                    device.connectGatt(context, false, clientGattCallback)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error connecting GATT to peer", e)
                _uiState.update {
                    it.copy(
                        connectionState = V2vConnectionState.DISCONNECTED,
                        connectedPeerAddress = null,
                        statusMessage = "Connection Error: ${e.message}"
                    )
                }
                // Resume scanning on failure
                if (_uiState.value.isScanning) {
                    startScanning()
                }
            }
        }
    }"""

if old_connect in text_ble:
    text_ble = text_ble.replace(old_connect, new_connect)
    print("Updated connectToPeer in V2vBleManager.kt")
else:
    print("old_connect not found!")

# 3. Update STATE_DISCONNECTED in clientGattCallback
old_disc = """            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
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
            }"""

new_disc = """            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                disconnectGatt()
                _uiState.update {
                    it.copy(
                        connectionState = if (it.isAdvertising) V2vConnectionState.ADVERTISING else V2vConnectionState.DISCONNECTED,
                        connectedPeerAddress = null,
                        connectedPeerName = null,
                        negotiatedMtu = 23,
                        statusMessage = if (status == 0) "Peer Disconnected" else "Connection Failed (code $status)"
                    )
                }
                // Resume scanning if scanning was active
                if (_uiState.value.isScanning) {
                    scope.launch {
                        delay(400L)
                        startScanning()
                    }
                }
            }"""

if old_disc in text_ble:
    text_ble = text_ble.replace(old_disc, new_disc)
    print("Updated STATE_DISCONNECTED handler in V2vBleManager.kt")
else:
    print("old_disc not found!")

with open(path_ble, 'w', encoding='utf-8') as f:
    f.write(text_ble)
print("Finished patching V2vBleManager.kt")
