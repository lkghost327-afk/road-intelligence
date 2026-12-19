package com.example.roadintelligence.location

import java.util.Locale

/**
 * Operating motion states identified by the GPS motion filter.
 */
enum class MotionState {
    STATIONARY,
    MOVING,
    UNKNOWN
}

/**
 * Hysteresis and threshold configuration for the GPS motion filter.
 */
data class GpsMotionFilterConfig(
    val stationaryCandidateSpeedMps: Float = 0.5f,        // ~1.8 km/h
    val movingCandidateSpeedMps: Float = 1.5f,            // ~5.4 km/h
    val minStationaryConsecutiveFixes: Int = 3,           // >= 3 consecutive low-speed fixes
    val minStationaryDurationNs: Long = 2_500_000_000L,   // ~2.5 - 3.0 seconds duration
    val minMovingConsecutiveFixes: Int = 2,               // >= 2 consecutive high-speed fixes
    val maxAcceptableSpeedAccuracyMps: Float = 1.5f,      // Speed accuracy limit
    val minSpeedForCourseMps: Float = 1.5f,               // Minimum speed to trust course over ground
    val maxAcceptableBearingAccuracyDegrees: Float = 35.0f,
    val bearingSmoothingAlpha: Float = 0.35f,             // Circular exponential moving average alpha
    val maxAcceptableHorizontalAccuracyMeters: Float = 35.0f,
    val maxStaleFixDurationNs: Long = 5_000_000_000L      // 5.0 seconds
)

/**
 * Raw GNSS/GPS location fix from Android Location API.
 */
data class RawGpsFix(
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double? = null,
    val speedMps: Float? = null,
    val hasSpeed: Boolean = false,
    val speedAccuracyMps: Float? = null,
    val hasSpeedAccuracy: Boolean = false,
    val bearingDegrees: Float? = null,
    val hasBearing: Boolean = false,
    val bearingAccuracyDegrees: Float? = null,
    val hasBearingAccuracy: Boolean = false,
    val horizontalAccuracyMeters: Float? = null,
    val elapsedRealtimeNs: Long,
    val timestampUtcMs: Long,
    val isQualityAcceptable: Boolean = true,
    val isStale: Boolean = false,
    val provider: String = "fused"
)

/**
 * Filtered, stabilized GPS motion and course output.
 */
data class FilteredGpsOutput(
    val rawFix: RawGpsFix,
    val motionState: MotionState,
    val rawSpeedMps: Float?,
    val displayedSpeedKmh: Float?,
    val speedAccuracyMps: Float?,
    val courseOverGroundDegrees: Float?,
    val lastTrustedCourseDegrees: Float?,
    val lastTrustedCourseTimestampUtcMs: Long?,
    val rawBearingDegrees: Float?,
    val bearingAccuracyDegrees: Float?,
    val isSpeedTrusted: Boolean,
    val isCourseTrusted: Boolean,
    val locationAgeMs: Long
)

/**
 * Testable hysteresis-based stationary detection and course-over-ground stabilization filter.
 *
 * Prevents GPS multipath wandering and Doppler noise from artificially increasing
 * displayed speed or spinning bearing while stationary.
 */
