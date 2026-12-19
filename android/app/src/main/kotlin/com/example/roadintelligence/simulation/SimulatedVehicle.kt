package com.example.roadintelligence.simulation

import kotlinx.serialization.Serializable

/**
 * Operating movement states of the simulated vehicle.
 */
enum class SimulatedMovementState {
    STOPPED,
    ACCELERATING,
    CRUISING,
    BRAKING,
    EMERGENCY_BRAKING,
    TURNING
}

/**
 * Brake application state of the simulated vehicle.
 */
enum class SimulatedBrakeState {
    NONE,
    NORMAL,
    EMERGENCY
}

/**
 * Deterministic telemetry snapshot of a simulated vehicle instance.
 */
@Serializable
data class SimulatedVehicle(
    val vehicleId: String = "CAR_A",
    val latitude: Double = 12.971600,
    val longitude: Double = 77.594600,
    val altitudeMeters: Double = 920.0,
    val speedMps: Float = 0.0f,
    val headingDegrees: Float = 90.0f, // Degrees clockwise from True North [0, 360)
    val accelerationMps2: Float = 0.0f, // Longitudinal acceleration (+accel, -brake)
    val movementState: SimulatedMovementState = SimulatedMovementState.STOPPED,
    val brakeState: SimulatedBrakeState = SimulatedBrakeState.NONE,
    val timestampUtcMs: Long = System.currentTimeMillis(),
    val sourceIdentifier: String = "SIMULATOR",
    val lastInjectedEvent: String? = null,
    val lastInjectedEventId: String? = null,
    val isSimulationActive: Boolean = false
) {
    val speedKmh: Float
        get() = speedMps * 3.6f

    val isMoving: Boolean
        get() = speedMps > 0.1f
}
