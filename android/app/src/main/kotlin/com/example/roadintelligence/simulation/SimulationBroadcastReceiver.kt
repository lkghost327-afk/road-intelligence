package com.example.roadintelligence.simulation

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.roadintelligence.BuildConfig

/**
 * Debug-only BroadcastReceiver to accept external ADB automation commands.
 *
 * Implements the buildx.sim.v1 simulator protocol:
 * Action: com.buildx.DEBUG_SIMULATION
 * Extra:  payload_b64 (Base64-encoded UTF-8 JSON string)
 *
 * Example ADB invocation:
 * adb shell am broadcast -a com.buildx.DEBUG_SIMULATION \
 *   -n com.example.roadintelligence/.simulation.SimulationBroadcastReceiver \
 *   --es payload_b64 '<BASE64_PAYLOAD>'
 */
class SimulationBroadcastReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_DEBUG_SIMULATION = "com.buildx.DEBUG_SIMULATION"
        const val ACTION_LEGACY_SIMULATION = "com.example.roadintelligence.SIMULATION_COMMAND"
        private const val TAG = "BuildXSimulation"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (!BuildConfig.DEBUG) {
            Log.w(TAG, "Rejecting simulation command in release build.")
            setResultCode(Activity.RESULT_CANCELED)
            setResultData("ERROR: Simulation disabled in release build")
            return
        }

        val action = intent.action
        if (action != ACTION_DEBUG_SIMULATION && action != ACTION_LEGACY_SIMULATION) {
            Log.w(TAG, "Ignored intent with action: $action")
            return
        }

        val payloadB64 = intent.getStringExtra("payload_b64")
        val rawPayload = intent.getStringExtra("payload")
        val explicitCommand = intent.getStringExtra("command")

        val commandObj: SimulationCommand = try {
            when {
                !payloadB64.isNullOrBlank() -> {
                    val jsonStr = try {
                        SimulationDecoder.decodeBase64Json(payloadB64)
                    } catch (e: Exception) {
                        val errResult = SimulationCommandResult(
                            success = false,
                            command = "DECODE_ERROR",
                            message = "Invalid Base64 payload: ${e.message}"
                        )
                        setResultCode(Activity.RESULT_CANCELED)
                        setResultData(errResult.toJson())
                        Log.e(TAG, "Failed to decode Base64 payload", e)
                        return
                    }
                    SimulationCommand.parse(jsonStr)
                }

                !rawPayload.isNullOrBlank() -> {
                    SimulationCommand.parse(rawPayload)
                }

                !explicitCommand.isNullOrBlank() -> {
                    SimulationCommand(
                        command = explicitCommand,
                        protocolVersion = "buildx.sim.v1",
                        source = "SIMULATOR",
                        isSimulated = true,
                        vehicleId = intent.getStringExtra("vehicle_id") ?: intent.getStringExtra("vehicle"),
                        lat = extractDouble(intent, "lat") ?: extractDouble(intent, "latitude"),
                        lon = extractDouble(intent, "lon") ?: extractDouble(intent, "longitude"),
                        altitude = extractDouble(intent, "altitude"),
                        speedKmh = extractFloat(intent, "speed_kmh"),
                        speedMps = extractFloat(intent, "speed_mps") ?: extractFloat(intent, "speed"),
                        speedAccuracyMps = extractFloat(intent, "speed_accuracy_mps"),
                        targetSpeedKmh = extractFloat(intent, "target_speed_kmh"),
                        targetSpeedMps = extractFloat(intent, "target_speed_mps"),
                        heading = extractFloat(intent, "heading") ?: extractFloat(intent, "cog"),
                        headingAccuracyDeg = extractFloat(intent, "heading_accuracy_deg"),
                        targetHeading = extractFloat(intent, "target_heading"),
                        accelMps2 = extractFloat(intent, "accel_mps2") ?: extractFloat(intent, "acceleration"),
                        rateMps2 = extractFloat(intent, "rate_mps2"),
                        turnRateDegPerSec = extractFloat(intent, "turn_rate_deg_per_sec"),
                        throttle = extractFloat(intent, "throttle"),
                        braking = if (intent.hasExtra("braking")) intent.getBooleanExtra("braking", false) else null,
                        isBraking = if (intent.hasExtra("is_braking")) intent.getBooleanExtra("is_braking", false) else null,
                        brakeState = intent.getStringExtra("brake_state"),
                        gpsAccuracyM = extractFloat(intent, "gps_accuracy_m"),
                        frequencyHz = if (intent.hasExtra("frequency_hz")) intent.getIntExtra("frequency_hz", 10) else null,
                        severity = extractDouble(intent, "severity") ?: 0.85,
                        confidence = extractDouble(intent, "confidence") ?: 0.92,
                        eventType = intent.getStringExtra("event_type"),
                        eventId = intent.getStringExtra("event_id"),
                        isDiagnostic = intent.getBooleanExtra("is_diagnostic", true),
                        expired = intent.getBooleanExtra("expired", false)
                    )
                }

                else -> {
                    val errResult = SimulationCommandResult(
                        success = false,
                        command = "UNKNOWN",
                        message = "Missing 'payload_b64', 'payload', or 'command' extra in broadcast"
                    )
                    setResultCode(Activity.RESULT_CANCELED)
                    setResultData(errResult.toJson())
                    Log.e(TAG, "Broadcast failed: Missing payload_b64 or command")
                    return
                }
            }
        } catch (e: Exception) {
            val errResult = SimulationCommandResult(
                success = false,
                command = "PARSE_ERROR",
                message = "Failed to parse command JSON: ${e.message}"
            )
            setResultCode(Activity.RESULT_CANCELED)
            setResultData(errResult.toJson())
            Log.e(TAG, "Failed to parse command payload", e)
            return
        }

        // Strict protocol validation
        val validation = commandObj.validate()
        if (!validation.isValid) {
            val errResult = SimulationCommandResult(
                success = false,
                command = commandObj.command,
                message = "Protocol validation rejected: ${validation.errorMessage}"
            )
            setResultCode(Activity.RESULT_CANCELED)
            setResultData(errResult.toJson())
            Log.w(TAG, "Rejected invalid simulator command: ${validation.errorMessage}")
            return
        }

        val result = VehicleSimulationCoordinator.executeCommand(commandObj)
        setResultCode(if (result.success) Activity.RESULT_OK else Activity.RESULT_CANCELED)
        setResultData(result.toJson())
        Log.i(TAG, "Broadcast handled: ${result.toJson()}")
    }

    private fun extractDouble(intent: Intent, key: String): Double? {
        if (!intent.hasExtra(key)) return null
        intent.getStringExtra(key)?.toDoubleOrNull()?.let { return it }
        val d = intent.getDoubleExtra(key, Double.NaN)
        if (!d.isNaN()) return d
        val f = intent.getFloatExtra(key, Float.NaN)
        if (!f.isNaN()) return f.toDouble()
        return null
    }

    private fun extractFloat(intent: Intent, key: String): Float? {
        if (!intent.hasExtra(key)) return null
        intent.getStringExtra(key)?.toFloatOrNull()?.let { return it }
        val f = intent.getFloatExtra(key, Float.NaN)
        if (!f.isNaN()) return f
        val d = intent.getDoubleExtra(key, Double.NaN)
        if (!d.isNaN()) return d.toFloat()
        return null
    }
}
