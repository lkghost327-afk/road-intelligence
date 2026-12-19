import sys

file_path = r'C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\v2v\V2vBleManager.kt'
with open(file_path, 'r', encoding='utf-8') as f:
    content = f.read()

# Normalize newlines temporarily
has_crlf = '\r\n' in content
content = content.replace('\r\n', '\n')

# 1. Import SystemClock
if 'import android.os.SystemClock' not in content:
    content = content.replace(
        'import android.os.ParcelUuid\nimport android.util.Log',
        'import android.os.ParcelUuid\nimport android.os.SystemClock\nimport android.util.Log'
    )

# 2. Add pendingAckTimestampNanos
if 'pendingAckTimestampNanos' not in content:
    content = content.replace(
        'private var pendingAckTimestampMs: Long = 0L',
        'private var pendingAckTimestampMs: Long = 0L\n    private var pendingAckTimestampNanos: Long = 0L'
    )

# 3. startAckWait
if 'pendingAckTimestampNanos = SystemClock.elapsedRealtimeNanos()' not in content:
    content = content.replace(
        'pendingAckTimestampMs = System.currentTimeMillis()',
        'pendingAckTimestampMs = System.currentTimeMillis()\n        pendingAckTimestampNanos = SystemClock.elapsedRealtimeNanos()'
    )

# 4. In ACK handler
old_ack = """                if (pendingAckMessage?.messageId == message.acknowledgementReference) {
                    latency = now - pendingAckTimestampMs"""
new_ack = """                if (pendingAckMessage?.messageId == message.acknowledgementReference) {
                    val rttNanos = SystemClock.elapsedRealtimeNanos() - pendingAckTimestampNanos
                    latency = (rttNanos / 1_000_000L).coerceAtLeast(1L)
                    val rttMsDouble = rttNanos / 1_000_000.0
                    Log.i(TAG, "Received ACK for reference: ${message.acknowledgementReference}. Sender-measured RTT: ${String.format(java.util.Locale.US, \"%.2f\", rttMsDouble)} ms")"""
content = content.replace(old_ack, new_ack)

# 5. In HAZARD_ALERT handler (measure persistence and ACK dispatch)
old_hazard = """                // Persist to local SQLite database BEFORE sending ACK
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
                        Log.i(TAG, "Dispatched V2V ACK for ${message.eventId} after SQLite persistence confirmed.")"""

new_hazard = """                // Persist to local SQLite database BEFORE sending ACK
                scope.launch {
                    val tReceiveNs = SystemClock.elapsedRealtimeNanos()
                    var persisted = false
                    try {
                        if (database != null) {
                            persisted = database.insertReceivedWarning(entity)
                            val tPersistNs = SystemClock.elapsedRealtimeNanos()
                            val persistMs = (tPersistNs - tReceiveNs) / 1_000_000.0
                            Log.i(TAG, "Persisted direct V2V hazard alert ${message.eventId} to SQLite: $persisted (persistence latency: ${String.format(java.util.Locale.US, \"%.2f\", persistMs)} ms)")
                        } else {
                            persisted = true
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to persist direct V2V hazard alert ${message.eventId} to SQLite; withholding ACK", e)
                        persisted = false
                    }

                    if (persisted) {
                        // Send ACK back to sender ONLY AFTER SQLite persistence has completed successfully
                        val tAckStartNs = SystemClock.elapsedRealtimeNanos()
                        val ack = V2vMessage.createAck(message, localDeviceId)
                        sendMessage(ack)
                        val tAckEndNs = SystemClock.elapsedRealtimeNanos()
                        val ackDispatchMs = (tAckEndNs - tAckStartNs) / 1_000_000.0
                        Log.i(TAG, "Dispatched V2V ACK for ${message.eventId} after SQLite persistence confirmed (ACK dispatch duration: ${String.format(java.util.Locale.US, \"%.2f\", ackDispatchMs)} ms).")"""
content = content.replace(old_hazard, new_hazard)

if has_crlf:
    content = content.replace('\n', '\r\n')

with open(file_path, 'w', encoding='utf-8') as f:
    f.write(content)
print("Successfully applied monotonic clock updates to V2vBleManager.kt!")
