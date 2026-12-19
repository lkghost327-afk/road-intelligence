package com.example.roadintelligence.camera

import android.util.Log
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Temporal Confirmation & Duplicate Suppression Engine.
 *
 * Implements N-of-M consecutive-frame verification and spatial cooldown:
 * - Requires at least [minConfirmations] detections of the same hazard class in the same spatial
 *   vicinity within [windowDurationMs] before emitting a confirmed alert.
 * - Suppresses single-frame noise, headlight glints, and temporary motion blur.
 * - Enforces [cooldownDurationMs] and spatial suppression to prevent duplicate hazard spam.
 */
class TemporalHazardTracker(
    private val minConfirmations: Int = 2,
    private val windowDurationMs: Long = 1500L,
    private val cooldownDurationMs: Long = 5000L,
    private val spatialMatchDistanceThreshold: Float = 0.20f
) {
    companion object {
        private const val TAG = "TemporalHazardTracker"
    }

    private data class TrackedCandidate(
        var detection: HazardDetection,
        val firstSeenTimestampMs: Long,
        var lastSeenTimestampMs: Long,
        var hitCount: Int,
        var confirmed: Boolean
    )

    private data class CooldownEntry(
        val hazardType: String,
        val centerX: Float,
        val centerY: Float,
        val confirmedTimestampMs: Long
    )

    private val activeCandidates = mutableListOf<TrackedCandidate>()
    private val cooldownLog = mutableListOf<CooldownEntry>()

    /**
     * Return all currently active tracks with smoothed bounding boxes and confirmation status.
     */
    @Synchronized
    fun getTrackedDetections(): List<HazardDetection> {
        return activeCandidates.map { it.detection }
    }

    /**
     * Process raw frame detections and return list of newly confirmed hazard events.
     */
    @Synchronized
    fun processDetections(
        rawDetections: List<HazardDetection>,
        currentTimestampMs: Long = System.currentTimeMillis()
    ): List<HazardDetection> {
        // 1. Purge stale active candidates outside windowDurationMs
        activeCandidates.removeAll { currentTimestampMs - it.lastSeenTimestampMs > windowDurationMs }

        // 2. Purge stale cooldown entries
        cooldownLog.removeAll { currentTimestampMs - it.confirmedTimestampMs > cooldownDurationMs }

        val newlyConfirmed = mutableListOf<HazardDetection>()

        for (detection in rawDetections) {
            val box = detection.boundingBox ?: continue
            val centerX = (box.xMin + box.xMax) / 2f
            val centerY = (box.yMin + box.yMax) / 2f

            // Check if suppressed by spatial cooldown
            val inCooldown = cooldownLog.any { cool ->
                cool.hazardType.equals(detection.hazardType, ignoreCase = true) &&
                        hypot(centerX - cool.centerX, centerY - cool.centerY) < spatialMatchDistanceThreshold
            }
            if (inCooldown) {
                // Silenced by cooldown
                continue
            }

            // Find matching candidate track
            val match = activeCandidates.find { cand ->
                cand.detection.hazardType.equals(detection.hazardType, ignoreCase = true) &&
                        candidateMatches(cand.detection.boundingBox, box)
            }

            if (match != null) {
                match.hitCount++
                match.lastSeenTimestampMs = currentTimestampMs

                // Temporal bounding box smoothing (Exponential Moving Average)
                val prevBox = match.detection.boundingBox
                val smoothedBox = if (prevBox != null) {
                    val alpha = 0.60f
                    DetectionBoundingBox(
                        xMin = alpha * box.xMin + (1f - alpha) * prevBox.xMin,
                        yMin = alpha * box.yMin + (1f - alpha) * prevBox.yMin,
                        xMax = alpha * box.xMax + (1f - alpha) * prevBox.xMax,
                        yMax = alpha * box.yMax + (1f - alpha) * prevBox.yMax
                    )
                } else {
                    box
                }

                val progress = (match.hitCount.toFloat() / minConfirmations.toFloat()).coerceAtMost(1.0f)
                val isNewlyConfirmed = !match.confirmed && match.hitCount >= minConfirmations

                if (isNewlyConfirmed) {
                    match.confirmed = true
                }

                val updatedDetection = detection.copy(
                    boundingBox = smoothedBox,
                    confirmationProgress = progress,
                    isConfirmed = match.confirmed
                )
                match.detection = updatedDetection

                if (isNewlyConfirmed) {
                    newlyConfirmed.add(updatedDetection)

                    // Add to cooldown to prevent duplicate alerts
                    cooldownLog.add(
                        CooldownEntry(
                            hazardType = detection.hazardType,
                            centerX = centerX,
                            centerY = centerY,
                            confirmedTimestampMs = currentTimestampMs
                        )
                    )
                    Log.i(TAG, "TEMPORALLY CONFIRMED hazard: ${detection.hazardType} (hits=${match.hitCount}, conf=${detection.confidence}, dist=${updatedDetection.estimatedDistanceM}m)")
                }
            } else {
                // New candidate track (initial progress 1 / minConfirmations)
                val initialProgress = (1.0f / minConfirmations.toFloat()).coerceAtMost(1.0f)
                val initialDetection = detection.copy(
                    confirmationProgress = initialProgress,
                    isConfirmed = false
                )
                activeCandidates.add(
                    TrackedCandidate(
                        detection = initialDetection,
                        firstSeenTimestampMs = currentTimestampMs,
                        lastSeenTimestampMs = currentTimestampMs,
                        hitCount = 1,
                        confirmed = false
                    )
                )
            }
        }

        return newlyConfirmed
    }

    private fun candidateMatches(b1: DetectionBoundingBox?, b2: DetectionBoundingBox?): Boolean {
        if (b1 == null || b2 == null) return false
        val c1X = (b1.xMin + b1.xMax) / 2f
        val c1Y = (b1.yMin + b1.yMax) / 2f
        val c2X = (b2.xMin + b2.xMax) / 2f
        val c2Y = (b2.yMin + b2.yMax) / 2f

        val dist = hypot(c1X - c2X, c1Y - c2Y)
        return dist <= spatialMatchDistanceThreshold
    }

    @Synchronized
    fun reset() {
        activeCandidates.clear()
        cooldownLog.clear()
    }
}
