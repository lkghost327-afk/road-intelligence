file_path = r'C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\v2v\V2vBleManager.kt'
with open(file_path, 'r', encoding='utf-8') as f:
    c = f.read()

has_crlf = '\r\n' in c
c = c.replace('\r\n', '\n')

# 1. Add CCCD descriptor to txChar
old_tx_char = """            // TX Characteristic (Server Notifies)
            val txChar = BluetoothGattCharacteristic(
                TX_CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_READ
            )

            service.addCharacteristic(rxChar)
            service.addCharacteristic(txChar)"""

new_tx_char = """            // TX Characteristic (Server Notifies)
            val txChar = BluetoothGattCharacteristic(
                TX_CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_READ
            )
            val cccd = BluetoothGattDescriptor(
                CCCD_UUID,
                BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE
            )
            txChar.addDescriptor(cccd)

            service.addCharacteristic(rxChar)
            service.addCharacteristic(txChar)"""

c = c.replace(old_tx_char, new_tx_char)

# 2. Update onDescriptorWriteRequest to save value and log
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
            descriptor.value = value
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
            }
            Log.i(TAG, "GATT Server descriptor written on ${descriptor.uuid} by ${device.address}: ${value.contentToString()}")
        }"""

c = c.replace(old_desc, new_desc)

# 3. In dispatchPackets, log notifyCharacteristicChanged
old_notify = """                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        server.notifyCharacteristicChanged(central, txChar, false, packet)
                    } else {
                        @Suppress("DEPRECATION")
                        txChar.value = packet
                        @Suppress("DEPRECATION")
                        server.notifyCharacteristicChanged(central, txChar, false)
                    }"""

new_notify = """                    val sent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        server.notifyCharacteristicChanged(central, txChar, false, packet) == android.bluetooth.BluetoothStatusCodes.SUCCESS
                    } else {
                        @Suppress("DEPRECATION")
                        txChar.value = packet
                        @Suppress("DEPRECATION")
                        server.notifyCharacteristicChanged(central, txChar, false)
                    }
                    Log.i(TAG, "Server notifyCharacteristicChanged sent=$sent to ${central.address}")"""

c = c.replace(old_notify, new_notify)

if has_crlf:
    c = c.replace('\n', '\r\n')

with open(file_path, 'w', encoding='utf-8') as f:
    f.write(c)

print("Successfully injected CCCD descriptor and notify logging!")
