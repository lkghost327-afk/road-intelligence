package com.example.roadintelligence.data.local

/**
 * Local database entity representing a detected or reported road event.
 * Client-generated UUID [clientEventId] ensures idempotent deduplication.
 */
data class RoadEventEntity(
    val clientEventId: String,
    val serverEventId: String? = null,
    val eventType: String,
    val confidence: Double,
    val severity: Double,
    val latitude: Double,
    val longitude: Double,
    val gpsAccuracyM: Float,
    val bearing: Float? = null,
    val timestampUtcMs: Long,
    val uploadStatus: UploadStatus = UploadStatus.PENDING,
    val retryCount: Int = 0,
    val lastAttemptUtcMs: Long? = null,
    val errorMessage: String? = null,
    val hasEvidence: Boolean = false,
    val evidenceS3Key: String? = null,
    val createdAtUtcMs: Long = System.currentTimeMillis(),
    val isDiagnostic: Boolean = true,
    val sourceDeviceId: String = "LOCAL",
    val v2vTransmitted: Boolean = false,
    val v2vAcked: Boolean = false,
    val v2vAckLatencyMs: Long? = null
)
