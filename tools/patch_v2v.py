with open(r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\v2v\V2vBleManager.kt", "r", encoding="utf-8") as f:
    text = f.read()

# 1. Add property
target_prop = "private var receiverAccuracyM: Float? = null\n"
repl_prop = "private var receiverAccuracyM: Float? = null\n\n    var onHazardAlertReceived: ((com.example.roadintelligence.data.local.V2vReceivedWarningEntity) -> Unit)? = null\n"
if target_prop in text:
    text = text.replace(target_prop, repl_prop, 1)

# 2. Update enqueueOutgoingHazard
old_enqueue = """    fun enqueueOutgoingHazard(message: V2vMessage) {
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
    }"""

new_enqueue = """    fun enqueueOutgoingHazard(message: V2vMessage) {
        synchronized(outgoingQueue) {
            if (outgoingQueue.any { it.messageId == message.messageId || it.eventId == message.eventId }) {
                Log.i(TAG, "Message ${message.messageId} already in outgoing queue; ignoring duplicate enqueue.")
                return
            }
            // Priority 3 Coalescing: Discard older non-critical telemetry updates from same sender
            if (message.priority >= 3) {
                outgoingQueue.removeAll { it.priority >= 3 && it.senderDeviceId == message.senderDeviceId }
            }
            outgoingQueue.add(message)
            // Priority-first ordering (1 = Critical Safety, 2 = High Hazard, 3 = Normal Telemetry)
            outgoingQueue.sortWith(compareBy<V2vMessage> { it.priority }.thenBy { it.createdAtUtc })
        }
        _uiState.update { it.copy(pendingOutgoingMessages = outgoingQueue.toList()) }
        Log.i(TAG, "Enqueued outgoing V2V message: ${message.eventType} [P${message.priority}] (ID: ${message.messageId}). Queue depth: ${outgoingQueue.size}")
        processOutgoingQueue()
    }"""

if old_enqueue in text:
    text = text.replace(old_enqueue, new_enqueue, 1)
else:
    print("Warning: old_enqueue not matched")

# 3. Add onMtuChanged to gattServerCallback
old_desc = """        override fun onDescriptorWriteRequest(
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
        }"""

new_desc = """        override fun onDescriptorWriteRequest(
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

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            Log.i(TAG, "GATT Server onMtuChanged: negotiated ATT MTU=$mtu bytes for device=${device.address}")
            _uiState.update { it.copy(negotiatedMtu = mtu) }
        }"""

if old_desc in text:
    text = text.replace(old_desc, new_desc, 1)
else:
    print("Warning: old_desc not matched")

# 4. Update dispatchPackets
old_dispatch = """    private suspend fun dispatchPackets(packets: List<ByteArray>) {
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
    }"""

new_dispatch = """    private suspend fun dispatchPackets(packets: List<ByteArray>) {
        for (i in packets.indices) {
            val packet = packets[i]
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
                if (i < packets.size - 1) {
                    delay(2L) // 2ms between multi-fragment packets (0ms when single packet)
                }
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
                    if (i < packets.size - 1) {
                        delay(2L)
                    }
                }
            }
        }
    }"""

if old_dispatch in text:
    text = text.replace(old_dispatch, new_dispatch, 1)
else:
    print("Warning: old_dispatch not matched")

# 5. Immediate observer hook in handleIncomingMessage
old_hook = 'Log.i(TAG, "Dispatched V2V ACK for ${message.eventId} after SQLite persistence confirmed.")'
new_hook = '''Log.i(TAG, "Dispatched V2V ACK for ${message.eventId} after SQLite persistence confirmed.")
                        // Immediate observer callback to AheadHazardEngine without waiting for 1 Hz GPS tick
                        onHazardAlertReceived?.invoke(entity)'''

if old_hook in text:
    text = text.replace(old_hook, new_hook, 1)
else:
    print("Warning: old_hook not matched")

with open(r"C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\v2v\V2vBleManager.kt", "w", encoding="utf-8") as f:
    f.write(text)

print("V2vBleManager.kt patched successfully!")
