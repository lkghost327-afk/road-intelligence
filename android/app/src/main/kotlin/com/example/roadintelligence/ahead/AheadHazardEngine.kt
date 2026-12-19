package com.example.roadintelligence.ahead

import com.example.roadintelligence.data.local.CachedHazardEntity
import com.example.roadintelligence.data.local.RoadDatabase
import com.example.roadintelligence.data.remote.AheadHazardDto
import com.example.roadintelligence.data.remote.RoadSafetyApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.*

/**
 * State representing a live ahead-of-vehicle road hazard alert.
 */
data class AheadAlert(
    val hazardId: String,
    val eventType: String,
    val latitude: Double,
    val longitude: Double,
    val distanceAheadMeters: Float,
    val lateralOffsetMeters: Float,
    val estimatedTimeToReachSeconds: Float?,
    val severity: Float,
    val confidence: Float,
    val verificationStatus: String,
    val source: String,
    val alertTitle: String,
    val alertMessage: String,
    val isDiagnostic: Boolean = false,
    val firstTriggeredUtcMs: Long = System.currentTimeMillis(),
    val lastUpdatedUtcMs: Long = System.currentTimeMillis()
)

/**
 * Ahead-of-Vehicle Hazard Engine (Phase 4 & Phase 5).
 *
 * Implements high-precision forward corridor matching, bearing calculation,
 * and alert hysteresis/deduplication to suppress spurious warnings and GPS jitter.
 * Operates offline using Room/SQLite cached hazards and V2V mesh warnings,
 * and syncs online with the backend when connected.
 *
 * NOTE: Diagnostic advisory only; not an automotive collision-avoidance system.
 */
