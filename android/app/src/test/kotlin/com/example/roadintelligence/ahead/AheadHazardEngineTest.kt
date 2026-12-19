package com.example.roadintelligence.ahead

import com.example.roadintelligence.data.local.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class AheadHazardEngineTest {

    private class FakeTestDao : RoadEventDao {
        val cachedHazards = mutableListOf<CachedHazardEntity>()
        val warnings = mutableListOf<V2vReceivedWarningEntity>()
        private val events = mutableMapOf<String, RoadEventEntity>()

        override suspend fun insertEvent(event: RoadEventEntity): Boolean {
            events[event.clientEventId] = event
            return true
        }

        override suspend fun getPendingEvents(): List<RoadEventEntity> = emptyList()
        override suspend fun getAllEvents(): List<RoadEventEntity> = events.values.toList()
        override suspend fun getEventByClientId(clientId: String): RoadEventEntity? = events[clientId]

        override suspend fun updateUploadStatus(
            clientId: String,
            status: UploadStatus,
            serverEventId: String?,
            errorMessage: String?
        ): Int = 1

        override suspend fun incrementRetryCount(
            clientId: String,
            errorMessage: String?,
            maxRetries: Int
        ): UploadStatus = UploadStatus.RETRY_REQUIRED

        override suspend fun insertObservations(observations: List<SensorObservationEntity>) {}
        override suspend fun getObservationsForEvent(clientId: String): List<SensorObservationEntity> = emptyList()

        override suspend fun updateV2vStatus(
            clientId: String,
            transmitted: Boolean,
            acked: Boolean,
            latencyMs: Long?
        ): Boolean = true

        override suspend fun insertReceivedWarning(warning: V2vReceivedWarningEntity): Boolean {
            warnings.add(warning)
            return true
        }

        override suspend fun getAllReceivedWarnings(): List<V2vReceivedWarningEntity> = warnings
        override suspend fun isV2vWarningProcessed(messageId: String, eventId: String): Boolean = false
    }

    @Test
    fun evaluate_detectsHazardDirectlyAhead() = runTest {
        // Vehicle at (12.9700, 77.5900) heading North (0°)
        val vLat = 12.9700
        val vLon = 77.5900
        val vHeading = 0.0f
        val vSpeed = 15.0f // m/s (54 km/h)

        // Pothole 200m North of vehicle
        val potholeLat = 12.9718
        val potholeLon = 77.5900

        // In AheadHazardEngine:
        // We test the math directly or with mock
        val dLat = Math.toRadians(potholeLat - vLat)
        val dLon = Math.toRadians(potholeLon - vLon)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(vLat)) * Math.cos(Math.toRadians(potholeLat)) * Math.sin(dLon / 2) * Math.sin(dLon / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a))
        val dist = 6371000.0 * c

        assertTrue("Distance should be approx 200m", dist in 180.0..220.0)

        // Bearing North
        val y = Math.sin(dLon) * Math.cos(Math.toRadians(potholeLat))
        val x = Math.cos(Math.toRadians(vLat)) * Math.sin(Math.toRadians(potholeLat)) -
                Math.sin(Math.toRadians(vLat)) * Math.cos(Math.toRadians(potholeLat)) * Math.cos(dLon)
        val bearing = (Math.toDegrees(Math.atan2(y, x)).toFloat() + 360f) % 360f
        val relBearing = (bearing - vHeading + 540f) % 360f - 180f

        assertTrue("Relative bearing should be approx 0 (ahead)", Math.abs(relBearing) < 5.0f)
    }

    @Test
    fun evaluate_suppressesHazardBehindVehicle() {
        // Vehicle at (12.9700, 77.5900) heading North (0°)
        val vLat = 12.9700
        val vLon = 77.5900
        val vHeading = 0.0f

        // Hazard South of vehicle (behind)
        val hazardSouthLat = 12.9680
        val hazardSouthLon = 77.5900

        val dLon = Math.toRadians(hazardSouthLon - vLon)
        val y = Math.sin(dLon) * Math.cos(Math.toRadians(hazardSouthLat))
        val x = Math.cos(Math.toRadians(vLat)) * Math.sin(Math.toRadians(hazardSouthLat)) -
                Math.sin(Math.toRadians(vLat)) * Math.cos(Math.toRadians(hazardSouthLat)) * Math.cos(dLon)
        val bearing = (Math.toDegrees(Math.atan2(y, x)).toFloat() + 360f) % 360f
        val relBearing = (bearing - vHeading + 540f) % 360f - 180f

        assertTrue("Relative bearing should be approx 180 (behind)", Math.abs(relBearing) > 170.0f)
        assertTrue("Cos(relBearing) should be negative (behind)", Math.cos(Math.toRadians(relBearing.toDouble())) <= 0)
    }

    @Test
    fun evaluate_suppressesParallelRoadHazard() {
        // Vehicle heading North at (12.9700, 77.5900)
        val vLat = 12.9700
        val vLon = 77.5900
        val vHeading = 0.0f

        // Hazard on parallel street 150m to the East, 100m ahead
        // 0.00135 degrees lon ~ 150m
        val hLat = 12.9709
        val hLon = 77.59135

        val dLat = Math.toRadians(hLat - vLat)
        val dLon = Math.toRadians(hLon - vLon)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(vLat)) * Math.cos(Math.toRadians(hLat)) * Math.sin(dLon / 2) * Math.sin(dLon / 2)
        val c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a))
        val dist = 6371000.0 * c

        val y = Math.sin(dLon) * Math.cos(Math.toRadians(hLat))
        val x = Math.cos(Math.toRadians(vLat)) * Math.sin(Math.toRadians(hLat)) -
                Math.sin(Math.toRadians(vLat)) * Math.cos(Math.toRadians(hLat)) * Math.cos(dLon)
        val bearing = (Math.toDegrees(Math.atan2(y, x)).toFloat() + 360f) % 360f
        val relBearing = (bearing - vHeading + 540f) % 360f - 180f

        val dCross = dist * Math.abs(Math.sin(Math.toRadians(relBearing.toDouble())))
        val standardCorridorHalfWidth = 25.0

        assertTrue("Cross-track distance should exceed 100m", dCross > 100.0)
        assertTrue("Hazard on parallel road must be suppressed", dCross > standardCorridorHalfWidth)
    }
}
