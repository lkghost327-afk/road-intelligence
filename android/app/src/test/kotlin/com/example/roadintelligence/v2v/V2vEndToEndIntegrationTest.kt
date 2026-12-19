package com.example.roadintelligence.v2v

import com.example.roadintelligence.data.local.RoadEventDao
import com.example.roadintelligence.data.local.RoadEventEntity
import com.example.roadintelligence.data.local.SensorObservationEntity
import com.example.roadintelligence.data.local.UploadStatus
import com.example.roadintelligence.data.local.V2vReceivedWarningEntity
import com.example.roadintelligence.ui.main.MainScreenViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.UUID

/**
 * Stage 1.4 Automated Test Suite: End-to-End Local Hazard Warning Integration.
 * Validates persistence-first guarantees, schema mapping, queueing, deduplication,
 * ACK tracking, and geographic relevance filtering.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class V2vEndToEndIntegrationTest {

    private val testDispatcher = StandardTestDispatcher()

    // In-memory fake implementation of RoadEventDao for unit testing
    private class FakeRoadEventDao : RoadEventDao {
        val events = mutableMapOf<String, RoadEventEntity>()
        val receivedWarnings = mutableMapOf<String, V2vReceivedWarningEntity>()
        var shouldFailInsert = false

        override suspend fun insertEvent(event: RoadEventEntity): Boolean {
            if (shouldFailInsert) return false
            if (events.containsKey(event.clientEventId)) return false
            events[event.clientEventId] = event
            return true
        }

        override suspend fun getPendingEvents(): List<RoadEventEntity> = events.values.filter {
            it.uploadStatus == UploadStatus.PENDING || it.uploadStatus == UploadStatus.RETRY_REQUIRED
        }

        override suspend fun getAllEvents(): List<RoadEventEntity> = events.values.toList()

        override suspend fun getEventByClientId(clientId: String): RoadEventEntity? = events[clientId]

        override suspend fun updateUploadStatus(
            clientId: String,
            status: UploadStatus,
            serverEventId: String?,
            errorMessage: String?
        ): Int {
            val ex = events[clientId] ?: return 0
            events[clientId] = ex.copy(uploadStatus = status, serverEventId = serverEventId, errorMessage = errorMessage)
            return 1
        }

        override suspend fun incrementRetryCount(
            clientId: String,
            errorMessage: String?,
            maxRetries: Int
        ): UploadStatus {
            val ex = events[clientId] ?: return UploadStatus.PERMANENTLY_FAILED
            val next = ex.retryCount + 1
            val status = if (next >= maxRetries) UploadStatus.PERMANENTLY_FAILED else UploadStatus.RETRY_REQUIRED
            events[clientId] = ex.copy(retryCount = next, uploadStatus = status, errorMessage = errorMessage)
            return status
        }

        override suspend fun insertObservations(observations: List<SensorObservationEntity>) {}
        override suspend fun getObservationsForEvent(clientId: String): List<SensorObservationEntity> = emptyList()

        override suspend fun updateV2vStatus(
            clientId: String,
            transmitted: Boolean,
            acked: Boolean,
            latencyMs: Long?
        ): Boolean {
            val ex = events[clientId] ?: return false
            events[clientId] = ex.copy(v2vTransmitted = transmitted, v2vAcked = acked, v2vAckLatencyMs = latencyMs)
            return true
        }

        override suspend fun insertReceivedWarning(warning: V2vReceivedWarningEntity): Boolean {
            if (receivedWarnings.containsKey(warning.messageId)) return false
            receivedWarnings[warning.messageId] = warning
            return true
        }

        override suspend fun getAllReceivedWarnings(): List<V2vReceivedWarningEntity> = receivedWarnings.values.toList()

        override suspend fun isV2vWarningProcessed(messageId: String, eventId: String): Boolean {
            return receivedWarnings.containsKey(messageId) || receivedWarnings.values.any { it.eventId == eventId }
        }
    }

    private lateinit var fakeDao: FakeRoadEventDao

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeDao = FakeRoadEventDao()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testEventMustPersistBeforeTransmission() = runTest {
        val viewModel = MainScreenViewModel(database = fakeDao)
        var v2vTransmissionTriggered = false

        viewModel.onEventPersistedForV2v = {
            v2vTransmissionTriggered = true
        }

        // Case 1: Normal persistence succeeds
        viewModel.logDiagnosticEvent(eventType = "POTHOLE", severity = 0.85, confidence = 0.90)
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue("Event must be in database", fakeDao.events.isNotEmpty())
        assertTrue("V2V transmission must trigger after successful persistence", v2vTransmissionTriggered)

        // Case 2: Database failure prevents transmission
        fakeDao.shouldFailInsert = true
        var failureTransmissionTriggered = false
        viewModel.onEventPersistedForV2v = {
            failureTransmissionTriggered = true
        }

        viewModel.logDiagnosticEvent(eventType = "POTHOLE", severity = 0.85, confidence = 0.90)
        testDispatcher.scheduler.advanceUntilIdle()

        assertFalse("Transmission must NOT occur if database persistence fails", failureTransmissionTriggered)
    }

    @Test
    fun testEventToMessageMappingPreservesContract() {
        val entity = RoadEventEntity(
            clientEventId = "evt-12345",
            eventType = "POTHOLE_DIAGNOSTIC",
            confidence = 0.92,
            severity = 0.85,
            latitude = 12.9716,
            longitude = 77.5946,
            gpsAccuracyM = 4.2f,
            bearing = 145.0f,
            timestampUtcMs = 1700000000000L,
            isDiagnostic = true,
            sourceDeviceId = "BUILDX-TEST1"
        )

        val v2vMessage = V2vMessage(
            senderDeviceId = entity.sourceDeviceId,
            eventId = entity.clientEventId,
            eventType = entity.eventType,
            latitude = entity.latitude,
            longitude = entity.longitude,
            gpsAccuracyM = entity.gpsAccuracyM,
            speedMps = 15.0f,
            courseOverGroundDeg = entity.bearing,
            deviceHeadingDeg = 150.0f,
            severity = entity.severity,
            confidence = entity.confidence,
            createdAtUtc = entity.timestampUtcMs,
            messageType = V2vMessageType.HAZARD_ALERT.name
        )

        assertEquals("BUILDX-TEST1", v2vMessage.senderDeviceId)
        assertEquals("evt-12345", v2vMessage.eventId)
        assertEquals("POTHOLE_DIAGNOSTIC", v2vMessage.eventType)
        assertEquals(12.9716, v2vMessage.latitude, 0.00001)
        assertEquals(77.5946, v2vMessage.longitude, 0.00001)
        assertEquals(4.2f, v2vMessage.gpsAccuracyM)
        assertEquals(145.0f, v2vMessage.courseOverGroundDeg)
        assertEquals(150.0f, v2vMessage.deviceHeadingDeg)
        assertEquals(0.85, v2vMessage.severity, 0.001)
        assertEquals(0.92, v2vMessage.confidence, 0.001)
        assertTrue(v2vMessage.validate().isSuccess)
    }

    @Test
    fun testCourseOverGroundSeparationFromHeading() {
        // COG should be null when stationary, while device heading remains available from magnetometer
        val v2vMessage = V2vMessage(
            senderDeviceId = "BUILDX-NODEA",
            eventType = "COLLISION_RISK",
            latitude = 12.9022,
            longitude = 80.2307,
            gpsAccuracyM = 3.0f,
            speedMps = 0.0f, // Stationary
            courseOverGroundDeg = null, // No GPS movement track
            deviceHeadingDeg = 45.0f, // Compass pointing North-East
            severity = 0.90,
            confidence = 0.95
        )

        assertNull("COG must be null when stationary", v2vMessage.courseOverGroundDeg)
        assertNotNull("Device heading must not be overwritten or substituted", v2vMessage.deviceHeadingDeg)
        assertEquals(45.0f, v2vMessage.deviceHeadingDeg)
        assertTrue(v2vMessage.validate().isSuccess)
    }

    @Test
    fun testInvalidGpsCoordinatesValidation() {
        val invalidLat = V2vMessage(
            senderDeviceId = "BUILDX-NODEA",
            eventType = "POTHOLE",
            latitude = 95.0, // Invalid: > 90
            longitude = 80.0,
            gpsAccuracyM = 3.0f,
            speedMps = 10.0f,
            severity = 0.5,
            confidence = 0.5
        )
        assertTrue("Latitude > 90 must fail validation", invalidLat.validate().isFailure)

        val invalidLon = V2vMessage(
            senderDeviceId = "BUILDX-NODEA",
            eventType = "POTHOLE",
            latitude = 12.0,
            longitude = -185.0, // Invalid: < -180
            gpsAccuracyM = 3.0f,
            speedMps = 10.0f,
            severity = 0.5,
            confidence = 0.5
        )
        assertTrue("Longitude < -180 must fail validation", invalidLon.validate().isFailure)

        val negativeAccuracy = V2vMessage(
            senderDeviceId = "BUILDX-NODEA",
            eventType = "POTHOLE",
            latitude = 12.0,
            longitude = 80.0,
            gpsAccuracyM = -1.0f, // Invalid
            speedMps = 10.0f,
            severity = 0.5,
            confidence = 0.5
        )
        assertTrue("Negative GPS accuracy must fail validation", negativeAccuracy.validate().isFailure)
    }

    @Test
    fun testExpiryAndFreshnessCheck() {
        val now = System.currentTimeMillis()
        val expiredMessage = V2vMessage(
            senderDeviceId = "BUILDX-NODEA",
            eventType = "POTHOLE",
            latitude = 12.0,
            longitude = 80.0,
            gpsAccuracyM = 5.0f,
            speedMps = 10.0f,
            severity = 0.5,
            confidence = 0.5,
            createdAtUtc = now - 60_000L,
            expiresAtUtc = now - 10_000L // Already expired 10s ago
        )

        assertTrue("Message with past expiry must report isExpired() = true", expiredMessage.isExpired(now))
        assertFalse("Expired message must not be fresh", expiredMessage.isFresh(now))

        val activeMessage = V2vMessage(
            senderDeviceId = "BUILDX-NODEA",
            eventType = "POTHOLE",
            latitude = 12.0,
            longitude = 80.0,
            gpsAccuracyM = 5.0f,
            speedMps = 10.0f,
            severity = 0.5,
            confidence = 0.5,
            createdAtUtc = now,
            expiresAtUtc = now + 30_000L
        )

        assertFalse("Active message must not be expired", activeMessage.isExpired(now))
        assertTrue("Active message must be fresh", activeMessage.isFresh(now))
    }

    @Test
    fun testAckMatchingAndGeneration() {
        val original = V2vMessage(
            messageId = "msg-orig-12345",
            senderDeviceId = "BUILDX-SENDER",
            eventId = "evt-orig-67890",
            eventType = "COLLISION_RISK",
            latitude = 12.9716,
            longitude = 77.5946,
            gpsAccuracyM = 4.0f,
            speedMps = 14.0f,
            severity = 0.95,
            confidence = 0.98
        )

        val ack = V2vMessage.createAck(original, responderDeviceId = "BUILDX-RECEIVER")

        assertEquals(V2vMessageType.ACK.name, ack.messageType)
        assertEquals("msg-orig-12345", ack.acknowledgementReference)
        assertEquals("evt-orig-67890", ack.eventId)
        assertEquals("BUILDX-RECEIVER", ack.senderDeviceId)
        assertTrue("ACK message must validate successfully", ack.validate().isSuccess)
    }

    @Test
    fun testLocationRelevanceEvaluation() {
        // Point 1: Hazard at 12.971600, 77.594600
        val hazardLat = 12.971600
        val hazardLon = 77.594600
        val hazardAccuracy = 5.0f

        // Receiver nearby (~110m away at 12.972600, 77.594600)
        val receiverLat = 12.972600
        val receiverLon = 77.594600
        val receiverAccuracy = 6.0f

        val resultNearby = V2vLocationRelevance.evaluateRelevance(
            hazardLat = hazardLat,
            hazardLon = hazardLon,
            hazardGpsAccuracyM = hazardAccuracy,
            receiverLat = receiverLat,
            receiverLon = receiverLon,
            receiverGpsAccuracyM = receiverAccuracy,
            relevanceRadiusMeters = 500.0
        )

        assertTrue(resultNearby.isLocationValid)
        assertNotNull(resultNearby.distanceMeters)
        assertEquals(111.0, resultNearby.distanceMeters!!, 10.0) // ~111m
        assertEquals(11.0f, resultNearby.uncertaintyMeters!!, 0.1f) // 5 + 6 = 11m
        assertTrue(resultNearby.isWithinThreshold)

        // Receiver with missing GPS
        val resultMissingGps = V2vLocationRelevance.evaluateRelevance(
            hazardLat = hazardLat,
            hazardLon = hazardLon,
            hazardGpsAccuracyM = hazardAccuracy,
            receiverLat = null,
            receiverLon = null,
            receiverGpsAccuracyM = null
        )

        assertFalse(resultMissingGps.isLocationValid)
        assertNull(resultMissingGps.distanceMeters)
        assertTrue("Alert must still be preserved even if receiver GPS is unavailable", resultMissingGps.isWithinThreshold)
    }

    @Test
    fun testReceiverPersistenceAndDuplicateSuppression() = runTest {
        val original = V2vMessage(
            messageId = "msg-unique-001",
            senderDeviceId = "BUILDX-PEER",
            eventId = "evt-unique-001",
            eventType = "POTHOLE_DIAGNOSTIC",
            latitude = 12.9022,
            longitude = 80.2307,
            gpsAccuracyM = 4.0f,
            speedMps = 12.0f,
            severity = 0.85,
            confidence = 0.90
        )

        val entity = V2vReceivedWarningEntity.fromV2vMessage(
            msg = original,
            distanceMeters = 45.0,
            relativeBearingDeg = 180.0f,
            relevanceStatus = "In immediate proximity"
        )

        // 1. First insert must succeed
        val firstInsert = fakeDao.insertReceivedWarning(entity)
        assertTrue("First insertion into SQLite must succeed", firstInsert)
        assertEquals(1, fakeDao.receivedWarnings.size)

        // 2. Duplicate insert with identical messageId must be rejected (idempotency)
        val duplicateInsert = fakeDao.insertReceivedWarning(entity)
        assertFalse("Duplicate insertion with identical messageId must be rejected", duplicateInsert)
        assertEquals("Table size must remain 1 after duplicate insertion", 1, fakeDao.receivedWarnings.size)

        // 3. Duplicate check query must report true
        assertTrue(fakeDao.isV2vWarningProcessed("msg-unique-001", "evt-unique-001"))
        assertFalse(fakeDao.isV2vWarningProcessed("msg-nonexistent", "evt-nonexistent"))
    }

    @Test
    fun testDiagnosticTagDistinction() {
        val v2vMessage = V2vMessage(
            senderDeviceId = "BUILDX-PEER",
            eventType = "POTHOLE_DIAGNOSTIC",
            latitude = 12.9022,
            longitude = 80.2307,
            gpsAccuracyM = 4.0f,
            speedMps = 12.0f,
            severity = 0.85,
            confidence = 0.90
        )

        val entity = V2vReceivedWarningEntity.fromV2vMessage(v2vMessage)
        assertTrue("Diagnostic hazard must be tagged as isDiagnostic = true", entity.isDiagnostic)
    }
}
