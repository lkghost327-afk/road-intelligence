package com.example.roadintelligence.simulation

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure mathematical functions for vehicle kinematics, geodesic displacement,
 * speed transitions, turning geometry, and IMU sensor estimation.
 */
object VehicleKinematics {

    private const val EARTH_RADIUS_METERS = 6_371_000.0

    /**
     * Projects a starting (lat, lon) along a heading for a specified distance.
     * Uses the forward geodesic formula on a spherical Earth model.
     *
     * @param latDeg Latitude in degrees [-90.0, 90.0]
     * @param lonDeg Longitude in degrees [-180.0, 180.0]
     * @param distanceMeters Distance traveled in meters (>= 0.0)
     * @param headingDeg Heading in degrees clockwise from True North [0.0, 360.0)
     * @return Pair of (newLatDeg, newLonDeg)
     */
    fun computeNextPosition(
        latDeg: Double,
        lonDeg: Double,
        distanceMeters: Double,
        headingDeg: Float
    ): Pair<Double, Double> {
        if (distanceMeters <= 0.00001) return Pair(latDeg, lonDeg)

        val latRad = Math.toRadians(latDeg)
        val lonRad = Math.toRadians(lonDeg)
        val headingRad = Math.toRadians(headingDeg.toDouble())
        val angularDist = distanceMeters / EARTH_RADIUS_METERS

        val sinLat = sin(latRad)
        val cosLat = cos(latRad)
        val sinDist = sin(angularDist)
        val cosDist = cos(angularDist)

        val nextLatRad = asin(sinLat * cosDist + cosLat * sinDist * cos(headingRad))
        val nextLonRad = lonRad + atan2(
            sin(headingRad) * sinDist * cosLat,
            cosDist - sinLat * sin(nextLatRad)
        )

        // Normalize longitude to [-180.0, 180.0]
        val normalizedLonDeg = ((Math.toDegrees(nextLonRad) + 540.0) % 360.0) - 180.0
        val normalizedLatDeg = Math.toDegrees(nextLatRad).coerceIn(-90.0, 90.0)

        return Pair(normalizedLatDeg, normalizedLonDeg)
    }

    /**
     * Calculates the great-circle distance between two coordinates in meters.
     */
    fun computeDistanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)

        val a = sin(dLat / 2.0) * sin(dLat / 2.0) +
                cos(rLat1) * cos(rLat2) * sin(dLon / 2.0) * sin(dLon / 2.0)
        val c = 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
        return EARTH_RADIUS_METERS * c
    }

    /**
     * Calculates the initial bearing from coordinate 1 to coordinate 2 in degrees [0, 360).
     */
    fun computeInitialBearing(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Float {
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)

        val y = sin(dLon) * cos(rLat2)
        val x = cos(rLat1) * sin(rLat2) - sin(rLat1) * cos(rLat2) * cos(dLon)
        val bearingRad = atan2(y, x)
        val bearingDeg = Math.toDegrees(bearingRad)
        return ((bearingDeg + 360.0) % 360.0).toFloat()
    }

    /**
     * Updates vehicle speed towards a target speed given acceleration/braking rate and time delta.
     *
     * @param currentSpeedMps Current speed in m/s
     * @param targetSpeedMps Target speed in m/s
     * @param accelerationMps2 Magnitude of acceleration/deceleration rate (m/s^2)
     * @param dtSeconds Elapsed time in seconds
     * @return Pair of (newSpeedMps, effectiveAccelerationMps2)
     */
    fun updateSpeed(
        currentSpeedMps: Float,
        targetSpeedMps: Float,
        accelerationMps2: Float,
        dtSeconds: Float
    ): Pair<Float, Float> {
        val target = targetSpeedMps.coerceAtLeast(0.0f)
        val rate = kotlin.math.abs(accelerationMps2).coerceAtLeast(0.1f)

        return when {
            kotlin.math.abs(currentSpeedMps - target) < 0.01f -> {
                Pair(target, 0.0f)
            }
            currentSpeedMps < target -> {
                val step = rate * dtSeconds
                val next = (currentSpeedMps + step).coerceAtMost(target)
                Pair(next, rate)
            }
            else -> {
                val step = rate * dtSeconds
                val next = (currentSpeedMps - step).coerceAtLeast(target)
                Pair(next, -rate)
            }
        }
    }

    /**
     * Updates vehicle heading towards a target heading along the shortest angular arc.
     *
     * @param currentHeadingDeg Current heading in degrees [0, 360)
     * @param targetHeadingDeg Target heading in degrees [0, 360)
     * @param turnRateDegPerSec Angular velocity in degrees per second
     * @param dtSeconds Elapsed time in seconds
     * @return Pair of (newHeadingDeg, effectiveTurnRateDegPerSec signed: positive = right/clockwise, negative = left)
     */
    fun updateHeading(
        currentHeadingDeg: Float,
        targetHeadingDeg: Float,
        turnRateDegPerSec: Float,
        dtSeconds: Float
    ): Pair<Float, Float> {
        // Shortest signed angle difference in [-180, 180]
        val diff = ((targetHeadingDeg - currentHeadingDeg + 540.0f) % 360.0f) - 180.0f

        if (kotlin.math.abs(diff) < 0.1f) {
            val normalized = (targetHeadingDeg % 360.0f + 360.0f) % 360.0f
            return Pair(normalized, 0.0f)
        }

        val maxStep = kotlin.math.abs(turnRateDegPerSec) * dtSeconds
        val actualStep = if (diff > 0) {
            kotlin.math.min(diff, maxStep)
        } else {
            kotlin.math.max(diff, -maxStep)
        }

        val newHeading = ((currentHeadingDeg + actualStep) % 360.0f + 360.0f) % 360.0f
        val effectiveTurnRate = actualStep / dtSeconds.coerceAtLeast(0.001f)
        return Pair(newHeading, effectiveTurnRate)
    }

    /**
     * Estimates 3-axis accelerometer values (m/s^2) and yaw rate (rad/s) from vehicle dynamics.
     *
     * @param speedMps Vehicle speed in m/s
     * @param accelerationMps2 Longitudinal acceleration (+ forward, - braking)
     * @param turnRateDegPerSec Yaw rate in degrees per second (+ right, - left)
     * @param roadRoughnessMps2 Simulated vertical disturbance (e.g. from pothole impact)
     * @return Triple of (rawAccelX, rawAccelY, rawAccelZ) in Android sensor frame
     */
    fun estimateImuMotion(
        speedMps: Float,
        accelerationMps2: Float,
        turnRateDegPerSec: Float,
        roadRoughnessMps2: Float = 0.0f
    ): Triple<Float, Float, Float> {
        // Android Sensor Coordinate System (portrait phone mounted on dash):
        // X-axis: horizontal right (lateral centripetal acceleration)
        // Y-axis: vertical up along phone screen (longitudinal vehicle acceleration)
        // Z-axis: perpendicular outward (gravity ~9.81 m/s^2 + vertical bump)
        val turnRateRad = Math.toRadians(turnRateDegPerSec.toDouble()).toFloat()
        val lateralCentripetal = speedMps * turnRateRad // m/s^2

        val accelX = lateralCentripetal
        val accelY = accelerationMps2
        val accelZ = 9.81f + roadRoughnessMps2

        return Triple(accelX, accelY, accelZ)
    }
}
