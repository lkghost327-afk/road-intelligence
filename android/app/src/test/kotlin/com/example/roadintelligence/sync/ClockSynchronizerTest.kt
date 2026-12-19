package com.example.roadintelligence.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockSynchronizerTest {

    @Test
    fun monotonicNanosToUtcMs_convertsCorrectly() {
        // Base initial offset: 1,700,000,000,000 ms
        val synchronizer = ClockSynchronizer(initialOffsetMs = 1_700_000_000_000L)

        // Monotonic timestamp: 5 seconds = 5,000,000,000 ns
        val monotonicNs = 5_000_000_000L
        val utcMs = synchronizer.monotonicNanosToUtcMs(monotonicNs)

        assertEquals(1_700_000_005_000L, utcMs)
    }

    @Test
    fun calibrateWithGps_smoothsOffsetAndTightensUncertainty() {
        val initialOffset = 1_700_000_000_000L
        val synchronizer = ClockSynchronizer(initialOffsetMs = initialOffset)

        assertEquals(5L, synchronizer.getDiagnostics().clockUncertaintyMs)
        assertEquals(0L, synchronizer.getDiagnostics().gpsAlignmentCount)

        // GPS fix arrives indicating actual boot offset is 1,700,000,000,100 ms (100ms drift)
        val gpsTimeUtc = 1_700_000_010_100L
        val locElapsedNs = 10_000_000_000L // 10,000ms

        synchronizer.calibrateWithGps(gpsTimeUtc, locElapsedNs)

        val diag = synchronizer.getDiagnostics()
        assertEquals(1L, diag.gpsAlignmentCount)
        assertEquals(2L, diag.clockUncertaintyMs) // Tightened uncertainty
        assertTrue(diag.bootOffsetUtcMs > initialOffset) // Smoothed towards GPS time
    }
}
