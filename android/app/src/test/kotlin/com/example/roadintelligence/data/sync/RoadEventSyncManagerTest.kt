package com.example.roadintelligence.data.sync

import com.example.roadintelligence.data.local.RoadEventDao
import com.example.roadintelligence.data.local.RoadEventEntity
import com.example.roadintelligence.data.local.SensorObservationEntity
import com.example.roadintelligence.data.local.UploadStatus
import com.example.roadintelligence.data.remote.DeviceRegisterDto
import com.example.roadintelligence.data.remote.DeviceRegisterResponseDto
import com.example.roadintelligence.data.remote.FinaliseResponseDto
import com.example.roadintelligence.data.remote.HazardNearbyDto
import com.example.roadintelligence.data.remote.RoadEventCreateDto
import com.example.roadintelligence.data.remote.RoadEventResponseDto
import com.example.roadintelligence.data.remote.RoadSafetyApi
import com.example.roadintelligence.data.remote.UploadRequestDto
import com.example.roadintelligence.data.remote.UploadResponseDto
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class RoadEventSyncManagerTest {

    @Test
    fun syncPendingEvents_directMetadata_sendsExpectedPayloadAndMarksSent() = runTest {
        val fakeDao = FakeRoadEventDao()
        val fakeApi = FakeRoadSafetyApi()

        val event = RoadEventEntity(
            clientEventId = "uuid-101",
            eventType = "pothole",
            confidence = 0.92,
            severity = 0.85,
            latitude = 12.9716,
            longitude = 77.5946,
            gpsAccuracyM = 3.5f,
            bearing = 180f,
            timestampUtcMs = 1700000000000L,
            uploadStatus = UploadStatus.PENDING
        )
        fakeDao.insertEvent(event)

        val syncManager = RoadEventSyncManager(
            database = fakeDao,
            apiProvider = { fakeApi }
        )

        val result = syncManager.syncPendingEvents()

        assertEquals(1, result.totalPending)
        assertEquals(1, result.successful)
        assertEquals(0, result.failed)

        val updatedEvent = fakeDao.getEventByClientId("uuid-101")
        assertNotNull(updatedEvent)
        assertEquals(UploadStatus.SENT, updatedEvent!!.uploadStatus)
        assertEquals("server-ev-999", updatedEvent.serverEventId)
    }

    @Test
    fun syncPendingEvents_handles409ConflictAsIdempotentSuccess() = runTest {
        val fakeDao = FakeRoadEventDao()
        val fakeApi = FakeRoadSafetyApi().apply {
            directConflict409 = true
        }

        val event = RoadEventEntity(
            clientEventId = "uuid-duplicate",
            eventType = "debris",
            confidence = 0.88,
            severity = 0.70,
            latitude = 37.7749,
            longitude = -122.4194,
            gpsAccuracyM = 4.0f,
            timestampUtcMs = 1700000000000L,
            uploadStatus = UploadStatus.PENDING
        )
        fakeDao.insertEvent(event)

        val syncManager = RoadEventSyncManager(
            database = fakeDao,
            apiProvider = { fakeApi }
        )

        val result = syncManager.syncPendingEvents()

        assertEquals(1, result.successful)
        val updatedEvent = fakeDao.getEventByClientId("uuid-duplicate")
        assertEquals(UploadStatus.SENT, updatedEvent!!.uploadStatus)
    }

    @Test
    fun syncPendingEvents_onServerError_incrementsRetryCount() = runTest {
        val fakeDao = FakeRoadEventDao()
        val fakeApi = FakeRoadSafetyApi().apply {
            serverError500 = true
        }

        val event = RoadEventEntity(
            clientEventId = "uuid-fail",
            eventType = "crack",
            confidence = 0.80,
            severity = 0.50,
            latitude = 37.7749,
            longitude = -122.4194,
            gpsAccuracyM = 5.0f,
            timestampUtcMs = 1700000000000L,
            uploadStatus = UploadStatus.PENDING
        )
        fakeDao.insertEvent(event)

        val syncManager = RoadEventSyncManager(
            database = fakeDao,
            apiProvider = { fakeApi }
        )

        val result = syncManager.syncPendingEvents()

        assertEquals(0, result.successful)
        assertEquals(1, result.failed)

        val updatedEvent = fakeDao.getEventByClientId("uuid-fail")
        assertEquals(UploadStatus.RETRY_REQUIRED, updatedEvent!!.uploadStatus)
        assertEquals(1, updatedEvent.retryCount)
    }

    @Test
    fun registerDevice_callsBackendAndReturnsDeviceInfo() = runTest {
        val fakeDao = FakeRoadEventDao()
        val fakeApi = FakeRoadSafetyApi()
        val syncManager = RoadEventSyncManager(
            database = fakeDao,
            apiProvider = { fakeApi }
        )

        val reg = syncManager.registerDevice("SM-M307F", "Android 11 / API 30")
        assertNotNull(reg)
        assertEquals("android", reg!!.platform)
        assertEquals("SM-M307F", reg.model)
        assertEquals("registered", reg.status)
    }

    @Test
    fun fetchNearbyHazards_returnsHazardList() = runTest {
        val fakeDao = FakeRoadEventDao()
        val fakeApi = FakeRoadSafetyApi()
        val syncManager = RoadEventSyncManager(
            database = fakeDao,
            apiProvider = { fakeApi }
        )

        val hazards = syncManager.fetchNearbyHazards(12.9716, 77.5946, 1000)
        assertEquals(1, hazards.size)
        assertEquals("pothole", hazards.first().type)
        assertEquals("VERIFIED", hazards.first().status)
    }

    @Test
    fun syncPendingEvents_normalizesCameraAiHazardTypes() = runTest {
        val fakeDao = FakeRoadEventDao()
        var lastSyncedType: String? = null
        val fakeApi = object : FakeRoadSafetyApi() {
            open override suspend fun createEventDirect(payload: RoadEventCreateDto): Response<RoadEventResponseDto> {
                lastSyncedType = payload.type
                return super.createEventDirect(payload)
            }
        }

        val syncManager = RoadEventSyncManager(
            database = fakeDao,
            apiProvider = { fakeApi }
        )

        val speedBreaker = RoadEventEntity(
            clientEventId = "sb-1",
            eventType = "SPEED_BREAKER",
            confidence = 0.85,
            severity = 0.6,
            latitude = 12.9,
            longitude = 77.5,
            gpsAccuracyM = 3.0f,
            timestampUtcMs = 1700000000000L,
            uploadStatus = UploadStatus.PENDING
        )
        fakeDao.insertEvent(speedBreaker)
        syncManager.syncPendingEvents()
        assertEquals("speed_hump", lastSyncedType)

        val alligatorCrack = RoadEventEntity(
            clientEventId = "ac-1",
            eventType = "ALLIGATOR_CRACK",
            confidence = 0.75,
            severity = 0.5,
            latitude = 12.9,
            longitude = 77.5,
            gpsAccuracyM = 3.0f,
            timestampUtcMs = 1700000000000L,
            uploadStatus = UploadStatus.PENDING
        )
        fakeDao.insertEvent(alligatorCrack)
        syncManager.syncPendingEvents()
        assertEquals("crack", lastSyncedType)
    }
}

