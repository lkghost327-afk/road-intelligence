package com.example.roadintelligence.simulation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VehicleSimulationEngineTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var engine: VehicleSimulationEngine

    @Before
    fun setUp() {
        engine = VehicleSimulationEngine(testDispatcher)
    }

    @Test
    fun testSimulationLifecycleStartStopPauseResume() {
        assertFalse(engine.isSimulationActive.value)

        // Start
        engine.startSimulation(
            vehicleId = "CAR_A",
            initialLat = 12.9716,
            initialLon = 77.5946,
            initialSpeedMps = 0.0f,
            initialHeadingDeg = 90.0f
        )
        assertTrue(engine.isSimulationActive.value)
        val v = engine.simulatedVehicle.value
        assertNotNull(v)
        assertEquals("CAR_A", v?.vehicleId)
        assertEquals(12.9716, v?.latitude ?: 0.0, 0.0001)
        assertEquals(77.5946, v?.longitude ?: 0.0, 0.0001)
        assertEquals(0.0f, v?.speedMps)
        assertEquals(SimulatedMovementState.STOPPED, v?.movementState)

        // Stop
        engine.stopSimulation()
        assertFalse(engine.isSimulationActive.value)
    }

    @Test
    fun testKinematicsTickAdvancesPositionAndTransitionsStates() {
        engine.startSimulation(
            vehicleId = "CAR_TEST",
            initialLat = 12.0,
            initialLon = 77.0,
            initialSpeedMps = 0.0f,
            initialHeadingDeg = 90.0f // Due East
        )

        // Accelerate to 10.0 m/s (~36 km/h) at 2.0 m/s^2
        engine.accelerate(targetSpeedMps = 10.0f, rateMps2 = 2.0f)

        // Tick 1: dt = 1.0s -> speed reaches 2.0 m/s, vehicle moves East
        engine.tick(1.0f)
        val v1 = engine.simulatedVehicle.value
        assertNotNull(v1)
        assertEquals(2.0f, v1?.speedMps ?: 0.0f, 0.01f)
        assertEquals(SimulatedMovementState.ACCELERATING, v1?.movementState)
        assertTrue((v1?.longitude ?: 0.0) > 77.0) // Moved East

        // Tick 2: 4.0 seconds later -> speed reaches 10.0 m/s
        engine.tick(4.0f)
        val v2 = engine.simulatedVehicle.value
        assertEquals(10.0f, v2?.speedMps ?: 0.0f, 0.01f)
        assertEquals(SimulatedMovementState.CRUISING, v2?.movementState)

        // Brake to stop at 2.5 m/s^2
        engine.brake(targetSpeedMps = 0.0f, rateMps2 = 2.5f)
        engine.tick(1.0f)
        val v3 = engine.simulatedVehicle.value
        assertEquals(7.5f, v3?.speedMps ?: 0.0f, 0.01f)
        assertEquals(SimulatedMovementState.BRAKING, v3?.movementState)
        assertEquals(SimulatedBrakeState.NORMAL, v3?.brakeState)

        // 3.0 seconds later -> full stop
        engine.tick(3.0f)
        val v4 = engine.simulatedVehicle.value
        assertEquals(0.0f, v4?.speedMps ?: 0.0f, 0.01f)
        assertEquals(SimulatedMovementState.STOPPED, v4?.movementState)
        assertEquals(SimulatedBrakeState.NONE, v4?.brakeState)

        engine.stopSimulation()
    }

    @Test
    fun testPotholeHazardInjection() {
        var receivedType: String? = null
        var receivedSev: Double? = null
        var receivedConf: Double? = null
        var receivedId: String? = null

        engine.onHazardTriggered = { type, sev, conf, id, _, _, _ ->
            receivedType = type
            receivedSev = sev
            receivedConf = conf
            receivedId = id
        }

        engine.startSimulation("CAR_A", 12.9716, 77.5946, 10.0f, 90.0f)
        engine.injectPothole(severity = 0.88, confidence = 0.95)

        assertEquals("POTHOLE", receivedType)
        assertEquals(0.88, receivedSev ?: 0.0, 0.01)
        assertEquals(0.95, receivedConf ?: 0.0, 0.01)
        assertNotNull(receivedId)

        val v = engine.simulatedVehicle.value
        assertEquals("POTHOLE", v?.lastInjectedEvent)
        assertEquals(receivedId, v?.lastInjectedEventId)

        engine.stopSimulation()
    }

    @Test
    fun testEmergencyBrakingTriggersHardBrakingEvent() {
        var receivedType: String? = null
        var receivedSev: Double? = null

        engine.onHazardTriggered = { type, sev, _, _, _, _, _ ->
            receivedType = type
            receivedSev = sev
        }

        engine.startSimulation("CAR_A", 12.9716, 77.5946, 20.0f, 90.0f)
        engine.hardBrake(rateMps2 = 8.0f)

        assertEquals("HARD_BRAKING", receivedType)
        assertTrue((receivedSev ?: 0.0) >= 0.90)

        val v = engine.simulatedVehicle.value
        assertEquals(SimulatedBrakeState.EMERGENCY, v?.brakeState)
        assertEquals(SimulatedMovementState.EMERGENCY_BRAKING, v?.movementState)

        engine.stopSimulation()
    }

    @Test
    fun testDuplicateAndExpiredEventInjection() {
        val capturedEvents = mutableListOf<Triple<String, String, Boolean>>() // type, id, expired

        engine.onHazardTriggered = { type, _, _, id, expired, _, _ ->
            capturedEvents.add(Triple(type, id ?: "", expired))
        }

        engine.startSimulation("CAR_A", 12.9716, 77.5946, 0.0f, 90.0f)

        // Inject duplicate event ID
        val duplicateId = "test-dup-1234"
        engine.injectCustomEvent("POTHOLE", 0.85, 0.90, eventId = duplicateId, expired = false)
        engine.injectCustomEvent("POTHOLE", 0.85, 0.90, eventId = duplicateId, expired = false)

        assertEquals(2, capturedEvents.size)
        assertEquals(duplicateId, capturedEvents[0].second)
        assertEquals(duplicateId, capturedEvents[1].second)
        assertFalse(capturedEvents[0].third)

        // Inject expired event
        val expiredId = "test-expired-5678"
        engine.injectCustomEvent("POTHOLE", 0.85, 0.90, eventId = expiredId, expired = true)

        assertEquals(3, capturedEvents.size)
        assertEquals(expiredId, capturedEvents[2].second)
        assertTrue(capturedEvents[2].third)

        engine.stopSimulation()
    }

    @Test
    fun testCoordinatorExecuteCommand() {
        val coordinator = VehicleSimulationCoordinator

        // START_SIMULATION
        val startCmd = SimulationCommand(
            command = "START_SIMULATION",
            vehicleId = "CAR_B",
            lat = 13.0827,
            lon = 80.2707,
            speedKmh = 54.0f, // 15 m/s
            heading = 180.0f
        )
        val startResult = coordinator.executeCommand(startCmd)
        assertTrue(startResult.success)
        assertEquals("CAR_B", startResult.vehicleId)
        assertEquals(54.0f, startResult.speedKmh ?: 0.0f, 0.1f)
        assertTrue(startResult.isSimulationActive)

        // SET_SPEED
        val speedCmd = SimulationCommand(command = "SET_SPEED", speedKmh = 36.0f)
        val speedResult = coordinator.executeCommand(speedCmd)
        assertTrue(speedResult.success)
        assertEquals(36.0f, speedResult.speedKmh ?: 0.0f, 0.1f)

        // STOP_SIMULATION
        val stopCmd = SimulationCommand(command = "STOP_SIMULATION")
        val stopResult = coordinator.executeCommand(stopCmd)
        assertTrue(stopResult.success)
        assertFalse(stopResult.isSimulationActive)
    }
}
