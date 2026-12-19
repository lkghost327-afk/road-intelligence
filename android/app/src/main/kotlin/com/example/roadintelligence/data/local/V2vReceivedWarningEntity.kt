package com.example.roadintelligence.data.local

import com.example.roadintelligence.v2v.V2vMessage

/**
 * Database entity representing a direct V2V hazard warning received from a nearby peer.
 * Persisted in the local SQLite database to guarantee survival across application restarts
 * and prevent duplicate processing.
 */
data class V2vReceivedWarningEntity(
    val messageId: String,
    val eventId: String,
    val senderDeviceId: String,
    val eventType: String,
    val latitude: Double,
    val longitude: Double,
    val gpsAccuracyM: Float,
    val speedMps: Float,
    val courseOverGroundDeg: Float?,
    val deviceHeadingDeg: Float?,
    val severity: Double,
    val confidence: Double,
    val isDiagnostic: Boolean,
    val createdAtUtc: Long,
    val expiresAtUtc: Long,
    val receivedAtUtc: Long = System.currentTimeMillis(),
    val distanceMeters: Double? = null,
    val relativeBearingDeg: Float? = null,
    val relevanceStatus: String = "RELEVANT"
) {
    companion object {
        fun fromV2vMessage(
            msg: V2vMessage,
            distanceMeters: Double? = null,
            relativeBearingDeg: Float? = null,
            relevanceStatus: String = "RELEVANT"
        ): V2vReceivedWarningEntity {
            return V2vReceivedWarningEntity(
                messageId = msg.messageId,
                eventId = msg.eventId,
                senderDeviceId = msg.senderDeviceId,
                eventType = msg.eventType,
                latitude = msg.latitude,
                longitude = msg.longitude,
                gpsAccuracyM = msg.gpsAccuracyM,
                speedMps = msg.speedMps,
                courseOverGroundDeg = msg.courseOverGroundDeg,
                deviceHeadingDeg = msg.deviceHeadingDeg,
                severity = msg.severity,
                confidence = msg.confidence,
                isDiagnostic = true, // Explicitly tagged as diagnostic/test
                createdAtUtc = msg.createdAtUtc,
                expiresAtUtc = msg.expiresAtUtc,
                receivedAtUtc = System.currentTimeMillis(),
                distanceMeters = distanceMeters,
                relativeBearingDeg = relativeBearingDeg,
                relevanceStatus = relevanceStatus
            )
        }
    }

    fun toV2vMessage(): V2vMessage {
        return V2vMessage(
            messageId = messageId,
            eventId = eventId,
            senderDeviceId = senderDeviceId,
            eventType = eventType,
            latitude = latitude,
            longitude = longitude,
            gpsAccuracyM = gpsAccuracyM,
            speedMps = speedMps,
            courseOverGroundDeg = courseOverGroundDeg,
            deviceHeadingDeg = deviceHeadingDeg,
            severity = severity,
            confidence = confidence,
            createdAtUtc = createdAtUtc,
            expiresAtUtc = expiresAtUtc
        )
    }
}