private class FakeRoadEventDao : RoadEventDao {
    private val events = mutableMapOf<String, RoadEventEntity>()
    private val observations = mutableListOf<SensorObservationEntity>()

    override suspend fun insertEvent(event: RoadEventEntity): Boolean {
        if (events.containsKey(event.clientEventId)) return false
        events[event.clientEventId] = event
        return true
    }

    override suspend fun getPendingEvents(): List<RoadEventEntity> {
        return events.values.filter {
            it.uploadStatus == UploadStatus.PENDING || it.uploadStatus == UploadStatus.RETRY_REQUIRED
        }
    }

    override suspend fun getAllEvents(): List<RoadEventEntity> {
        return events.values.toList()
    }

    override suspend fun getEventByClientId(clientId: String): RoadEventEntity? {
        return events[clientId]
    }

    override suspend fun updateUploadStatus(
        clientId: String,
        status: UploadStatus,
        serverEventId: String?,
        errorMessage: String?
    ): Int {
        val current = events[clientId] ?: return 0
        events[clientId] = current.copy(
            uploadStatus = status,
            serverEventId = serverEventId ?: current.serverEventId,
            errorMessage = errorMessage
        )
        return 1
    }

    override suspend fun incrementRetryCount(
        clientId: String,
        errorMessage: String?,
        maxRetries: Int
    ): UploadStatus {
        val current = events[clientId] ?: return UploadStatus.PERMANENTLY_FAILED
        val nextRetry = current.retryCount + 1
        val newStatus = if (nextRetry >= maxRetries) UploadStatus.PERMANENTLY_FAILED else UploadStatus.RETRY_REQUIRED
        events[clientId] = current.copy(
            retryCount = nextRetry,
            uploadStatus = newStatus,
            errorMessage = errorMessage
        )
        return newStatus
    }

