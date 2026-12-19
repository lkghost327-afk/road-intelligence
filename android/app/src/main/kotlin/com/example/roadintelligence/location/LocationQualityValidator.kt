package com.example.roadintelligence.location

data class GpsLocationData(
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double? = null,
    val horizontalAccuracyMeters: Float? = null,
    val verticalAccuracyMeters: Float? = null,
    val speedKmh: Float? = null,
    val speedAccuracyMps: Float? = null,
    val bearingDegrees: Float? = null,
    val bearingAccuracyDegrees: Float? = null,
    val elapsedRealtimeNs: Long,
    val timestampUtcMs: Long,
    val isQualityAcceptable: Boolean = true,
    val isStale: Boolean = false,
    val provider: String = "fused",
    // Stabilised motion filter outputs
    val motionState: MotionState = MotionState.UNKNOWN,
    val rawSpeedMps: Float? = null,
    val rawBearingDegrees: Float? = null,
    val courseOverGroundDegrees: Float? = null,
    val lastTrustedCourseDegrees: Float? = null,
    val lastTrustedCourseTimestampUtcMs: Long? = null,
    val hasSpeed: Boolean = false,
    val hasBearing: Boolean = false,
    val isSpeedTrusted: Boolean = false,
    val isCourseTrusted: Boolean = false,
    val locationAgeMs: Long = 0L
)

object LocationQualityValidator {

    private const val MAX_ACCEPTABLE_HORIZONTAL_ACCURACY_METERS = 50.0f
    private const val STALE_THRESHOLD_NANOS = 5_000_000_000L // 5 seconds

    sealed interface ValidationResult {
        object Valid : ValidationResult
        data class Rejected(val reason: String) : ValidationResult
        data class Degraded(val reason: String) : ValidationResult
    }

    fun validate(
        latitude: Double,
        longitude: Double,
        horizontalAccuracyMeters: Float?,
        elapsedRealtimeNs: Long,
        currentElapsedRealtimeNs: Long
    ): ValidationResult {
        // Range check
        if (latitude < -90.0 || latitude > 90.0) {
            return ValidationResult.Rejected("Latitude out of range [-90, 90]: $latitude")
        }
        if (longitude < -180.0 || longitude > 180.0) {
            return ValidationResult.Rejected("Longitude out of range [-180, 180]: $longitude")
        }

        // Null Island check (0.0, 0.0)
        if (latitude == 0.0 && longitude == 0.0) {
            return ValidationResult.Rejected("Coordinates at Null Island (0.0, 0.0)")
        }

        // Stale fix check
        val ageNanos = currentElapsedRealtimeNs - elapsedRealtimeNs
        if (ageNanos > STALE_THRESHOLD_NANOS) {
            return ValidationResult.Degraded("Stale location reading: age ${ageNanos / 1_000_000} ms")
        }

        // Accuracy check
        if (horizontalAccuracyMeters == null || horizontalAccuracyMeters > MAX_ACCEPTABLE_HORIZONTAL_ACCURACY_METERS) {
            return ValidationResult.Degraded(
                "Degraded horizontal accuracy: ${horizontalAccuracyMeters ?: "null"}m (threshold: ${MAX_ACCEPTABLE_HORIZONTAL_ACCURACY_METERS}m)"
            )
        }

        return ValidationResult.Valid
    }
}
