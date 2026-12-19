package com.example.roadintelligence.data.local

/**
 * High-frequency motion sensor observation associated with a specific road hazard event.
 */
data class SensorObservationEntity(
    val id: Long = 0L,
    val eventClientEventId: String,
    val timestampUtcMs: Long,
    val rawAccelX: Float,
    val rawAccelY: Float,
    val rawAccelZ: Float,
    val linearAccelZ: Float,
    val gyroX: Float,
    val gyroY: Float,
    val gyroZ: Float
)

/**
 * Media evidence metadata for an event (photograph crop or short video clip).
 */
data class EvidenceMetadataEntity(
    val eventClientEventId: String,
    val localFilePath: String,
    val contentType: String = "image/jpeg",
    val fileSizeBytes: Long,
    val uploadUrl: String? = null,
    val isUploadedToMinio: Boolean = false
)