class GpsMotionFilter(
    val config: GpsMotionFilterConfig = GpsMotionFilterConfig()
) {
    private var motionState: MotionState = MotionState.UNKNOWN
    private var consecutiveStationaryFixes: Int = 0
    private var firstStationaryTimestampNs: Long? = null
    private var consecutiveMovingFixes: Int = 0

    private var smoothedCourseDegrees: Float? = null
    private var lastTrustedCourseDegrees: Float? = null
    private var lastTrustedCourseTimestampUtcMs: Long? = null
    private var lastValidFixTimestampNs: Long? = null

    /**
     * Resets the filter state (e.g. when starting a new session).
     */
    fun reset() {
        motionState = MotionState.UNKNOWN
        consecutiveStationaryFixes = 0
        firstStationaryTimestampNs = null
        consecutiveMovingFixes = 0
        smoothedCourseDegrees = null
        lastTrustedCourseDegrees = null
        lastTrustedCourseTimestampUtcMs = null
        lastValidFixTimestampNs = null
    }

    /**
     * Process an incoming raw GPS fix and return a stabilized motion and course estimate.
     */
    fun update(rawFix: RawGpsFix, currentElapsedRealtimeNs: Long = rawFix.elapsedRealtimeNs): FilteredGpsOutput {
        val fixAgeMs = (currentElapsedRealtimeNs - rawFix.elapsedRealtimeNs) / 1_000_000L

        // 1. Check fix staleness or absence
        if (rawFix.isStale || (currentElapsedRealtimeNs - rawFix.elapsedRealtimeNs) > config.maxStaleFixDurationNs) {
            motionState = MotionState.UNKNOWN
            return FilteredGpsOutput(
                rawFix = rawFix,
                motionState = MotionState.UNKNOWN,
                rawSpeedMps = rawFix.speedMps,
                displayedSpeedKmh = null,
                speedAccuracyMps = rawFix.speedAccuracyMps,
                courseOverGroundDegrees = null,
                lastTrustedCourseDegrees = lastTrustedCourseDegrees,
                lastTrustedCourseTimestampUtcMs = lastTrustedCourseTimestampUtcMs,
                rawBearingDegrees = rawFix.bearingDegrees,
                bearingAccuracyDegrees = rawFix.bearingAccuracyDegrees,
                isSpeedTrusted = false,
                isCourseTrusted = false,
                locationAgeMs = fixAgeMs
            )
        }

        lastValidFixTimestampNs = rawFix.elapsedRealtimeNs

        // 2. Validate horizontal accuracy
        val isHorizontalAccuracyAcceptable = rawFix.horizontalAccuracyMeters == null ||
                rawFix.horizontalAccuracyMeters <= config.maxAcceptableHorizontalAccuracyMeters

        // 3. Evaluate speed trustworthiness
        val hasValidRawSpeed = rawFix.hasSpeed && rawFix.speedMps != null && rawFix.speedMps >= 0f
        val isSpeedAccuracyAcceptable = if (rawFix.hasSpeedAccuracy && rawFix.speedAccuracyMps != null) {
            rawFix.speedAccuracyMps <= config.maxAcceptableSpeedAccuracyMps &&
                    (rawFix.speedMps == null || rawFix.speedMps >= rawFix.speedAccuracyMps * 0.5f || rawFix.speedMps <= config.stationaryCandidateSpeedMps)
        } else {
            // Speed accuracy not reported by older chipsets; trust if horizontal accuracy is acceptable
            isHorizontalAccuracyAcceptable
        }

        val isSpeedTrusted = hasValidRawSpeed && isSpeedAccuracyAcceptable && isHorizontalAccuracyAcceptable
        val rawSpeedMps = if (hasValidRawSpeed) rawFix.speedMps else null

        // 4. Hysteresis Stationary / Moving State Machine
        if (isSpeedTrusted && rawSpeedMps != null) {
            if (rawSpeedMps <= config.stationaryCandidateSpeedMps) {
                // Stationary candidate
                consecutiveStationaryFixes++
                consecutiveMovingFixes = 0
                if (firstStationaryTimestampNs == null) {
                    firstStationaryTimestampNs = rawFix.elapsedRealtimeNs
                }

                val stationaryDurationNs = rawFix.elapsedRealtimeNs - (firstStationaryTimestampNs ?: rawFix.elapsedRealtimeNs)
                if (consecutiveStationaryFixes >= config.minStationaryConsecutiveFixes &&
                    stationaryDurationNs >= config.minStationaryDurationNs) {
                    motionState = MotionState.STATIONARY
                }
            } else if (rawSpeedMps >= config.movingCandidateSpeedMps) {
                // Moving candidate
                consecutiveMovingFixes++
                consecutiveStationaryFixes = 0
                firstStationaryTimestampNs = null

                if (consecutiveMovingFixes >= config.minMovingConsecutiveFixes) {
                    motionState = MotionState.MOVING
                }
            } else {
                // In deadband [stationaryCandidateSpeedMps, movingCandidateSpeedMps]
                // Preserve current state (Hysteresis)
                if (motionState == MotionState.MOVING) {
                    consecutiveMovingFixes++
                } else if (motionState == MotionState.STATIONARY) {
                    consecutiveStationaryFixes++
                }
            }
        } else if (!isSpeedTrusted) {
            // Uncertain speed measurement
            // Do not prematurely exit stationary or moving on a single degraded fix
            consecutiveStationaryFixes = 0
            consecutiveMovingFixes = 0
            firstStationaryTimestampNs = null
        }

        // 5. Determine Displayed Speed
        val displayedSpeedKmh: Float? = when (motionState) {
            MotionState.STATIONARY -> 0.0f
            MotionState.MOVING -> {
                if (rawSpeedMps != null) rawSpeedMps * 3.6f else null
            }
            MotionState.UNKNOWN -> {
                if (isSpeedTrusted && rawSpeedMps != null) rawSpeedMps * 3.6f else null
            }
        }

        // 6. Course Over Ground (COG) Stabilization
        val isBearingAccuracyAcceptable = if (rawFix.hasBearingAccuracy && rawFix.bearingAccuracyDegrees != null) {
            rawFix.bearingAccuracyDegrees <= config.maxAcceptableBearingAccuracyDegrees
        } else {
            true
        }

        val isCourseTrusted = motionState == MotionState.MOVING &&
                rawSpeedMps != null &&
                rawSpeedMps >= config.minSpeedForCourseMps &&
                rawFix.hasBearing &&
                rawFix.bearingDegrees != null &&
                isBearingAccuracyAcceptable &&
                isHorizontalAccuracyAcceptable

        val liveCourse: Float?
        if (isCourseTrusted) {
            val smoothed = circularSmooth(smoothedCourseDegrees, rawFix.bearingDegrees, config.bearingSmoothingAlpha)
            smoothedCourseDegrees = smoothed
            lastTrustedCourseDegrees = smoothed
            lastTrustedCourseTimestampUtcMs = rawFix.timestampUtcMs
            liveCourse = smoothed
        } else {
            // Stationary or moving too slow: Travel direction is physically undefined
            liveCourse = null
            smoothedCourseDegrees = null
        }

        return FilteredGpsOutput(
            rawFix = rawFix,
            motionState = motionState,
            rawSpeedMps = rawSpeedMps,
            displayedSpeedKmh = displayedSpeedKmh,
            speedAccuracyMps = rawFix.speedAccuracyMps,
            courseOverGroundDegrees = liveCourse,
            lastTrustedCourseDegrees = lastTrustedCourseDegrees,
            lastTrustedCourseTimestampUtcMs = lastTrustedCourseTimestampUtcMs,
            rawBearingDegrees = rawFix.bearingDegrees,
            bearingAccuracyDegrees = rawFix.bearingAccuracyDegrees,
            isSpeedTrusted = isSpeedTrusted,
            isCourseTrusted = isCourseTrusted,
            locationAgeMs = fixAgeMs
        )
    }

    companion object {
        /**
         * Circular exponential moving average handling the 0 / 360-degree modular boundary.
         *
         * Avoids false jumps across the 180-degree meridian when crossing 359° -> 1°.
         */
        fun circularSmooth(prevDegrees: Float?, newDegrees: Float, alpha: Float): Float {
            if (prevDegrees == null) return (newDegrees % 360f + 360f) % 360f

            val prevRad = Math.toRadians(prevDegrees.toDouble())
            val newRad = Math.toRadians(newDegrees.toDouble())

            val x = (1.0 - alpha) * Math.cos(prevRad) + alpha * Math.cos(newRad)
            val y = (1.0 - alpha) * Math.sin(prevRad) + alpha * Math.sin(newRad)

            var resultDeg = Math.toDegrees(Math.atan2(y, x)).toFloat()
            if (resultDeg < 0f) resultDeg += 360f
            return resultDeg
        }
    }
}
