package com.example.roadintelligence.v2v

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Standard V2V Message Types.
 */
enum class V2vMessageType {
    HAZARD_ALERT,
    ACK,
    HEARTBEAT,
    CONNECTION_STATUS
}

/**
 * Canonical BuildX Direct V2V Message Contract.
 *
 * Strict units:
 * - Latitude / Longitude: WGS84 Decimal Degrees
 * - Speed: Metres per second (m/s)
 * - GPS Accuracy: Metres (m)
 * - Course Over Ground (COG): Direction of physical travel [0, 360) or null when stationary/unreliable
 * - Device Heading: Physical device compass orientation [0, 360) or null when uncalibrated
 * - Timestamps: UTC Milliseconds since epoch
 * - Priority: 1 = Critical Safety, 2 = High-Priority Hazard, 3 = Normal Telemetry/Update
 */
@Serializable
data class V2vMessage(
    @SerialName("protocol_version") val protocolVersion: Int = CURRENT_PROTOCOL_VERSION,
    @SerialName("message_id") val messageId: String = UUID.randomUUID().toString(),
    @SerialName("sender_device_id") val senderDeviceId: String,
    @SerialName("event_id") val eventId: String = UUID.randomUUID().toString(),
    @SerialName("event_type") val eventType: String,
    @SerialName("latitude") val latitude: Double,
    @SerialName("longitude") val longitude: Double,
    @SerialName("gps_accuracy_m") val gpsAccuracyM: Float,
    @SerialName("speed_mps") val speedMps: Float,
    @SerialName("course_over_ground_deg") val courseOverGroundDeg: Float? = null,
    @SerialName("device_heading_deg") val deviceHeadingDeg: Float? = null,
    @SerialName("severity") val severity: Double,
    @SerialName("confidence") val confidence: Double,
    @SerialName("created_at_utc") val createdAtUtc: Long = System.currentTimeMillis(),
    @SerialName("expires_at_utc") val expiresAtUtc: Long = System.currentTimeMillis() + DEFAULT_TTL_MS,
    @SerialName("sequence_number") val sequenceNumber: Long = 0L,
    @SerialName("priority") val priority: Int = 2,
    @SerialName("message_type") val messageType: String = V2vMessageType.HAZARD_ALERT.name,
    @SerialName("acknowledgement_reference") val acknowledgementReference: String? = null
) {
    companion object {
        const val CURRENT_PROTOCOL_VERSION = 1
        const val DEFAULT_TTL_MS = 30_000L // 30 seconds default validity for dynamic road hazards

        // Priority 1: Critical safety messages (Sudden braking, Immediate collision risk, Critical road obstruction, ACKs)
        const val PRIORITY_CRITICAL_SAFETY = 1
        // Priority 2: High-priority road hazards (Potholes ahead, Major speed breakers, Serious road damage)
        const val PRIORITY_HIGH_HAZARD = 2
        // Priority 3: Normal updates (Vehicle telemetry, General location updates)
        const val PRIORITY_NORMAL_UPDATE = 3

        val jsonSerializer = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            isLenient = true
        }

        fun fromJson(jsonStr: String): V2vMessage {
            return jsonSerializer.decodeFromString(serializer(), jsonStr)
        }

        fun determineDefaultPriority(eventType: String, messageType: String = V2vMessageType.HAZARD_ALERT.name, severity: Double = 0.5): Int {
            if (messageType == V2vMessageType.ACK.name) return PRIORITY_CRITICAL_SAFETY
            val upper = eventType.uppercase()
            return when {
                upper.contains("BRAKE") || upper.contains("COLLISION") || upper.contains("CRITICAL") || severity >= 0.85 -> PRIORITY_CRITICAL_SAFETY
                upper.contains("POTHOLE") || upper.contains("BREAKER") || upper.contains("DAMAGE") || upper.contains("ACCIDENT") -> PRIORITY_HIGH_HAZARD
                else -> PRIORITY_NORMAL_UPDATE
            }
        }

        fun createAck(originalMessage: V2vMessage, responderDeviceId: String): V2vMessage {
            val now = System.currentTimeMillis()
            return V2vMessage(
                protocolVersion = CURRENT_PROTOCOL_VERSION,
                messageId = UUID.randomUUID().toString(),
                senderDeviceId = responderDeviceId,
                eventId = originalMessage.eventId,
                eventType = "ACK",
                latitude = originalMessage.latitude,
                longitude = originalMessage.longitude,
                gpsAccuracyM = originalMessage.gpsAccuracyM,
                speedMps = originalMessage.speedMps,
                courseOverGroundDeg = null,
                deviceHeadingDeg = null,
                severity = 0.0,
                confidence = 1.0,
                createdAtUtc = now,
                expiresAtUtc = now + 10_000L,
                sequenceNumber = originalMessage.sequenceNumber,
                priority = PRIORITY_CRITICAL_SAFETY,
                messageType = V2vMessageType.ACK.name,
                acknowledgementReference = originalMessage.messageId
            )
        }
    }

    fun toJson(): String {
        return jsonSerializer.encodeToString(this)
    }

    /**
     * Strict contract validation.
     */
    fun validate(): Result<Unit> {
        if (protocolVersion != CURRENT_PROTOCOL_VERSION) {
            return Result.failure(IllegalArgumentException("Unsupported protocol version: $protocolVersion (expected $CURRENT_PROTOCOL_VERSION)"))
        }
        if (messageId.isBlank()) {
            return Result.failure(IllegalArgumentException("message_id cannot be blank"))
        }
        if (senderDeviceId.isBlank()) {
            return Result.failure(IllegalArgumentException("sender_device_id cannot be blank"))
        }
        if (latitude < -90.0 || latitude > 90.0) {
            return Result.failure(IllegalArgumentException("latitude out of range [-90, 90]: $latitude"))
        }
        if (longitude < -180.0 || longitude > 180.0) {
            return Result.failure(IllegalArgumentException("longitude out of range [-180, 180]: $longitude"))
        }
        if (gpsAccuracyM < 0.0f) {
            return Result.failure(IllegalArgumentException("gps_accuracy_m cannot be negative: $gpsAccuracyM"))
        }
        if (speedMps < 0.0f) {
            return Result.failure(IllegalArgumentException("speed_mps cannot be negative: $speedMps"))
        }
        if (courseOverGroundDeg != null && (courseOverGroundDeg < 0.0f || courseOverGroundDeg >= 360.0f)) {
            return Result.failure(IllegalArgumentException("course_over_ground_deg out of range [0, 360): $courseOverGroundDeg"))
        }
        if (deviceHeadingDeg != null && (deviceHeadingDeg < 0.0f || deviceHeadingDeg >= 360.0f)) {
            return Result.failure(IllegalArgumentException("device_heading_deg out of range [0, 360): $deviceHeadingDeg"))
        }
        if (severity < 0.0 || severity > 1.0) {
            return Result.failure(IllegalArgumentException("severity out of range [0.0, 1.0]: $severity"))
        }
        if (confidence < 0.0 || confidence > 1.0) {
            return Result.failure(IllegalArgumentException("confidence out of range [0.0, 1.0]: $confidence"))
        }
        if (expiresAtUtc <= createdAtUtc) {
            return Result.failure(IllegalArgumentException("expires_at_utc ($expiresAtUtc) must be greater than created_at_utc ($createdAtUtc)"))
        }
        if (messageType == V2vMessageType.ACK.name && acknowledgementReference.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("ACK message must specify acknowledgement_reference"))
        }
        return Result.success(Unit)
    }

    /**
     * Checks if the message has passed its expiration time.
     */
    fun isExpired(currentUtcMs: Long = System.currentTimeMillis()): Boolean {
        return currentUtcMs >= expiresAtUtc
    }

    /**
     * Validates temporal freshness with bounded clock skew tolerance.
     */
    fun isFresh(currentUtcMs: Long = System.currentTimeMillis(), maxClockSkewMs: Long = 10_000L): Boolean {
        // Discard messages timestamped in the distant future (clock discrepancy)
        if (createdAtUtc > currentUtcMs + maxClockSkewMs) {
            return false
        }
        return !isExpired(currentUtcMs)
    }
}
