package com.example.roadintelligence.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TemporalHazardTrackerTest {

    private lateinit var tracker: TemporalHazardTracker

    @Before
    fun setUp() {
        tracker = TemporalHazardTracker(
            minConfirmations = 2,
            windowDurationMs = 1500L,
            cooldownDurationMs = 5000L,
            spatialMatchDistanceThreshold = 0.20f
        )
    }

    private fun createDetection(
        hazardType: String = "POTHOLE",
        confidence: Double = 0.85,
        xMin: Float = 0.4f,
        yMin: Float = 0.6f,
        xMax: Float = 0.6f,
        yMax: Float = 0.8f,
        timestampMs: Long = 1000L
    ): HazardDetection {
        val metadata = FrameMetadata(
            frameSequence = 1L,
            timestampMonotonicNs = timestampMs * 1_000_000L,
            timestampUtcMs = timestampMs,
            width = 1280,
            height = 720,
            rotationDegrees = 0,
            format = 35
        )
        return HazardDetection(
            hazardType = hazardType,
            confidence = confidence,
            estimatedSeverity = 0.8,
            boundingBox = DetectionBoundingBox(xMin, yMin, xMax, yMax),
            frameMetadata = metadata
        )
    }

    @Test
    fun singleDetectionDoesNotTriggerConfirmation() {
        val det = createDetection(timestampMs = 1000L)
        val confirmed = tracker.processDetections(listOf(det), currentTimestampMs = 1000L)
        assertTrue("Single detection must be suppressed as transient noise", confirmed.isEmpty())
    }

    @Test
    fun twoConsecutiveDetectionsWithinWindowConfirmsHazard() {
        val det1 = createDetection(timestampMs = 1000L)
        val det2 = createDetection(timestampMs = 1400L)

        val first = tracker.processDetections(listOf(det1), currentTimestampMs = 1000L)
        assertTrue(first.isEmpty())

        val second = tracker.processDetections(listOf(det2), currentTimestampMs = 1400L)
        assertEquals(1, second.size)
        assertEquals("POTHOLE", second[0].hazardType)
    }

    @Test
    fun detectionOutsideTimeWindowResetsCandidate() {
        val det1 = createDetection(timestampMs = 1000L)
        // 2000 ms later, exceeds the 1500ms window
        val det2 = createDetection(timestampMs = 3001L)

        tracker.processDetections(listOf(det1), currentTimestampMs = 1000L)
        val second = tracker.processDetections(listOf(det2), currentTimestampMs = 3001L)
        assertTrue("Stale track must expire and not confirm", second.isEmpty())
    }

    @Test
    fun cooldownSuppressesSubsequentDetections() {
        val det1 = createDetection(timestampMs = 1000L)
        val det2 = createDetection(timestampMs = 1400L)
        tracker.processDetections(listOf(det1), currentTimestampMs = 1000L)
        val confirmed = tracker.processDetections(listOf(det2), currentTimestampMs = 1400L)
        assertEquals(1, confirmed.size)

        // Repeat detection within 5000ms cooldown window
        val det3 = createDetection(timestampMs = 3000L)
        val suppressed = tracker.processDetections(listOf(det3), currentTimestampMs = 3000L)
        assertTrue("Subsequent detection within cooldown must be suppressed", suppressed.isEmpty())
    }

    @Test
    fun spatiallyDistantDetectionsDoNotMerge() {
        // Pothole in lane 1
        val detLane1 = createDetection(xMin = 0.1f, yMin = 0.5f, xMax = 0.2f, yMax = 0.6f, timestampMs = 1000L)
        // Pothole in opposite shoulder
        val detShoulder = createDetection(xMin = 0.8f, yMin = 0.5f, xMax = 0.9f, yMax = 0.6f, timestampMs = 1400L)

        tracker.processDetections(listOf(detLane1), currentTimestampMs = 1000L)
        val second = tracker.processDetections(listOf(detShoulder), currentTimestampMs = 1400L)
        assertTrue("Spatially distant detections must not merge", second.isEmpty())
    }

    @Test
    fun trackedCandidatesProvideSmoothedBoundingBoxesAndConfirmationProgress() {
        val det1 = createDetection(xMin = 0.40f, yMin = 0.60f, xMax = 0.60f, yMax = 0.80f, timestampMs = 1000L)
        tracker.processDetections(listOf(det1), currentTimestampMs = 1000L)

        val tracks1 = tracker.getTrackedDetections()
        assertEquals(1, tracks1.size)
        assertEquals(0.5f, tracks1[0].confirmationProgress, 0.01f)
        assertTrue(!tracks1[0].isConfirmed)

        // Frame 2 with slight jitter (xMin shifted to 0.42)
        val det2 = createDetection(xMin = 0.42f, yMin = 0.60f, xMax = 0.62f, yMax = 0.80f, timestampMs = 1200L)
        val confirmed = tracker.processDetections(listOf(det2), currentTimestampMs = 1200L)
        assertEquals(1, confirmed.size)
        assertTrue(confirmed[0].isConfirmed)
        assertEquals(1.0f, confirmed[0].confirmationProgress, 0.01f)

        // EMA smoothed xMin: 0.6 * 0.42 + 0.4 * 0.40 = 0.252 + 0.160 = 0.412
        val box = confirmed[0].boundingBox!!
        assertEquals(0.412f, box.xMin, 0.005f)
    }
}