class AheadHazardEngine(
    private val database: RoadDatabase,
    private val apiProvider: () -> RoadSafetyApi? = { null }
) {
    companion object {
        private const val EARTH_RADIUS_M = 6371000.0
        private const val DEFAULT_LOOKAHEAD_METERS = 1000.0f
        private const val DEFAULT_CORRIDOR_HALF_WIDTH_M = 25.0f
        private const val PASSED_HAZARD_HYSTERESIS_METERS = -15.0f // Allow 15m behind before clearing
    }

    private val _activeAlerts = MutableStateFlow<List<AheadAlert>>(emptyList())
    val activeAlerts: StateFlow<List<AheadAlert>> = _activeAlerts.asStateFlow()

    private val _primaryAlert = MutableStateFlow<AheadAlert?>(null)
    val primaryAlert: StateFlow<AheadAlert?> = _primaryAlert.asStateFlow()

    // Internal hysteresis tracking map: hazardId -> AheadAlert
    private val alertTracker = ConcurrentHashMap<String, AheadAlert>()

    /**
     * Evaluates ahead hazards based on current vehicle kinematics.
     */
    suspend fun evaluate(
        vehicleLat: Double?,
        vehicleLon: Double?,
        vehicleHeadingDeg: Float?,
        speedMps: Float = 0.0f,
        gpsAccuracyM: Float = 5.0f,
        lookaheadMeters: Float = DEFAULT_LOOKAHEAD_METERS,
        corridorHalfWidthM: Float = DEFAULT_CORRIDOR_HALF_WIDTH_M,
        includeDiagnostic: Boolean = false
    ) = withContext(Dispatchers.Default) {
        if (vehicleLat == null || vehicleLon == null || vehicleHeadingDeg == null) {
            clearAlerts()
            return@withContext
        }

        val nowMs = System.currentTimeMillis()
        val candidateHazards = mutableListOf<CachedHazardEntity>()

        // 1. Load offline cached hazards from local SQLite
        try {
            candidateHazards.addAll(database.getAllCachedHazards())
        } catch (_: Exception) {}

        // 2. Also load direct V2V warnings from local SQLite
        try {
            val v2vWarnings = database.getAllReceivedWarnings()
            for (w in v2vWarnings) {
                candidateHazards.add(
                    CachedHazardEntity(
                        hazardId = w.eventId,
                        eventType = w.eventType,
                        latitude = w.latitude,
                        longitude = w.longitude,
                        status = "V2V_MESH",
                        riskScore = 80,
                        riskCategory = "HIGH",
                        confidence = w.confidence,
                        severity = w.severity,
                        gpsUncertaintyM = w.gpsAccuracyM,
                        reportCount = 1,
                        firstSeenUtcMs = w.receivedAtUtc,
                        lastSeenUtcMs = w.receivedAtUtc,
                        cachedAtUtcMs = nowMs,
                        isDiagnostic = w.isDiagnostic,
                        source = "V2V"
                    )
                )
            }
        } catch (_: Exception) {}

        // 3. Optional online sync with backend if available
        try {
            val api = apiProvider()
            if (api != null) {
                val resp = api.getAheadHazards(
                    lat = vehicleLat,
                    lon = vehicleLon,
                    heading = vehicleHeadingDeg,
                    speedMps = speedMps,
                    accuracyM = gpsAccuracyM,
                    lookaheadMeters = lookaheadMeters,
                    corridorHalfWidthM = corridorHalfWidthM
                )
                if (resp.isSuccessful) {
                    resp.body()?.hazardsAhead?.forEach { dto ->
                        candidateHazards.add(
                            CachedHazardEntity(
                                hazardId = dto.hazardId ?: dto.eventId,
                                eventType = dto.type,
                                latitude = dto.latitude,
                                longitude = dto.longitude,
                                status = dto.verificationStatus,
                                riskScore = (dto.severity * 100).roundToInt(),
                                confidence = dto.confidence.toDouble(),
                                severity = dto.severity.toDouble(),
                                gpsUncertaintyM = dto.uncertaintyRadiusM,
                                isDiagnostic = dto.isDiagnostic,
                                isSimulated = dto.isSimulated,
                                source = dto.source
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {}

        // 4. Calculate forward corridor geometry
        val evaluatedAlerts = mutableListOf<AheadAlert>()

        for (h in candidateHazards) {
            if (!includeDiagnostic && (h.isDiagnostic || h.isSimulated)) {
                continue
            }

            val dist = haversineDistanceM(vehicleLat, vehicleLon, h.latitude, h.longitude)
            if (dist > lookaheadMeters + gpsAccuracyM + 50.0) {
                continue
            }

            val bearingToHazard = initialBearingDeg(vehicleLat, vehicleLon, h.latitude, h.longitude)
            val relBearing = signedRelativeBearingDeg(bearingToHazard, vehicleHeadingDeg)
            val absRel = abs(relBearing)

            // Calculate forward distance and lateral cross-track distance
            val rad = Math.toRadians(relBearing.toDouble())
            val dAhead = (dist * cos(rad)).toFloat()
            val dCross = (dist * abs(sin(rad))).toFloat()

            // Check if already tracking this alert (hysteresis logic)
            val existing = alertTracker[h.hazardId]

            // Check if passed vehicle: once vehicle passes beyond hysteresis margin (-15m), clear it
            if (dAhead < PASSED_HAZARD_HYSTERESIS_METERS) {
                alertTracker.remove(h.hazardId)
                continue
            }

            // Suppression check: behind vehicle or perpendicular
            val isAhead = if (existing != null) {
                // If already active, use broader tolerance to prevent flickering from minor jitter
                absRel <= 95.0f && dAhead > PASSED_HAZARD_HYSTERESIS_METERS
            } else {
                absRel < 85.0f && dAhead > 0.0f
            }

            if (!isAhead) {
                alertTracker.remove(h.hazardId)
                continue
            }

            // Lateral corridor tolerance (e.g. 25m + half GPS uncertainty)
            val effectiveHalfWidth = corridorHalfWidthM + (gpsAccuracyM * 0.5f)
            val withinCorridor = (dCross <= effectiveHalfWidth) || (dist <= 80.0 && absRel <= 35.0f)

            if (!withinCorridor) {
                if (existing != null && dCross > effectiveHalfWidth * 1.5f) {
                    alertTracker.remove(h.hazardId)
                }
                continue
            }

            // Calculate estimated time to reach
            val eta = if (speedMps >= 1.0f && dAhead > 0.0f) {
                dAhead / speedMps
            } else null

            val (title, msg) = formatAlertText(h.eventType, dAhead)

            val alert = AheadAlert(
                hazardId = h.hazardId,
                eventType = h.eventType,
                latitude = h.latitude,
                longitude = h.longitude,
                distanceAheadMeters = max(5.0f, dAhead),
                lateralOffsetMeters = dCross,
                estimatedTimeToReachSeconds = eta,
                severity = h.severity.toFloat(),
                confidence = h.confidence.toFloat(),
                verificationStatus = h.status,
                source = h.source,
                alertTitle = title,
                alertMessage = msg,
                isDiagnostic = h.isDiagnostic,
                firstTriggeredUtcMs = existing?.firstTriggeredUtcMs ?: nowMs,
                lastUpdatedUtcMs = nowMs
            )

            alertTracker[h.hazardId] = alert
            evaluatedAlerts.add(alert)
        }

        // Sort by distance ahead (closest first)
        evaluatedAlerts.sortBy { it.distanceAheadMeters }

        _activeAlerts.value = evaluatedAlerts
        _primaryAlert.value = evaluatedAlerts.firstOrNull()
    }

    fun dismissPrimaryAlert() {
        val current = _primaryAlert.value ?: return
        alertTracker.remove(current.hazardId)
        val remaining = _activeAlerts.value.filter { it.hazardId != current.hazardId }
        _activeAlerts.value = remaining
        _primaryAlert.value = remaining.firstOrNull()
    }

    fun clearAlerts() {
        alertTracker.clear()
        _activeAlerts.value = emptyList()
        _primaryAlert.value = null
    }

    private fun haversineDistanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(max(0.0, 1.0 - a)))
        return EARTH_RADIUS_M * c
    }

    private fun initialBearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val dLon = Math.toRadians(lon2 - lon1)
        val y = sin(dLon) * cos(Math.toRadians(lat2))
        val x = cos(Math.toRadians(lat1)) * sin(Math.toRadians(lat2)) -
                sin(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * cos(dLon)
        val b = Math.toDegrees(atan2(y, x)).toFloat()
        return (b + 360.0f) % 360.0f
    }

    private fun signedRelativeBearingDeg(targetBearing: Float, vehicleHeading: Float): Float {
        return (targetBearing - vehicleHeading + 540.0f) % 360.0f - 180.0f
    }

    private fun formatAlertText(eventType: String, distanceM: Float): Pair<String, String> {
        val d = max(5, distanceM.roundToInt())
        val t = eventType.lowercase()
        return when {
            "pothole" in t -> Pair(
                "POTHOLE REPORTED AHEAD",
                "Road depression in ${d}m. Reduce speed and maintain lane."
            )
            "speed_hump" in t || "speed_breaker" in t -> Pair(
                "SPEED BREAKER AHEAD",
                "Elevated speed hump in ${d}m. Prepare to brake smoothly."
            )
            "crack" in t || "damage" in t -> Pair(
                "DAMAGED SURFACE AHEAD",
                "Asphalt distress in ${d}m. Exercise caution."
            )
            "accident" in t -> Pair(
                "ACCIDENT REPORTED AHEAD",
                "Verified vehicle collision in ${d}m. Slow down and expect congestion."
            )
            else -> Pair(
                "ROAD OBSTRUCTION AHEAD",
                "Hazardous condition in ${d}m. Scan roadway."
            )
        }
    }
}
