package com.example.roadintelligence.simulation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Result of validating a simulator protocol command.
 */
data class SimulationValidationResult(
    val isValid: Boolean,
    val errorMessage: String = ""
)

/**
 * Commands dispatched from the ADB broadcast receiver to control simulated vehicles.
 * Implements the buildx.sim.v1 simulator protocol.
 */
@Serializable
data class SimulationCommand(
    val command: String,
    @SerialName("protocol_version") val protocolVersion: String? = null,
    val version: String? = null,
    val source: String? = null,
    @SerialName("is_simulated") val isSimulated: Boolean? = null,
    @SerialName("vehicle_id") val vehicleId: String? = null,
    val vehicle: String? = null,

    // Coordinates & Dynamics
    val lat: Double? = null,
    val latitude: Double? = null,
    val lon: Double? = null,
    val longitude: Double? = null,
    val altitude: Double? = null,
    @SerialName("gps_accuracy_m") val gpsAccuracyM: Float? = null,

    // Speed & Heading
    @SerialName("speed_kmh") val speedKmh: Float? = null,
    @SerialName("speed_mps") val speedMps: Float? = null,
    @SerialName("speed_accuracy_mps") val speedAccuracyMps: Float? = null,
    @SerialName("target_speed_kmh") val targetSpeedKmh: Float? = null,
    @SerialName("target_speed_mps") val targetSpeedMps: Float? = null,
    val heading: Float? = null,
    val cog: Float? = null,
    @SerialName("heading_accuracy_deg") val headingAccuracyDeg: Float? = null,
    @SerialName("target_heading") val targetHeading: Float? = null,

    // Acceleration & Controls
    @SerialName("accel_mps2") val accelMps2: Float? = null,
    val acceleration: Float? = null,
    @SerialName("rate_mps2") val rateMps2: Float? = null,
    @SerialName("turn_rate_deg_per_sec") val turnRateDegPerSec: Float? = null,
    val throttle: Float? = null,
    val braking: Boolean? = null,
    @SerialName("is_braking") val isBraking: Boolean? = null,
    @SerialName("brake_state") val brakeState: String? = null,
    @SerialName("frequency_hz") val frequencyHz: Int? = null,

    // Hazard Injection
    val severity: Double? = null,
    val confidence: Double? = null,
    @SerialName("event_type") val eventType: String? = null,
    @SerialName("event_id") val eventId: String? = null,
    @SerialName("is_diagnostic") val isDiagnostic: Boolean = true,
    val expired: Boolean = false
) {
    val effectiveVehicleId: String?
        get() = vehicleId ?: vehicle

    val effectiveLat: Double?
        get() = lat ?: latitude

    val effectiveLon: Double?
        get() = lon ?: longitude

    val effectiveSpeedMps: Float?
        get() = when {
            speedMps != null -> speedMps
            speedKmh != null -> speedKmh / 3.6f
            else -> null
        }

    val effectiveHeading: Float?
        get() = heading ?: cog

    val effectiveAccelMps2: Float?
        get() = accelMps2 ?: acceleration ?: rateMps2

    val effectiveBraking: Boolean
        get() = isBraking == true || braking == true || brakeState?.uppercase() == "NORMAL" || brakeState?.uppercase() == "EMERGENCY"

    /**
     * Validates that the command strictly complies with the buildx.sim.v1 protocol.
     */
    fun validate(): SimulationValidationResult {
        val proto = protocolVersion ?: version
        if (proto != "buildx.sim.v1") {
            return SimulationValidationResult(false, "Protocol version must be buildx.sim.v1, got '$proto'")
        }

        if (source != "SIMULATOR") {
            return SimulationValidationResult(false, "source must be SIMULATOR, got '$source'")
        }

        if (isSimulated != true) {
            return SimulationValidationResult(false, "is_simulated must be true, got '$isSimulated'")
        }

        val vId = effectiveVehicleId?.uppercase()
        if (vId != "CAR_A" && vId != "CAR_B") {
            return SimulationValidationResult(false, "vehicle ID must be CAR_A or CAR_B, got '$effectiveVehicleId'")
        }

        val cmd = command.trim().uppercase()
        val validCommands = setOf(
            "START_SIMULATION",
            "SET_TELEMETRY",
            "INJECT_EVENT",
            "RESET",
            "STOP_SIMULATION",
            "GET_STATUS",
            "PAUSE",
            "RESUME",
            "SET_SPEED",
            "ACCELERATE",
            "BRAKE",
            "HARD_BRAKE",
            "TURN",
            "INJECT_POTHOLE"
        )
        if (cmd !in validCommands) {
            return SimulationValidationResult(false, "Invalid command: '$command'")
        }

        // Validate numeric fields
        effectiveLat?.let {
            if (it < -90.0 || it > 90.0 || it.isNaN()) {
                return SimulationValidationResult(false, "Latitude must be between -90 and 90, got $it")
            }
        }

        effectiveLon?.let {
            if (it < -180.0 || it > 180.0 || it.isNaN()) {
                return SimulationValidationResult(false, "Longitude must be between -180 and 180, got $it")
            }
        }

        effectiveSpeedMps?.let {
            if (it < 0.0f || it.isNaN()) {
                return SimulationValidationResult(false, "Speed must be non-negative, got $it")
            }
        }

        effectiveHeading?.let {
            if (it.isNaN() || it.isInfinite()) {
                return SimulationValidationResult(false, "Heading must be a valid number, got $it")
            }
        }

        if (cmd == "INJECT_EVENT") {
            val type = eventType?.uppercase()
            if (type != "POTHOLE" && type != "HARD_BRAKING") {
                return SimulationValidationResult(false, "event_type must be POTHOLE or HARD_BRAKING, got '$eventType'")
            }
            if (severity != null && (severity < 0.0 || severity > 1.0 || severity.isNaN())) {
                return SimulationValidationResult(false, "severity must be in [0.0, 1.0], got $severity")
            }
            if (confidence != null && (confidence < 0.0 || confidence > 1.0 || confidence.isNaN())) {
                return SimulationValidationResult(false, "confidence must be in [0.0, 1.0], got $confidence")
            }
        }

        return SimulationValidationResult(true)
    }

    companion object {
        private val jsonParser = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        fun parse(jsonString: String): SimulationCommand {
            return jsonParser.decodeFromString(serializer(), jsonString)
        }
    }
}

/**
 * Utility for safely decoding Base64 simulator payloads across both Android and JVM runtimes.
 */
object SimulationDecoder {
    fun decodeBase64Json(base64Payload: String): String {
        val clean = base64Payload.trim()
        val bytes = try {
            java.util.Base64.getDecoder().decode(clean)
        } catch (e: Throwable) {
            try {
                android.util.Base64.decode(clean, android.util.Base64.DEFAULT)
            } catch (e2: Throwable) {
                throw IllegalArgumentException("Invalid Base64 payload: ${e.message}")
            }
        }
        return String(bytes, Charsets.UTF_8)
    }
}

/**
 * Result returned back via ADB broadcast response.
 */
@Serializable
data class SimulationCommandResult(
    val success: Boolean,
    val command: String,
    val message: String,
    val vehicleId: String? = null,
    val speedKmh: Float? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val heading: Float? = null,
    val movementState: String? = null,
    val isSimulationActive: Boolean = false,
    val lastEvent: String? = null,
    val lastEventId: String? = null
) {
    fun toJson(): String {
        return Json.encodeToString(serializer(), this)
    }
}
