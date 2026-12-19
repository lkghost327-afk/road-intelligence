package com.example.roadintelligence.simulation

import android.location.Location
import android.util.Log
import com.example.roadintelligence.sensor.DeviceOrientationData
import com.example.roadintelligence.sensor.MotionSensorData
import kotlinx.coroutines.flow.StateFlow

/**
 * Singleton coordinator bridging ADB broadcast commands, simulation engine,
 * and the active Compose UI / ViewModel pipeline.
 */
object VehicleSimulationCoordinator {

    private const val TAG = "BuildXSimulation"

    val engine = VehicleSimulationEngine()

    val isSimulationActive: StateFlow<Boolean> = engine.isSimulationActive
    val simulatedVehicle: StateFlow<SimulatedVehicle?> = engine.simulatedVehicle

    /**
     * Attaches UI listeners to the simulation engine.
     */
    fun attachUi(
        onLocation: (Location) -> Unit,
        onMotion: (MotionSensorData) -> Unit,
        onOrientation: (DeviceOrientationData) -> Unit,
        onHazard: (eventType: String, severity: Double, confidence: Double, eventId: String?, expired: Boolean, lat: Double?, lon: Double?) -> Unit
    ) {
        engine.onLocationGenerated = onLocation
        engine.onMotionGenerated = onMotion
        engine.onOrientationGenerated = onOrientation
        engine.onHazardTriggered = onHazard
        Log.i(TAG, "UI listeners attached to VehicleSimulationCoordinator.")
    }

    /**
     * Detaches UI listeners when UI is destroyed.
     */
    fun detachUi() {
        engine.onLocationGenerated = null
        engine.onMotionGenerated = null
        engine.onOrientationGenerated = null
        engine.onHazardTriggered = null
        Log.i(TAG, "UI listeners detached from VehicleSimulationCoordinator.")
    }

