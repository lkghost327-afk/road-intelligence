package com.example.roadintelligence.sensor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorCalibrationTest {

    @Test
    fun calibrateFromGravityVector_flatSurface_calibratesCorrectly() {
        val calibration = SensorCalibration()
        assertFalse(calibration.isCalibrated)

        // Flat on dashboard, screen facing sky: gx=0, gy=0, gz=-9.81
        val success = calibration.calibrateFromGravityVector(0f, 0f, -9.81f)
        assertTrue(success)
        assertTrue(calibration.isCalibrated)

        // Upward bump of 5 m/s² on device Z
        val vertShock = calibration.computeVehicleVerticalAcceleration(0f, 0f, 5.0f)
        assertEquals(5.0f, vertShock, 0.05f)
    }

    @Test
    fun calibrateFromGravityVector_uprightWindshieldMount_calibratesCorrectly() {
        val calibration = SensorCalibration()

        // Upright in portrait car mount: gravity pulls down along device Y axis (gy=-9.81)
        val success = calibration.calibrateFromGravityVector(0f, -9.81f, 0f)
        assertTrue(success)

        // Road bump produces vertical acceleration along device Y axis
        val vertShock = calibration.computeVehicleVerticalAcceleration(0f, 4.5f, 0f)
        assertEquals(4.5f, vertShock, 0.05f)

        // Lateral acceleration along device X should not leak into vertical shock
        val lateralLeak = calibration.computeVehicleVerticalAcceleration(3.0f, 0f, 0f)
        assertEquals(0.0f, lateralLeak, 0.01f)
    }

    @Test
    fun calibrateFromGravityVector_abnormalMagnitude_rejects() {
        val calibration = SensorCalibration()
        // Absurd gravity magnitude (e.g. 50 m/s²) during violent shaking
        val success = calibration.calibrateFromGravityVector(0f, 0f, 50f)
        assertFalse(success)
        assertFalse(calibration.isCalibrated)
    }
}
