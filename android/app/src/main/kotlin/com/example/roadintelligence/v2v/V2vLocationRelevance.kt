package com.example.roadintelligence.v2v

import kotlin.math.*

/**
 * Result of evaluating location relevance between an incoming hazard and the receiving vehicle.
 */
data class DistanceCalculationResult(
    val distanceMeters: Double?,
    val relativeBearingDeg: Float?,
    val uncertaintyMeters: Float?,
    val isLocationValid: Boolean,
    val relevanceDescription: String,
    val isWithinThreshold: Boolean
)

/**
 * Geodesic distance calculation and location relevance evaluator for direct V2V warnings.
 * Uses the Haversine formula and accounts for receiver and sender GPS horizontal accuracy.
 *
 * NOTE: This is a diagnostic demonstration component and NOT a certified automotive collision-avoidance system.
 */
object V2vLocationRelevance {
    private const val EARTH_RADIUS_METERS = 6371000.0

    /**
     * Evaluates whether an incoming hazard event is geographically relevant to the local receiver.
     *
     * @param hazardLat Latitude of the hazard in WGS-84 decimal degrees.
     * @param hazardLon Longitude of the hazard in WGS-84 decimal degrees.
     * @param hazardGpsAccuracyM Horizontal accuracy radius reported by hazard sender (in metres).
     * @param receiverLat Current latitude of the local receiving vehicle.
     * @param receiverLon Current longitude of the local receiving vehicle.
     * @param receiverGpsAccuracyM Current horizontal accuracy radius of local vehicle (in metres).
     * @param relevanceRadiusMeters Maximum threshold radius in metres (default 1000.0m).
     */
    fun evaluateRelevance(
        hazardLat: Double,
        hazardLon: Double,
        hazardGpsAccuracyM: Float,
        receiverLat: Double?,
        receiverLon: Double?,
        receiverGpsAccuracyM: Float?,
        relevanceRadiusMeters: Double = 1000.0
    ): DistanceCalculationResult {
        // Guard 1: Missing receiver GPS
        if (receiverLat == null || receiverLon == null) {
            return DistanceCalculationResult(
                distanceMeters = null,
                relativeBearingDeg = null,
                uncertaintyMeters = null,
                isLocationValid = false,
                relevanceDescription = "Receiver GPS unavailable; alert preserved with unverified distance",
                isWithinThreshold = true // Always preserve alert when location cannot be determined
            )
        }

        // Guard 2: Out of bounds coordinates
        if (hazardLat < -90.0 || hazardLat > 90.0 || hazardLon < -180.0 || hazardLon > 180.0 ||
            receiverLat < -90.0 || receiverLat > 90.0 || receiverLon < -180.0 || receiverLon > 180.0
        ) {
            return DistanceCalculationResult(
                distanceMeters = null,
                relativeBearingDeg = null,
                uncertaintyMeters = null,
                isLocationValid = false,
                relevanceDescription = "Coordinates out of bounds; unverified distance",
                isWithinThreshold = true
            )
        }

        // Haversine formula for geodesic distance
        val dLat = Math.toRadians(hazardLat - receiverLat)
        val dLon = Math.toRadians(hazardLon - receiverLon)
        val rLat1 = Math.toRadians(receiverLat)
        val rLat2 = Math.toRadians(hazardLat)

        val a = sin(dLat / 2).pow(2) + cos(rLat1) * cos(rLat2) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        val distance = EARTH_RADIUS_METERS * c

        // Combined horizontal uncertainty (root-sum-square or linear addition)
        val recAcc = receiverGpsAccuracyM ?: 15.0f
        val totalUncertainty = recAcc + hazardGpsAccuracyM

        // Relative initial bearing from receiver towards hazard
        val y = sin(dLon) * cos(rLat2)
        val x = cos(rLat1) * sin(rLat2) - sin(rLat1) * cos(rLat2) * cos(dLon)
        var initialBearing = Math.toDegrees(atan2(y, x)).toFloat()
        if (initialBearing < 0.0f) initialBearing += 360.0f

        val withinThreshold = distance <= relevanceRadiusMeters
        val desc = when {
            recAcc > 50.0f -> "Low GPS accuracy (±${totalUncertainty.roundToInt()}m); approximate distance ${distance.roundToInt()}m"
            distance < 50.0 -> "Immediate hazard ahead: ${distance.roundToInt()}m (±${totalUncertainty.roundToInt()}m)"
            distance < 150.0 -> "Close hazard ahead: ${distance.roundToInt()}m (±${totalUncertainty.roundToInt()}m)"
            withinThreshold -> "Approaching hazard: ${distance.roundToInt()}m (±${totalUncertainty.roundToInt()}m)"
            else -> "Beyond warning threshold: ${distance.roundToInt()}m (±${totalUncertainty.roundToInt()}m)"
        }

        return DistanceCalculationResult(
            distanceMeters = distance,
            relativeBearingDeg = initialBearing,
            uncertaintyMeters = totalUncertainty,
            isLocationValid = true,
            relevanceDescription = desc,
            isWithinThreshold = withinThreshold
        )
    }
}
