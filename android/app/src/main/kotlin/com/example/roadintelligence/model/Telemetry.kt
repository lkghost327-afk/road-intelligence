package com.example.roadintelligence.model

import com.example.roadintelligence.location.MotionState

/**
 * High-frequency automotive telemetry snapshot combining GNSS/GPS position,
 * stabilized course-over-ground, IMU angular velocity rates, and device orientation.
 */
data class TelemetrySnapshot(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float? = null,
    val speedKmh: Float? = null,                  // Displayed speed: 0.0 when stationary
    val bearingDegrees: Float? = null,            // Live Course Over Ground (null when stationary)
    val altitudeMeters: Double? = null,

    // Accelerometer readings (m/s²)
    val accelX: Float = 0.0f,
    val accelY: Float = 0.0f,
    val accelZ: Float = 9.81f,
    val linearAccelZ: Float = 0.0f,

    // Gyroscope angular velocity rates (rad/s) — distinct from orientation angles
    val gyroRateX: Float = 0.0f,                  // Angular rate around device X axis
    val gyroRateY: Float = 0.0f,                  // Angular rate around device Y axis
    val gyroRateZ: Float = 0.0f,                  // Angular rate around device Z axis

    // Device physical orientation angles (derived from Rotation Vector sensor fusion)
    val deviceHeadingDegrees: Float? = null,      // Compass Azimuth relative to North [0, 360)
    val devicePitchDegrees: Float? = null,        // Forward/backward tilt angle in degrees
    val deviceRollDegrees: Float? = null,         // Lateral tilt angle in degrees

    // Diagnostic stabilization metrics
    val motionState: MotionState = MotionState.UNKNOWN,
    val rawSpeedMps: Float? = null,
    val speedAccuracyMps: Float? = null,
    val courseOverGroundDegrees: Float? = null,
    val lastTrustedCourseDegrees: Float? = null,
    val lastTrustedCourseTimestampUtcMs: Long? = null,
    val rawBearingDegrees: Float? = null,
    val bearingAccuracyDegrees: Float? = null,
    val locationAgeMs: Long = 0L,
    val locationProvider: String = "fused",
    val hasSpeed: Boolean = false,
    val hasBearing: Boolean = false,
    val isSpeedTrusted: Boolean = false,
    val isCourseTrusted: Boolean = false,

    val timestampUtcMs: Long = System.currentTimeMillis()
) {
    // Backward compatibility accessors for existing tests and components
    val gyroX: Float get() = gyroRateX
    val gyroY: Float get() = gyroRateY
    val gyroZ: Float get() = gyroRateZ
}
