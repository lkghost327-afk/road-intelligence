package com.example.roadintelligence.sync

import android.os.SystemClock
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

data class ClockOffsetDiagnostics(
    val bootOffsetUtcMs: Long,
    val clockUncertaintyMs: Long,
    val gpsAlignmentCount: Long,
    val lastCalibrationUtcMs: Long
)

/**
 * Clock synchroniser responsible for aligning disparate sensor time domains
 * (CameraX frame timestamps, SensorEvent IMU timestamps, and Location timestamps)
 * to a coherent, monotonic UTC epoch millisecond baseline.
 *
 * Implements a documented dual-clock anchor:
 * 1. Base anchor: Monotonic boot time (SystemClock.elapsedRealtimeNanos) + Initial System UTC offset.
 * 2. GPS disciplined anchor: Re-calibrates offset against GPS satellite time (location.time)
 *    when available with high confidence, mitigating long-term device clock drift.
 */
class ClockSynchronizer(
    initialOffsetMs: Long = System.currentTimeMillis() - SystemClock.elapsedRealtime()
) {
    private val bootOffsetUtcMs = AtomicLong(initialOffsetMs)
    private val clockUncertaintyMs = AtomicLong(5L) // Initial ±5ms uncertainty
    private val gpsAlignmentCounter = AtomicLong(0L)
    private val lastCalibrationTime = AtomicLong(System.currentTimeMillis())

    /**
     * Converts a monotonic timestamp in nanoseconds (such as SensorEvent.timestamp
     * or CameraX ImageInfo.timestamp) to synchronized UTC epoch milliseconds.
     */
    fun monotonicNanosToUtcMs(monotonicNs: Long): Long {
        val offset = bootOffsetUtcMs.get()
        return offset + (monotonicNs / 1_000_000L)
    }

    /**
     * Disciplines the clock offset using an authoritative GPS fix.
     *
     * @param gpsTimeUtcMs UTC epoch timestamp provided by the GPS satellite receiver
     * @param locElapsedNanos Device monotonic nanoseconds when the GPS fix was acquired
     */
    fun calibrateWithGps(gpsTimeUtcMs: Long, locElapsedNanos: Long) {
        val measuredBootOffsetMs = gpsTimeUtcMs - (locElapsedNanos / 1_000_000L)
        val currentOffset = bootOffsetUtcMs.get()
        val delta = kotlin.math.abs(measuredBootOffsetMs - currentOffset)

        // Sanity check: If discrepancy is plausible (< 5000ms), smooth the offset
        if (delta < 5000L) {
            // Exponential moving average: 90% current, 10% new GPS estimate
            val smoothedOffset = (currentOffset * 0.90 + measuredBootOffsetMs * 0.10).toLong()
            bootOffsetUtcMs.set(smoothedOffset)
            clockUncertaintyMs.set(2L) // Tightened uncertainty to ±2ms with GPS lock
            gpsAlignmentCounter.incrementAndGet()
            lastCalibrationTime.set(System.currentTimeMillis())
        }
    }

    fun getDiagnostics(): ClockOffsetDiagnostics {
        return ClockOffsetDiagnostics(
            bootOffsetUtcMs = bootOffsetUtcMs.get(),
            clockUncertaintyMs = clockUncertaintyMs.get(),
            gpsAlignmentCount = gpsAlignmentCounter.get(),
            lastCalibrationUtcMs = lastCalibrationTime.get()
        )
    }
}
