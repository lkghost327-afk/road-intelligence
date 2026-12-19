package com.example.roadintelligence.data.local

/**
 * Persisted road hazard cache item in local Room/SQLite database.
 * Supports offline map viewing and offline ahead-of-vehicle warning calculation.
 */
data class CachedHazardEntity(
    val hazardId: String,
    val eventType: String,
    val latitude: Double,
    val longitude: Double,
    val status: String = "VERIFIED",
    val riskScore: Int? = 50,
    val riskCategory: String? = "MODERATE",
    val confidence: Double = 0.85,
    val severity: Double = 0.5,
    val gpsUncertaintyM: Float = 5.0f,
    val bearing: Float? = null,
    val reportCount: Int = 1,
    val deviceCount: Int = 1,
    val firstSeenUtcMs: Long = System.currentTimeMillis(),
    val lastSeenUtcMs: Long = System.currentTimeMillis(),
    val cachedAtUtcMs: Long = System.currentTimeMillis(),
    val isDiagnostic: Boolean = false,
    val isSimulated: Boolean = false,
    val source: String = "CAMERA_AI"
)
