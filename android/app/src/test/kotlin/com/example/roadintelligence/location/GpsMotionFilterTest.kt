package com.example.roadintelligence.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GpsMotionFilterTest {

    private lateinit var filter: GpsMotionFilter
    private val config = GpsMotionFilterConfig()

    @Before
    fun setUp() {
        filter = GpsMotionFilter(config)
    }

    private fun createFix(
        latitude: Double = 12.971598,
        longitude: Double = 77.594562,
        speedMps: Float? = 0.0f,
        hasSpeed: Boolean = true,
        speedAccuracyMps: Float? = 0.3f,
        hasSpeedAccuracy: Boolean = true,
        bearingDegrees: Float? = 90.0f,
        hasBearing: Boolean = true,
        bearingAccuracyDegrees: Float? = 5.0f,
        hasBearingAccuracy: Boolean = true,
        horizontalAccuracyMeters: Float? = 4.0f,
        elapsedRealtimeNs: Long = 10_000_000_000L,
        timestampUtcMs: Long = 1_700_000_000_000L,
        isQualityAcceptable: Boolean = true,
        isStale: Boolean = false
    ): RawGpsFix {
        return RawGpsFix(
            latitude = latitude,
            longitude = longitude,
            altitudeMeters = 920.0,
            speedMps = speedMps,
            hasSpeed = hasSpeed,
            speedAccuracyMps = speedAccuracyMps,
            hasSpeedAccuracy = hasSpeedAccuracy,
            bearingDegrees = bearingDegrees,
            hasBearing = hasBearing,
            bearingAccuracyDegrees = bearingAccuracyDegrees,
            hasBearingAccuracy = hasBearingAccuracy,
            horizontalAccuracyMeters = horizontalAccuracyMeters,
            elapsedRealtimeNs = elapsedRealtimeNs,
            timestampUtcMs = timestampUtcMs,
            isQualityAcceptable = isQualityAcceptable,
            isStale = isStale
        )
    }

    // 1. Phone stationary with small GPS coordinate drift
    @Test
    fun test1_stationaryWithSmallCoordinateDrift() {
        var timeNs = 10_000_000_000L
        var output: FilteredGpsOutput? = null

        // Feed 4 fixes spanning 3 seconds with slight coordinate drift and low speed
        for (i in 0 until 4) {
            val fix = createFix(
                latitude = 12.971598 + (i * 0.000003),
                longitude = 77.594562 - (i * 0.000002),
                speedMps = 0.15f,
                elapsedRealtimeNs = timeNs
            )
            output = filter.update(fix)
            timeNs += 1_000_000_000L // +1 sec
        }

        assertNotNull(output)
        assertEquals(MotionState.STATIONARY, output!!.motionState)
        assertEquals(0.0f, output.displayedSpeedKmh!!, 0.001f)
        assertNull(output.courseOverGroundDegrees)
    }

    // 2. Stationary raw speed fluctuating below the stop threshold
    @Test
    fun test2_stationaryRawSpeedFluctuatingBelowStopThreshold() {
        var timeNs = 10_000_000_000L
        val speeds = listOf(0.1f, 0.45f, 0.2f, 0.35f)
        var output: FilteredGpsOutput? = null

        for (s in speeds) {
            val fix = createFix(speedMps = s, elapsedRealtimeNs = timeNs)
            output = filter.update(fix)
            timeNs += 1_000_000_000L
        }

        assertNotNull(output)
        assertEquals(MotionState.STATIONARY, output!!.motionState)
        assertEquals(0.0f, output.displayedSpeedKmh!!, 0.001f)
    }

    // 3. Genuine movement above the moving threshold
    @Test
    fun test3_genuineMovementAboveMovingThreshold() {
        var timeNs = 10_000_000_000L
        val fix1 = createFix(speedMps = 4.0f, elapsedRealtimeNs = timeNs) // 14.4 km/h
        val out1 = filter.update(fix1)
        assertEquals(MotionState.UNKNOWN, out1.motionState) // First high-speed fix

        timeNs += 1_000_000_000L
        val fix2 = createFix(speedMps = 4.5f, elapsedRealtimeNs = timeNs) // 16.2 km/h
        val out2 = filter.update(fix2)

        assertEquals(MotionState.MOVING, out2.motionState)
        assertEquals(16.2f, out2.displayedSpeedKmh!!, 0.1f)
        assertTrue(out2.isSpeedTrusted)
        assertTrue(out2.isCourseTrusted)
    }

    // 4. Transition from stationary to moving
    @Test
    fun test4_transitionFromStationaryToMoving() {
        // Establish stationary
        var timeNs = 10_000_000_000L
        for (i in 0 until 4) {
            filter.update(createFix(speedMps = 0.1f, elapsedRealtimeNs = timeNs))
            timeNs += 1_000_000_000L
        }

        // 1st moving fix: candidate moving, but requires minMovingConsecutiveFixes = 2
        val fixMoving1 = createFix(speedMps = 3.0f, elapsedRealtimeNs = timeNs)
        val out1 = filter.update(fixMoving1)
        // Remains stationary or preserves previous state until 2nd fix confirms
        assertEquals(MotionState.STATIONARY, out1.motionState)

        timeNs += 1_000_000_000L
        val fixMoving2 = createFix(speedMps = 3.5f, elapsedRealtimeNs = timeNs)
        val out2 = filter.update(fixMoving2)
        assertEquals(MotionState.MOVING, out2.motionState)
        assertEquals(12.6f, out2.displayedSpeedKmh!!, 0.1f)
    }

    // 5. Transition from moving to stationary
    @Test
    fun test5_transitionFromMovingToStationary() {
        var timeNs = 10_000_000_000L
        // Establish moving
        filter.update(createFix(speedMps = 5.0f, elapsedRealtimeNs = timeNs))
        timeNs += 1_000_000_000L
        val movingOut = filter.update(createFix(speedMps = 5.0f, elapsedRealtimeNs = timeNs))
        assertEquals(MotionState.MOVING, movingOut.motionState)

        // Drop below 0.5 m/s at t = 0s, 1s, 2s (elapsed duration < 2.5s)
        timeNs += 1_000_000_000L
        val outSlow1 = filter.update(createFix(speedMps = 0.2f, elapsedRealtimeNs = timeNs))
        assertEquals(MotionState.MOVING, outSlow1.motionState) // Hysteresis preserves state (elapsed = 0s)

        timeNs += 1_000_000_000L
        val outSlow2 = filter.update(createFix(speedMps = 0.1f, elapsedRealtimeNs = timeNs))
        assertEquals(MotionState.MOVING, outSlow2.motionState) // Still < 2.5s duration (elapsed = 1s)

        timeNs += 1_000_000_000L
        val outSlow3 = filter.update(createFix(speedMps = 0.1f, elapsedRealtimeNs = timeNs))
        assertEquals(MotionState.MOVING, outSlow3.motionState) // 3 fixes, but elapsed = 2.0s < 2.5s

        // 4th fix: elapsed = 3.0s >= 2.5s and fixes >= 3 -> transitions to STATIONARY
        timeNs += 1_000_000_000L
        val outSlow4 = filter.update(createFix(speedMps = 0.1f, elapsedRealtimeNs = timeNs))
        assertEquals(MotionState.STATIONARY, outSlow4.motionState)
        assertEquals(0.0f, outSlow4.displayedSpeedKmh!!, 0.001f)
    }

    // 6. Poor speed accuracy
    @Test
    fun test6_poorSpeedAccuracy() {
        val fix = createFix(
            speedMps = 10.0f,
            hasSpeedAccuracy = true,
            speedAccuracyMps = 4.0f // Exceeds maxAcceptableSpeedAccuracyMps = 1.5
        )
        val out = filter.update(fix)
        assertFalse(out.isSpeedTrusted)
    }

    // 7. Missing speed
    @Test
    fun test7_missingSpeed() {
        val fix = createFix(
            hasSpeed = false,
            speedMps = null
        )
        val out = filter.update(fix)
        assertFalse(out.isSpeedTrusted)
        assertNull(out.displayedSpeedKmh)
    }

    // 8. Missing bearing
    @Test
    fun test8_missingBearing() {
        var timeNs = 10_000_000_000L
        // Establish moving
        filter.update(createFix(speedMps = 4.0f, elapsedRealtimeNs = timeNs))
        timeNs += 1_000_000_000L
        val out = filter.update(
            createFix(
                speedMps = 4.0f,
                elapsedRealtimeNs = timeNs,
                hasBearing = false,
                bearingDegrees = null
            )
        )
        assertTrue(out.isSpeedTrusted)
        assertFalse(out.isCourseTrusted)
        assertNull(out.courseOverGroundDegrees)
    }

    // 9. Poor GPS horizontal accuracy
    @Test
    fun test9_poorGpsHorizontalAccuracy() {
        val fix = createFix(
            speedMps = 5.0f,
            horizontalAccuracyMeters = 80.0f // Exceeds max acceptable (35.0m)
        )
        val out = filter.update(fix)
        assertFalse(out.isSpeedTrusted)
        assertFalse(out.isCourseTrusted)
    }

    // 10. Stale GPS updates
    @Test
    fun test10_staleGpsUpdates() {
        val fix = createFix(
            speedMps = 5.0f,
            isStale = true
        )
        val out = filter.update(fix)
        assertEquals(MotionState.UNKNOWN, out.motionState)
        assertNull(out.displayedSpeedKmh)
        assertFalse(out.isSpeedTrusted)
    }

    // 11. Bearing transition from 359 degrees to 1 degree (Modular boundary circular smoothing)
    @Test
    fun test11_bearingTransitionFrom359To1DegreeCircularSmoothing() {
        // Linear average would incorrectly yield (359 + 1)/2 = 180° (South instead of North).
        // Circular smooth must yield approximately 0° (North).
        val smoothed = GpsMotionFilter.circularSmooth(prevDegrees = 359f, newDegrees = 1f, alpha = 0.5f)
        assertTrue("Smoothed angle across 360 boundary should be ~0°, but was $smoothed",
            smoothed < 5f || smoothed > 355f)
    }

    // 12. Phone rotated while stationary without creating travel bearing
    @Test
    fun test12_phoneRotatedWhileStationaryWithoutCreatingTravelBearing() {
        var timeNs = 10_000_000_000L
        // Establish stationary
        for (i in 0 until 4) {
            filter.update(createFix(speedMps = 0.1f, elapsedRealtimeNs = timeNs))
            timeNs += 1_000_000_000L
        }

        // Feed fixes with randomly spinning bearings (phone rotated on table)
        val rotatedFix = createFix(
            speedMps = 0.1f,
            bearingDegrees = 270.0f,
            elapsedRealtimeNs = timeNs
        )
        val out = filter.update(rotatedFix)

        assertEquals(MotionState.STATIONARY, out.motionState)
        assertEquals(0.0f, out.displayedSpeedKmh!!, 0.001f)
        assertNull("Stationary rotation must not produce Course Over Ground", out.courseOverGroundDegrees)
        assertFalse(out.isCourseTrusted)
    }

    // 13. GPS updates temporarily disappearing
    @Test
    fun test13_gpsUpdatesTemporarilyDisappearing() {
        var timeNs = 10_000_000_000L
        filter.update(createFix(speedMps = 5.0f, elapsedRealtimeNs = timeNs))
        timeNs += 1_000_000_000L
        filter.update(createFix(speedMps = 5.0f, elapsedRealtimeNs = timeNs))

        // Time jumps 6 seconds ahead (stale duration exceeded)
        val staleTimeNs = timeNs + 6_000_000_000L
        val oldFix = createFix(speedMps = 5.0f, elapsedRealtimeNs = timeNs)
        val out = filter.update(oldFix, currentElapsedRealtimeNs = staleTimeNs)

        assertEquals(MotionState.UNKNOWN, out.motionState)
        assertNull(out.displayedSpeedKmh)
        assertFalse(out.isSpeedTrusted)
    }

    // 14. Recovery after location updates resume
    @Test
    fun test14_recoveryAfterLocationUpdatesResume() {
        // Disappeared / stale state
        val timeNs = 10_000_000_000L
        filter.update(createFix(isStale = true, elapsedRealtimeNs = timeNs))

        // Updates resume with fresh valid moving fixes
        var resumeTimeNs = 20_000_000_000L
        // Fix 1: Candidate moving (state remains UNKNOWN until confirmed)
        filter.update(createFix(speedMps = 4.0f, bearingDegrees = 180f, elapsedRealtimeNs = resumeTimeNs))
        resumeTimeNs += 1_000_000_000L
        // Fix 2: Confirmed moving (motionState = MOVING, initializes course to 180.0°)
        val recovered = filter.update(createFix(speedMps = 4.2f, bearingDegrees = 180f, elapsedRealtimeNs = resumeTimeNs))

        assertEquals(MotionState.MOVING, recovered.motionState)
        assertTrue(recovered.isSpeedTrusted)
        assertTrue(recovered.isCourseTrusted)
        assertNotNull(recovered.courseOverGroundDegrees)
        assertEquals(180.0f, recovered.courseOverGroundDegrees!!, 0.1f)

        // Fix 3: Applies circular smoothing with alpha = 0.35: (1 - 0.35)*180 + 0.35*182 = 180.7°
        resumeTimeNs += 1_000_000_000L
        val smoothed = filter.update(createFix(speedMps = 4.2f, bearingDegrees = 182f, elapsedRealtimeNs = resumeTimeNs))
        assertEquals(180.7f, smoothed.courseOverGroundDegrees!!, 0.2f)
    }
}