    override suspend fun insertObservations(observations: List<SensorObservationEntity>) {
        this.observations.addAll(observations)
    }

    override suspend fun getObservationsForEvent(clientId: String): List<SensorObservationEntity> {
        return observations.filter { it.eventClientEventId == clientId }
    }

    override suspend fun updateV2vStatus(
        clientId: String,
        transmitted: Boolean,
        acked: Boolean,
        latencyMs: Long?
    ): Boolean = true

    override suspend fun insertReceivedWarning(warning: com.example.roadintelligence.data.local.V2vReceivedWarningEntity): Boolean = true

    override suspend fun getAllReceivedWarnings(): List<com.example.roadintelligence.data.local.V2vReceivedWarningEntity> = emptyList()

    override suspend fun isV2vWarningProcessed(messageId: String, eventId: String): Boolean = false
}

private open class FakeRoadSafetyApi : RoadSafetyApi {
    var directConflict409 = false
    var serverError500 = false

    open override suspend fun createEventDirect(payload: RoadEventCreateDto): Response<RoadEventResponseDto> {
        if (serverError500) {
            val errorBody = "Internal Server Error".toResponseBody("text/plain".toMediaType())
            return Response.error(500, errorBody)
        }
        if (directConflict409) {
            val errorBody = "Conflict: event already exists".toResponseBody("application/json".toMediaType())
            return Response.error(409, errorBody)
        }
        val body = RoadEventResponseDto(
            eventId = "server-ev-999",
            clientEventId = payload.clientEventId,
            eventType = payload.type,
            confidence = payload.confidence,
            lat = payload.gps.lat,
            lon = payload.gps.lon,
            gpsAccuracyM = payload.gps.accuracy,
            status = "READY"
        )
        return Response.success(201, body)
    }

    override suspend fun requestUpload(payload: UploadRequestDto): Response<UploadResponseDto> {
        val body = UploadResponseDto(
            eventId = "server-upload-888",
            uploadUrl = "http://fake-minio/upload",
            objectKey = "evidence/fake.jpg",
            status = "PENDING_UPLOAD"
        )
        return Response.success(201, body)
    }

    override suspend fun uploadEvidenceBinary(presignedUrl: String, binaryBody: RequestBody): Response<Unit> {
        return Response.success(200, Unit)
    }

    override suspend fun finaliseEvent(eventId: String, payload: RoadEventCreateDto): Response<FinaliseResponseDto> {
        return Response.success(202, FinaliseResponseDto(eventId = eventId, status = "queued", message = "Accepted"))
    }

    override suspend fun registerDevice(payload: DeviceRegisterDto): Response<DeviceRegisterResponseDto> {
        val body = DeviceRegisterResponseDto(
            deviceId = payload.deviceId ?: "dev-uuid-123",
            userId = "usr-uuid-456",
            platform = payload.platform,
            model = payload.model,
            osVersion = payload.osVersion,
            createdAt = "2026-11-03T22:00:00Z",
            status = "registered"
        )
        return Response.success(201, body)
    }

    override suspend fun getNearbyHazards(lat: Double, lon: Double, radiusM: Int): Response<List<HazardNearbyDto>> {
        val list = listOf(
            HazardNearbyDto(
                hazardId = "haz-1",
                type = "pothole",
                lat = lat,
                lon = lon,
                status = "VERIFIED",
                riskScore = 80,
                riskCategory = "HIGH"
            )
        )
        return Response.success(200, list)
    }

    override suspend fun getAheadHazards(
        lat: Double,
        lon: Double,
        heading: Float,
        speedMps: Float,
        accuracyM: Float,
        lookaheadMeters: Float,
        corridorHalfWidthM: Float
    ): Response<com.example.roadintelligence.data.remote.AheadHazardsResponseDto> {
        return Response.success(200, com.example.roadintelligence.data.remote.AheadHazardsResponseDto())
    }
}
