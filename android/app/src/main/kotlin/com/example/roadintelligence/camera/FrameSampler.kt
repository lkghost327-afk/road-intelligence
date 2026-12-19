package com.example.roadintelligence.camera

import java.util.concurrent.atomic.AtomicLong

/**
 * Thread-safe rate limiter and sampler for CameraX ImageAnalysis frames.
 * Filters high-frequency camera frames (typically 30 FPS) down to a configurable
 * processing frequency (e.g., 2 FPS) to conserve mobile battery and avoid thermal throttling.
 */
class FrameSampler(
    initialTargetFps: Int = 2
) {
    @Volatile
    var targetFps: Int = initialTargetFps.coerceIn(1, 15)
        set(value) {
            field = value.coerceIn(1, 15)
            sampleIntervalNs = 1_000_000_000L / field
        }

    @Volatile
    private var sampleIntervalNs: Long = 1_000_000_000L / targetFps

    private val lastSampledTimestampNs = AtomicLong(-1L)
    private val totalFramesReceived = AtomicLong(0L)
    private val totalFramesSampled = AtomicLong(0L)
    private val totalFramesDropped = AtomicLong(0L)

    /**
     * Determines whether an incoming frame at [timestampMonotonicNs] should be sampled.
     * Returns true if enough time has passed according to [targetFps], false otherwise.
     */
    fun shouldSample(timestampMonotonicNs: Long): Boolean {
        totalFramesReceived.incrementAndGet()

        val last = lastSampledTimestampNs.get()
        if (last == -1L || (timestampMonotonicNs - last) >= sampleIntervalNs) {
            // Attempt to update the last sampled timestamp atomically
            if (lastSampledTimestampNs.compareAndSet(last, timestampMonotonicNs)) {
                totalFramesSampled.incrementAndGet()
                return true
            }
        }

        totalFramesDropped.incrementAndGet()
        return false
    }

    val framesReceived: Long
        get() = totalFramesReceived.get()

    val framesSampled: Long
        get() = totalFramesSampled.get()

    val framesDropped: Long
        get() = totalFramesDropped.get()

    fun resetStats() {
        lastSampledTimestampNs.set(-1L)
        totalFramesReceived.set(0L)
        totalFramesSampled.set(0L)
        totalFramesDropped.set(0L)
    }
}
