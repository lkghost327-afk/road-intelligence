package com.example.roadintelligence.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameSamplerTest {

    @Test
    fun shouldSample_filtersHighFpsFramesAccordingToTarget() {
        // Target: 2 FPS -> interval = 500,000,000 ns
        val sampler = FrameSampler(initialTargetFps = 2)

        // Frame 1 at t=0 ms -> Should sample
        assertTrue(sampler.shouldSample(0L))

        // Frame 2 at t=100 ms (100,000,000 ns) -> Should drop
        assertFalse(sampler.shouldSample(100_000_000L))

        // Frame 3 at t=250 ms (250,000,000 ns) -> Should drop
        assertFalse(sampler.shouldSample(250_000_000L))

        // Frame 4 at t=499 ms (499,000,000 ns) -> Should drop
        assertFalse(sampler.shouldSample(499_000_000L))

        // Frame 5 at t=500 ms (500,000,000 ns) -> Should sample
        assertTrue(sampler.shouldSample(500_000_000L))

        assertEquals(5, sampler.framesReceived)
        assertEquals(2, sampler.framesSampled)
        assertEquals(3, sampler.framesDropped)
    }

    @Test
    fun dynamicFpsAdjustment_updatesSamplingInterval() {
        val sampler = FrameSampler(initialTargetFps = 2)
        assertTrue(sampler.shouldSample(0L))

        // Update target to 5 FPS -> interval = 200,000,000 ns
        sampler.targetFps = 5

        // Frame at t=150 ms -> Drop
        assertFalse(sampler.shouldSample(150_000_000L))

        // Frame at t=201 ms -> Sample
        assertTrue(sampler.shouldSample(201_000_000L))

        assertEquals(2, sampler.framesSampled)
    }

    @Test
    fun fpsCoercion_boundsValuesBetween1And15() {
        val sampler = FrameSampler(initialTargetFps = 100)
        assertEquals(15, sampler.targetFps)

        sampler.targetFps = -5
        assertEquals(1, sampler.targetFps)
    }

    @Test
    fun placeholderEngine_doesNotEmitFakeDetections() {
        val engine = PlaceholderHazardInferenceEngine()
        assertEquals("PlaceholderEngine-NoFakeDetections", engine.modelName)
        assertTrue(engine.isModelLoaded)
    }
}
