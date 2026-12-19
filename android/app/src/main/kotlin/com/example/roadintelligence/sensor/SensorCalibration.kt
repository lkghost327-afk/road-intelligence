package com.example.roadintelligence.sensor

import kotlin.math.sqrt

/**
 * Vehicle mounting calibration layer for automotive smartphone positioning.
 * Rotates device-frame accelerometer readings into the vehicle coordinate system
 * (Lateral, Longitudinal, Vertical) based on stationary gravity alignment.
 */
class SensorCalibration {

    // Vehicle "Up" unit vector in device coordinate space
    @Volatile
    private var unitUpX: Float = 0.0f

    @Volatile
    private var unitUpY: Float = 0.0f

    @Volatile
    private var unitUpZ: Float = 1.0f

    @Volatile
    var isCalibrated: Boolean = false
        private set

    /**
     * Calibrate mounting orientation from stationary accelerometer samples.
     * When stationary, the only measured force is earth's gravity pointing downwards.
     * The unit vector opposite to gravity defines the vehicle's true "Up" axis.
     */
    fun calibrateFromGravityVector(gx: Float, gy: Float, gz: Float): Boolean {
        val magnitude = sqrt(gx * gx + gy * gy + gz * gz)
        // Earth gravity should be within plausible bounds [7.0, 12.0] m/s²
        if (magnitude < 7.0f || magnitude > 12.0f) {
            return false
        }

        // Up is opposite to gravity
        unitUpX = -gx / magnitude
        unitUpY = -gy / magnitude
        unitUpZ = -gz / magnitude
        isCalibrated = true
        return true
    }

    /**
     * Projects any dynamic linear acceleration vector onto the vehicle's vertical axis.
     * This isolates vertical road surface shocks (potholes, speed bumps) regardless
     * of whether the smartphone is mounted upright, inclined, or in landscape.
     */
    fun computeVehicleVerticalAcceleration(ax: Float, ay: Float, az: Float): Float {
        if (!isCalibrated) {
            // Default assumption: device Z or Y is roughly upright
            return az
        }
        return (ax * unitUpX) + (ay * unitUpY) + (az * unitUpZ)
    }

    fun reset() {
        unitUpX = 0.0f
        unitUpY = 0.0f
        unitUpZ = 1.0f
        isCalibrated = false
    }
}
