package com.example.roadintelligence.simulation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleKinematicsTest {

    @Test
    fun testComputeNextPositionEast() {
        val startLat = 0.0
        val startLon = 0.0
        val distanceMeters = 1000.0 // 1 km
        val headingDeg = 90.0f // Due East

        val (newLat, newLon) = VehicleKinematics.computeNextPosition(
            latDeg = startLat,
            lonDeg = startLon,
            distanceMeters = distanceMeters,
            headingDeg = headingDeg
        )

        // Latitude should remain near 0
        assertEquals(0.0, newLat, 0.0001)
        // 1000m on equator is approx 1000 / (6371000 * 2 * pi / 360) = ~0.008993 degrees
        assertEquals(0.008993, newLon, 0.0001)
    }

    @Test
    fun testComputeNextPositionNorth() {
        val startLat = 12.9716
        val startLon = 77.5946
        val distanceMeters = 500.0 // 500 meters
        val headingDeg = 0.0f // Due North

        val (newLat, newLon) = VehicleKinematics.computeNextPosition(
            latDeg = startLat,
            lonDeg = startLon,
            distanceMeters = distanceMeters,
            headingDeg = headingDeg
        )

        // Longitude should remain identical
        assertEquals(startLon, newLon, 0.00001)
        // Latitude should increase
        assertTrue(newLat > startLat)

        // Verify distance using reverse calculation
        val calculatedDistance = VehicleKinematics.computeDistanceMeters(startLat, startLon, newLat, newLon)
        assertEquals(distanceMeters, calculatedDistance, 0.1)
    }

    @Test
    fun testComputeInitialBearing() {
        // From (0,0) to (0, 1) is East (90 deg)
        val bearingEast = VehicleKinematics.computeInitialBearing(0.0, 0.0, 0.0, 1.0)
        assertEquals(90.0f, bearingEast, 0.1f)

        // From (0,0) to (1, 0) is North (0 deg)
        val bearingNorth = VehicleKinematics.computeInitialBearing(0.0, 0.0, 1.0, 0.0)
        assertEquals(0.0f, bearingNorth, 0.1f)

        // From (0,0) to (-1, 0) is South (180 deg)
        val bearingSouth = VehicleKinematics.computeInitialBearing(0.0, 0.0, -1.0, 0.0)
        assertEquals(180.0f, bearingSouth, 0.1f)
    }

    @Test
    fun testUpdateSpeedAcceleration() {
        val currentSpeed = 0.0f
        val targetSpeed = 10.0f // 10 m/s (~36 km/h)
        val accelRate = 2.0f // 2 m/s^2
        val dt = 1.0f // 1 second

        val (nextSpeed, effectiveAccel) = VehicleKinematics.updateSpeed(currentSpeed, targetSpeed, accelRate, dt)
        assertEquals(2.0f, nextSpeed, 0.01f)
        assertEquals(2.0f, effectiveAccel, 0.01f)

        // Next 4 seconds
        val (finalSpeed, _) = VehicleKinematics.updateSpeed(2.0f, targetSpeed, accelRate, 4.0f)
        assertEquals(10.0f, finalSpeed, 0.01f)
    }

    @Test
    fun testUpdateSpeedBrakingAndEmergencyDeceleration() {
        val currentSpeed = 20.0f // 20 m/s (~72 km/h)
        val targetSpeed = 0.0f
        val normalBrakeRate = 2.5f
        val dt = 1.0f

        val (speedAfterBrake, effectiveDecel) = VehicleKinematics.updateSpeed(currentSpeed, targetSpeed, normalBrakeRate, dt)
        assertEquals(17.5f, speedAfterBrake, 0.01f)
        assertEquals(-2.5f, effectiveDecel, 0.01f)

        // Emergency braking at 8.0 m/s^2 for 2 seconds
        val (speedAfterEmergency, emergencyDecel) = VehicleKinematics.updateSpeed(16.0f, 0.0f, 8.0f, 2.0f)
        assertEquals(0.0f, speedAfterEmergency, 0.01f)
        assertEquals(-8.0f, emergencyDecel, 0.01f)
    }

    @Test
    fun testUpdateHeadingCrossingZeroDegrees() {
        // Turn from 350 deg clockwise to 10 deg (shortest delta = +20 deg)
        val currentHeading = 350.0f
        val targetHeading = 10.0f
        val turnRate = 30.0f // 30 deg/sec
        val dt = 0.5f // 15 deg step

        val (nextHeading, effectiveRate) = VehicleKinematics.updateHeading(currentHeading, targetHeading, turnRate, dt)
        // 350 + 15 = 365 = 5 deg
        assertEquals(5.0f, nextHeading, 0.1f)
        assertTrue(effectiveRate > 0.0f) // Clockwise
    }

    @Test
    fun testImuMotionForcesEstimation() {
        // Cruising forward at 15 m/s with 0 turn
        val (cruisingX, cruisingY, cruisingZ) = VehicleKinematics.estimateImuMotion(
            speedMps = 15.0f,
            accelerationMps2 = 0.0f,
            turnRateDegPerSec = 0.0f
        )
        assertEquals(0.0f, cruisingX, 0.01f) // No lateral force
        assertEquals(0.0f, cruisingY, 0.01f) // No longitudinal force
        assertEquals(9.81f, cruisingZ, 0.01f) // 1G vertical

        // Hard braking (-8.0 m/s^2)
        val (_, brakeY, _) = VehicleKinematics.estimateImuMotion(
            speedMps = 10.0f,
            accelerationMps2 = -8.0f,
            turnRateDegPerSec = 0.0f
        )
        assertEquals(-8.0f, brakeY, 0.01f)

        // Pothole impact (transient vertical roughness = 12.0 m/s^2)
        val (_, _, potholeZ) = VehicleKinematics.estimateImuMotion(
            speedMps = 10.0f,
            accelerationMps2 = 0.0f,
            turnRateDegPerSec = 0.0f,
            roadRoughnessMps2 = 12.0f
        )
        assertEquals(21.81f, potholeZ, 0.01f)
    }
}
