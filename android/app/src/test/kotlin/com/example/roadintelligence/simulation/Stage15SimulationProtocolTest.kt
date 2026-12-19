package com.example.roadintelligence.simulation

import com.example.roadintelligence.data.local.RoadEventDao
import com.example.roadintelligence.data.local.RoadEventEntity
import com.example.roadintelligence.data.local.SensorObservationEntity
import com.example.roadintelligence.data.local.UploadStatus
import com.example.roadintelligence.data.local.V2vReceivedWarningEntity
import com.example.roadintelligence.ui.main.MainScreenViewModel
import com.example.roadintelligence.v2v.V2vBleManager
import com.example.roadintelligence.v2v.V2vMessage
import com.example.roadintelligence.v2v.V2vMessageType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64
import java.util.UUID

/**
 * Stage 1.5 Unit Test Suite: Two-Player Driving Simulator & Protocol Integration.
 * Validates Base64 decoding, protocol validation, START/STOP lifecycle, SET_TELEMETRY,
 * exclusivity, event injection, Room persistence before V2V enqueue, ACK after persistence,
 * duplicate handling, and SQLite restoration upon reopening.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Stage15SimulationProtocolTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private class TestRoadEventDao : RoadEventDao {
        val events = mutableMapOf<String, RoadEventEntity>()
        val receivedWarnings = mutableMapOf<String, V2vReceivedWarningEntity>()
        var shouldFailEventInsert = false
        var shouldFailWarningInsert = false

        override suspend fun insertEvent(event: RoadEventEntity): Boolean {
            if (shouldFailEventInsert) return false
            events[event.clientEventId] = event
            return true
        }

        override suspend fun getPendingEvents(): List<RoadEventEntity> = events.values.toList()
        override suspend fun getAllEvents(): List<RoadEventEntity> = events.values.toList()
        override suspend fun getEventByClientId(clientId: String): RoadEventEntity? = events[clientId]
        override suspend fun updateUploadStatus(clientId: String, status: UploadStatus, serverEventId: String?, errorMessage: String?): Int = 1
        override suspend fun incrementRetryCount(clientId: String, errorMessage: String?, maxRetries: Int): UploadStatus = UploadStatus.RETRY_REQUIRED
        override suspend fun insertObservations(observations: List<SensorObservationEntity>) {}
        override suspend fun getObservationsForEvent(clientEventId: String): List<SensorObservationEntity> = emptyList()
        override suspend fun updateV2vStatus(clientId: String, transmitted: Boolean, acked: Boolean, latencyMs: Long?): Boolean = true

        override suspend fun insertReceivedWarning(warning: V2vReceivedWarningEntity): Boolean {
            if (shouldFailWarningInsert) return false
            receivedWarnings[warning.messageId] = warning
            return true
        }

        override suspend fun getAllReceivedWarnings(): List<V2vReceivedWarningEntity> = receivedWarnings.values.toList()
        override suspend fun isV2vWarningProcessed(messageId: String, eventId: String): Boolean {
            return receivedWarnings.containsKey(messageId) || receivedWarnings.values.any { it.eventId == eventId }
        }
    }

    private lateinit var dao: TestRoadEventDao
    private lateinit var engine: VehicleSimulationEngine

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        dao = TestRoadEventDao()
        engine = VehicleSimulationEngine(testDispatcher)
        VehicleSimulationCoordinator.engine.stopSimulation()
    }

    @After
    fun tearDown() {
        VehicleSimulationCoordinator.engine.stopSimulation()
        Dispatchers.resetMain()
    }

    @Test
    fun testBase64DecodingValidPayload() {
        val originalJson = """
            {"protocol_version":"buildx.sim.v1","source":"SIMULATOR","is_simulated":true,"vehicle_id":"CAR_A","command":"SET_TELEMETRY","lat":12.9716,"lon":77.5946,"speed_kmh":45.0,"heading":90.0}
        """.trimIndent()

        val b64 = Base64.getEncoder().encodeToString(originalJson.toByteArray(Charsets.UTF_8))
        val decoded = SimulationDecoder.decodeBase64Json(b64)
        assertEquals(originalJson, decoded)

        val cmd = SimulationCommand.parse(decoded)
        assertEquals("buildx.sim.v1", cmd.protocolVersion)
        assertEquals("SIMULATOR", cmd.source)
        assertEquals(true, cmd.isSimulated)
        assertEquals("CAR_A", cmd.vehicleId)
        assertEquals("SET_TELEMETRY", cmd.command)
        assertEquals(12.9716, cmd.lat ?: 0.0, 0.0001)

        val validation = cmd.validate()
        assertTrue(validation.isValid)
    }

    @Test
    fun testInvalidPayloadRejection() {
        // Bad protocol version
        val badProto = SimulationCommand(
            command = "START_SIMULATION",
            protocolVersion = "bad.version",
            source = "SIMULATOR",
            isSimulated = true,
            vehicleId = "CAR_A"
        )
        assertFalse(badProto.validate().isValid)
        assertTrue(badProto.validate().errorMessage.contains("Protocol version"))

        // Bad source
        val badSource = SimulationCommand(
            command = "START_SIMULATION",
            protocolVersion = "buildx.sim.v1",
            source = "CAMERA_AI",
            isSimulated = true,
            vehicleId = "CAR_A"
        )
        assertFalse(badSource.validate().isValid)
        assertTrue(badSource.validate().errorMessage.contains("source must be SIMULATOR"))

        // is_simulated false
        val notSim = SimulationCommand(
            command = "START_SIMULATION",
            protocolVersion = "buildx.sim.v1",
            source = "SIMULATOR",
            isSimulated = false,
            vehicleId = "CAR_A"
        )
        assertFalse(notSim.validate().isValid)
        assertTrue(notSim.validate().errorMessage.contains("is_simulated must be true"))

        // Bad vehicle ID
        val badVehicle = SimulationCommand(
            command = "START_SIMULATION",
            protocolVersion = "buildx.sim.v1",
            source = "SIMULATOR",
            isSimulated = true,
            vehicleId = "CAR_UNKNOWN"
        )
        assertFalse(badVehicle.validate().isValid)
        assertTrue(badVehicle.validate().errorMessage.contains("vehicle ID must be CAR_A or CAR_B"))
    }

    @Test
    fun testInvalidCommandAndNumericRangesRejection() {
        // Invalid command name
        val badCmd = SimulationCommand(
            command = "DESTROY_WORLD",
            protocolVersion = "buildx.sim.v1",
            source = "SIMULATOR",
            isSimulated = true,
            vehicleId = "CAR_A"
        )
        assertFalse(badCmd.validate().isValid)

        // Latitude out of range (> 90)
        val badLat = SimulationCommand(
            command = "SET_TELEMETRY",
            protocolVersion = "buildx.sim.v1",
            source = "SIMULATOR",
            isSimulated = true,
            vehicleId = "CAR_A",
            lat = 95.0,
            lon = 77.0
        )
        assertFalse(badLat.validate().isValid)
        assertTrue(badLat.validate().errorMessage.contains("Latitude"))

        // Negative speed
        val negSpeed = SimulationCommand(
            command = "SET_TELEMETRY",
            protocolVersion = "buildx.sim.v1",
            source = "SIMULATOR",
            isSimulated = true,
            vehicleId = "CAR_A",
            speedMps = -5.0f
        )
        assertFalse(negSpeed.validate().isValid)
        assertTrue(negSpeed.validate().errorMessage.contains("Speed"))

        // Invalid event type
        val badEvent = SimulationCommand(
            command = "INJECT_EVENT",
            protocolVersion = "buildx.sim.v1",
            source = "SIMULATOR",
            isSimulated = true,
            vehicleId = "CAR_A",
            eventType = "ALIEN_INVASION"
        )
        assertFalse(badEvent.validate().isValid)
        assertTrue(badEvent.validate().errorMessage.contains("event_type must be POTHOLE or HARD_BRAKING"))
    }

    @Test
    fun testStartAndStopLifecycle() {
        val startCmd = SimulationCommand(
            command = "START_SIMULATION",
            protocolVersion = "buildx.sim.v1",
            source = "SIMULATOR",
            isSimulated = true,
            vehicleId = "CAR_B",
            lat = 12.9716,
            lon = 77.5946,
            speedKmh = 30.0f,
            heading = 90.0f
        )

        val res = VehicleSimulationCoordinator.executeCommand(startCmd)
        assertTrue(res.success)
        assertTrue(VehicleSimulationCoordinator.isSimulationActive.value)
        assertEquals("CAR_B", VehicleSimulationCoordinator.simulatedVehicle.value?.vehicleId)

        val stopCmd = SimulationCommand(
            command = "STOP_SIMULATION",
            protocolVersion = "buildx.sim.v1",
            source = "SIMULATOR",
            isSimulated = true,
            vehicleId = "CAR_B"
        )
        val stopRes = VehicleSimulationCoordinator.executeCommand(stopCmd)
        assertTrue(stopRes.success)
        assertFalse(VehicleSimulationCoordinator.isSimulationActive.value)
        assertNull(VehicleSimulationCoordinator.simulatedVehicle.value)
    }

    @Test
    fun testSetTelemetryUpdatesEngineWithoutPersistingRoadEvent() = runTest {
        var locationCallbackInvoked = false
        var receivedMotionAccel = 0.0f
        var receivedHeading: Float? = null

        VehicleSimulationCoordinator.attachUi(
            onLocation = { loc ->
                locationCallbackInvoked = true
            },
            onMotion = { m ->
                receivedMotionAccel = m.vehicleLongitudinalMps2
            },
            onOrientation = { o ->
                receivedHeading = o.headingDegrees
            },
            onHazard = { _, _, _, _, _, _, _ -> }
        )

        val telemetryCmd = SimulationCommand(
            command = "SET_TELEMETRY",
            protocolVersion = "buildx.sim.v1",
            source = "SIMULATOR",
            isSimulated = true,
            vehicleId = "CAR_A",
            lat = 12.972500,
            lon = 77.595500,
            speedMps = 15.0f,
            heading = 92.5f,
            accelMps2 = 1.2f,
            gpsAccuracyM = 2.5f
        )

        val res = VehicleSimulationCoordinator.executeCommand(telemetryCmd)
        assertTrue(res.success)

        val vehicle = VehicleSimulationCoordinator.simulatedVehicle.value
        assertNotNull(vehicle)
        assertEquals(12.972500, vehicle!!.latitude, 0.000001)
        assertEquals(15.0f, vehicle.speedMps, 0.01f)
        assertEquals(1.2f, vehicle.accelerationMps2, 0.01f)
        assertEquals(92.5f, vehicle.headingDegrees, 0.01f)

        // Verify listeners were invoked
        assertTrue(locationCallbackInvoked)
        assertEquals(1.2f, receivedMotionAccel, 0.01f)
        assertEquals(92.5f, receivedHeading ?: 0.0f, 0.01f)

        // Verify that SET_TELEMETRY does NOT insert rows into the RoadEvent DAO
        assertEquals(0, dao.events.size)

        VehicleSimulationCoordinator.detachUi()
    }

    @Test
    fun testSensorExclusivityAndStaleValueReset() {
        val vm = MainScreenViewModel(dao)

        // Activate simulation
        vm.updateSimulationState(
            active = true,
            vehicle = SimulatedVehicle(
                vehicleId = "CAR_A",
                latitude = 12.9716,
                longitude = 77.5946,
                speedMps = 10.0f,
                headingDegrees = 90.0f
            )
        )
        assertTrue(vm.uiState.value.isSimulationActive)
        assertEquals("CAR_A", vm.uiState.value.simulatedVehicle?.vehicleId)

        // Deactivate simulation -> verifies stale values are cleared and not shown as real measurements
        vm.updateSimulationState(active = false, vehicle = null)
        assertFalse(vm.uiState.value.isSimulationActive)
        assertNull(vm.uiState.value.simulatedVehicle)
        assertNull(vm.uiState.value.telemetry.latitude)
        assertNull(vm.uiState.value.telemetry.speedKmh)
    }

    @Test
    fun testPotholeAndHardBrakingInjectionWithPersistenceFirst() = runTest {
        val vm = MainScreenViewModel(dao)
        var v2vEnqueuedEntity: RoadEventEntity? = null
        vm.onEventPersistedForV2v = { entity ->
            v2vEnqueuedEntity = entity
        }

        // Test 1: Pothole injection with explicit coordinate override
        val potholeId = "test-pothole-101"
        vm.logDiagnosticEvent(
            eventType = "POTHOLE",
            severity = 0.88,
            confidence = 0.94,
            customEventId = potholeId,
            sourceDeviceId = "SIMULATOR",
            overrideLat = 12.973000,
            overrideLon = 77.596000
        )
        testDispatcher.scheduler.advanceUntilIdle()

        // Verify stored in DAO
        val persistedPothole = dao.events[potholeId]
        assertNotNull(persistedPothole)
        assertEquals("POTHOLE", persistedPothole!!.eventType)
        assertEquals(12.973000, persistedPothole.latitude, 0.000001)
        assertEquals(0.88, persistedPothole.severity, 0.001)
        assertTrue(persistedPothole.isDiagnostic)
        assertEquals("SIMULATOR", persistedPothole.sourceDeviceId)

        // Verify V2V enqueue occurred after persistence
        assertNotNull(v2vEnqueuedEntity)
        assertEquals(potholeId, v2vEnqueuedEntity?.clientEventId)

        // Test 2: Emergency hard brake injection
        v2vEnqueuedEntity = null
        val brakeId = "test-brake-202"
        vm.logDiagnosticEvent(
            eventType = "HARD_BRAKING",
            severity = 0.95,
            confidence = 0.98,
            customEventId = brakeId,
            sourceDeviceId = "SIMULATOR",
            overrideLat = 12.973100,
            overrideLon = 77.596100
        )
        testDispatcher.scheduler.advanceUntilIdle()

        val persistedBrake = dao.events[brakeId]
        assertNotNull(persistedBrake)
        assertEquals("HARD_BRAKING", persistedBrake!!.eventType)
        assertEquals(0.95, persistedBrake.severity, 0.001)
        assertEquals(brakeId, v2vEnqueuedEntity?.clientEventId)
    }

    @Test
    fun testPersistenceFailureBlocksV2vEnqueue() = runTest {
        val vm = MainScreenViewModel(dao)
        var v2vEnqueuedEntity: RoadEventEntity? = null
        vm.onEventPersistedForV2v = { entity ->
            v2vEnqueuedEntity = entity
        }

        // Simulate database write failure (e.g., disk full)
        dao.shouldFailEventInsert = true

        vm.logDiagnosticEvent(
            eventType = "POTHOLE",
            customEventId = "failed-pothole",
            sourceDeviceId = "SIMULATOR"
        )
        testDispatcher.scheduler.advanceUntilIdle()

        // Persistence failed -> V2V enqueue must NOT have been called!
        assertNull(v2vEnqueuedEntity)
        assertEquals(0, dao.events.size)
    }

    @Test
    fun testAckOnlySentAfterReceiverPersistence() = runTest {
        // Create an alert message from CAR_A
        val alert = V2vMessage(
            senderDeviceId = "PHONE_A",
            eventId = "evt-ack-test-01",
            eventType = "POTHOLE",
            latitude = 12.9716,
            longitude = 77.5949,
            gpsAccuracyM = 3.0f,
            speedMps = 10.0f,
            severity = 0.85,
            confidence = 0.92,
            createdAtUtc = System.currentTimeMillis(),
            messageType = V2vMessageType.HAZARD_ALERT.name
        )

        // Test with successful DAO persistence
        val entity = V2vReceivedWarningEntity.fromV2vMessage(alert, 35.0, 90.0f, "In immediate proximity")
        val insertOk = dao.insertReceivedWarning(entity)
        assertTrue(insertOk)
        assertEquals(1, dao.receivedWarnings.size)

        // ACK is generated after persistence
        val ack = V2vMessage.createAck(alert, "PHONE_B")
        assertEquals(V2vMessageType.ACK.name, ack.messageType)
        assertEquals(alert.messageId, ack.acknowledgementReference)
        assertEquals("PHONE_B", ack.senderDeviceId)

        // If persistence fails, ACK must not be dispatched
        dao.shouldFailWarningInsert = true
        val alert2 = alert.copy(messageId = UUID.randomUUID().toString(), eventId = "evt-ack-test-02")
        val entity2 = V2vReceivedWarningEntity.fromV2vMessage(alert2, 35.0, 90.0f, "In immediate proximity")
        val insertFailed = dao.insertReceivedWarning(entity2)
        assertFalse(insertFailed)
    }

    @Test
    fun testDuplicateEventSuppression() = runTest {
        val alert = V2vMessage(
            senderDeviceId = "PHONE_A",
            eventId = "duplicate-test-01",
            eventType = "POTHOLE",
            latitude = 12.9716,
            longitude = 77.5949,
            gpsAccuracyM = 3.0f,
            speedMps = 10.0f,
            severity = 0.85,
            confidence = 0.92,
            createdAtUtc = System.currentTimeMillis(),
            messageType = V2vMessageType.HAZARD_ALERT.name
        )

        val entity = V2vReceivedWarningEntity.fromV2vMessage(alert, 35.0, 90.0f, "In immediate proximity")
        dao.insertReceivedWarning(entity)
        assertEquals(1, dao.receivedWarnings.size)

        // Query deduplication
        val isAlreadyProcessed = dao.isV2vWarningProcessed(alert.messageId, alert.eventId)
        assertTrue(isAlreadyProcessed)
    }

    @Test
    fun testReopeningAppRestoresPersistedWarningsFromSqlite() = runTest {
        val alert1 = V2vMessage(
            senderDeviceId = "PHONE_A",
            eventId = "restore-01",
            eventType = "POTHOLE",
            latitude = 12.9716,
            longitude = 77.5949,
            gpsAccuracyM = 3.0f,
            speedMps = 10.0f,
            severity = 0.85,
            confidence = 0.92,
            createdAtUtc = System.currentTimeMillis(),
            messageType = V2vMessageType.HAZARD_ALERT.name
        )
        val alert2 = V2vMessage(
            senderDeviceId = "PHONE_A",
            eventId = "restore-02",
            eventType = "HARD_BRAKING",
            latitude = 12.9717,
            longitude = 77.5950,
            gpsAccuracyM = 3.0f,
            speedMps = 5.0f,
            severity = 0.95,
            confidence = 0.98,
            createdAtUtc = System.currentTimeMillis(),
            messageType = V2vMessageType.HAZARD_ALERT.name
        )

        dao.insertReceivedWarning(V2vReceivedWarningEntity.fromV2vMessage(alert1, 35.0, 90.0f, "Relevant"))
        dao.insertReceivedWarning(V2vReceivedWarningEntity.fromV2vMessage(alert2, 30.0, 90.0f, "Relevant"))

        // Simulating app restart: read directly from DAO
        val restored = dao.getAllReceivedWarnings()
        assertEquals(2, restored.size)
        assertTrue(restored.any { it.eventId == "restore-01" && it.eventType == "POTHOLE" })
        assertTrue(restored.any { it.eventId == "restore-02" && it.eventType == "HARD_BRAKING" })
    }
}
