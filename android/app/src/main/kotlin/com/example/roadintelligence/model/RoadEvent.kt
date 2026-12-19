package com.example.roadintelligence.model

import java.util.UUID

data class RoadEventUiModel(
    val id: String = UUID.randomUUID().toString(),
    val eventType: String,
    val severity: Double,
    val confidence: Double,
    val latitude: Double,
    val longitude: Double,
    val timestampMs: Long = System.currentTimeMillis(),
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val hasEvidenceMedia: Boolean = false,
    val evidenceS3Key: String? = null
)