    /**
     * Executes a simulation command received via ADB broadcast.
     */
    fun executeCommand(cmd: SimulationCommand): SimulationCommandResult {
        Log.i(TAG, "Received command: ${cmd.command}")

        return try {
            when (cmd.command.trim().uppercase()) {
                "START_SIMULATION" -> {
                    val vId = cmd.effectiveVehicleId ?: "CAR_A"
                    val lat = cmd.effectiveLat ?: 12.971600
                    val lon = cmd.effectiveLon ?: 77.594600
                    val speedMps = cmd.effectiveSpeedMps ?: 0.0f
                    val heading = cmd.effectiveHeading ?: 90.0f
                    val freq = cmd.frequencyHz ?: VehicleSimulationEngine.DEFAULT_FREQUENCY_HZ

                    engine.startSimulation(
                        vehicleId = vId,
                        initialLat = lat,
                        initialLon = lon,
                        initialSpeedMps = speedMps,
                        initialHeadingDeg = heading,
                        frequencyHz = freq
                    )
                    successResult("START_SIMULATION", "Simulation started successfully for $vId")
                }

                "SET_TELEMETRY" -> {
                    val vId = cmd.effectiveVehicleId ?: "CAR_A"
                    if (engine.simulatedVehicle.value?.vehicleId != vId) {
                        engine.setVehicleId(vId)
                    }

                    val lat = cmd.effectiveLat ?: engine.simulatedVehicle.value?.latitude ?: 12.971600
                    val lon = cmd.effectiveLon ?: engine.simulatedVehicle.value?.longitude ?: 77.594600
                    val speedMps = cmd.effectiveSpeedMps ?: engine.simulatedVehicle.value?.speedMps ?: 0.0f
                    val heading = cmd.effectiveHeading ?: engine.simulatedVehicle.value?.headingDegrees ?: 90.0f
                    val accelMps2 = cmd.effectiveAccelMps2 ?: 0.0f
                    val gpsAcc = cmd.gpsAccuracyM ?: 3.0f
                    val speedAcc = cmd.speedAccuracyMps ?: 0.5f
                    val headingAcc = cmd.headingAccuracyDeg ?: 2.0f
                    val alt = cmd.altitude ?: 920.0
                    val throttle = cmd.throttle ?: 0.0f
                    val isBraking = cmd.effectiveBraking
                    val brakeState = when (cmd.brakeState?.uppercase()) {
                        "EMERGENCY" -> SimulatedBrakeState.EMERGENCY
                        "NORMAL" -> SimulatedBrakeState.NORMAL
                        else -> if (isBraking && accelMps2 < -5.0f) SimulatedBrakeState.EMERGENCY
                                else if (isBraking) SimulatedBrakeState.NORMAL
                                else SimulatedBrakeState.NONE
                    }

                    engine.setTelemetry(
                        lat = lat,
                        lon = lon,
                        speedMps = speedMps,
                        headingDeg = heading,
                        accelMps2 = accelMps2,
                        gpsAccuracyM = gpsAcc,
                        speedAccuracyMps = speedAcc,
                        headingAccuracyDeg = headingAcc,
                        altitudeM = alt,
                        throttle = throttle,
                        isBraking = isBraking,
                        brakeState = brakeState
                    )
                    successResult("SET_TELEMETRY", "Telemetry updated for $vId at ($lat, $lon), speed=${speedMps * 3.6f} km/h")
                }

                "INJECT_EVENT" -> {
                    val type = cmd.eventType?.uppercase() ?: "POTHOLE"
                    val sev = cmd.severity ?: (if (type == "HARD_BRAKING") 0.95 else 0.85)
                    val conf = cmd.confidence ?: (if (type == "HARD_BRAKING") 0.98 else 0.92)
                    val id = cmd.eventId
                    val expired = cmd.expired
                    val lat = cmd.effectiveLat
                    val lon = cmd.effectiveLon
                    engine.injectCustomEvent(
                        eventType = type,
                        severity = sev,
                        confidence = conf,
                        eventId = id,
                        expired = expired,
                        lat = lat,
                        lon = lon
                    )
                    successResult("INJECT_EVENT", "Event $type injected (id=$id, sev=$sev, conf=$conf, lat=$lat, lon=$lon)")
                }

                "STOP_SIMULATION" -> {
                    engine.stopSimulation()
                    successResult("STOP_SIMULATION", "Simulation stopped successfully")
                }

                "RESET" -> {
                    engine.reset()
                    successResult("RESET", "Simulation reset to default state")
                }

                "SET_VEHICLE_ID" -> {
                    val vId = cmd.effectiveVehicleId ?: return errorResult("SET_VEHICLE_ID", "Missing vehicle_id parameter")
                    engine.setVehicleId(vId)
                    successResult("SET_VEHICLE_ID", "Vehicle ID set to $vId")
                }

                "SET_INITIAL_POSITION" -> {
                    val lat = cmd.effectiveLat ?: return errorResult("SET_INITIAL_POSITION", "Missing lat parameter")
                    val lon = cmd.effectiveLon ?: return errorResult("SET_INITIAL_POSITION", "Missing lon parameter")
                    engine.setInitialPosition(lat, lon, cmd.effectiveHeading)
                    successResult("SET_INITIAL_POSITION", "Position set to ($lat, $lon)")
                }

                "SET_SPEED" -> {
                    val speedMps = cmd.effectiveSpeedMps ?: return errorResult("SET_SPEED", "Missing speed parameter")
                    engine.setSpeed(speedMps)
                    successResult("SET_SPEED", "Speed set to $speedMps m/s (${speedMps * 3.6f} km/h)")
                }

                "ACCELERATE" -> {
                    val targetMps = when {
                        cmd.targetSpeedMps != null -> cmd.targetSpeedMps
                        cmd.targetSpeedKmh != null -> cmd.targetSpeedKmh / 3.6f
                        cmd.speedKmh != null -> cmd.speedKmh / 3.6f
                        cmd.speedMps != null -> cmd.speedMps
                        else -> return errorResult("ACCELERATE", "Missing target_speed")
                    }
                    val rate = cmd.effectiveAccelMps2 ?: 2.0f
                    engine.accelerate(targetMps, rate)
                    successResult("ACCELERATE", "Accelerating to $targetMps m/s at $rate m/s^2")
                }

                "BRAKE" -> {
                    val targetMps = when {
                        cmd.targetSpeedMps != null -> cmd.targetSpeedMps
                        cmd.targetSpeedKmh != null -> cmd.targetSpeedKmh / 3.6f
                        else -> 0.0f
                    }
                    val rate = cmd.effectiveAccelMps2 ?: 2.5f
                    engine.brake(targetMps, rate)
                    successResult("BRAKE", "Braking to $targetMps m/s at $rate m/s^2")
                }

                "HARD_BRAKE" -> {
                    val rate = cmd.effectiveAccelMps2 ?: 8.0f
                    engine.hardBrake(rate)
                    successResult("HARD_BRAKE", "Emergency braking initiated at $rate m/s^2")
                }

                "TURN" -> {
                    val heading = cmd.targetHeading ?: cmd.effectiveHeading ?: return errorResult("TURN", "Missing target_heading parameter")
                    val rate = cmd.turnRateDegPerSec ?: 15.0f
                    engine.turn(heading, rate)
                    successResult("TURN", "Turning towards $heading deg at $rate deg/s")
                }

                "INJECT_POTHOLE" -> {
                    val sev = cmd.severity ?: 0.85
                    val conf = cmd.confidence ?: 0.92
                    engine.injectPothole(cmd.effectiveLat, cmd.effectiveLon, sev, conf, cmd.eventId)
                    successResult("INJECT_POTHOLE", "Pothole injected (sev=$sev, conf=$conf)")
                }

                "PAUSE" -> {
                    engine.pause()
                    successResult("PAUSE", "Simulation paused")
                }

                "RESUME" -> {
                    engine.resume()
                    successResult("RESUME", "Simulation resumed")
                }

                "GET_STATUS" -> {
                    successResult("GET_STATUS", "Current simulation status retrieved")
                }

                else -> {
                    errorResult(cmd.command, "Unknown command: ${cmd.command}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error executing command: ${cmd.command}", e)
            errorResult(cmd.command, "Execution failed: ${e.message}")
        }
    }

    private fun successResult(command: String, message: String): SimulationCommandResult {
        val v = engine.simulatedVehicle.value
        return SimulationCommandResult(
            success = true,
            command = command,
            message = message,
            vehicleId = v?.vehicleId,
            speedKmh = v?.speedKmh,
            latitude = v?.latitude,
            longitude = v?.longitude,
            heading = v?.headingDegrees,
            movementState = v?.movementState?.name,
            isSimulationActive = engine.isSimulationActive.value,
            lastEvent = v?.lastInjectedEvent,
            lastEventId = v?.lastInjectedEventId
        )
    }

    private fun errorResult(command: String, message: String): SimulationCommandResult {
        val v = engine.simulatedVehicle.value
        return SimulationCommandResult(
            success = false,
            command = command,
            message = message,
            vehicleId = v?.vehicleId,
            speedKmh = v?.speedKmh,
            latitude = v?.latitude,
            longitude = v?.longitude,
            heading = v?.headingDegrees,
            movementState = v?.movementState?.name,
            isSimulationActive = engine.isSimulationActive.value
        )
    }
}
