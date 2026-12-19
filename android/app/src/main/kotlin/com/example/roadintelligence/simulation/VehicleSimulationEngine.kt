package com.example.roadintelligence.simulation

import android.location.Location
import android.os.SystemClock
import android.util.Log
import com.example.roadintelligence.sensor.DeviceOrientationData
import com.example.roadintelligence.sensor.MotionSensorData
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Deterministic vehicle telemetry and hazard simulation engine.
 *
 * Runs a configurable tick loop (default 10 Hz) generating realistic kinematics,
 * coordinates, speeds, IMU forces, and hazard events.
 */
class VehicleSimulationEngine(
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default
) {
    companion object {
        private const val TAG = "BuildXSimulation"
        const val DEFAULT_FREQUENCY_HZ = 10
        const val DEFAULT_INTERVAL_MS = 100L
    }

    private val scope = CoroutineScope(dispatcher + Job())
    private var simulationJob: Job? = null

    private val _simulatedVehicle = MutableStateFlow<SimulatedVehicle?>(null)
    val simulatedVehicle: StateFlow<SimulatedVehicle?> = _simulatedVehicle.asStateFlow()

    private val _isSimulationActive = MutableStateFlow(false)
    val isSimulationActive: StateFlow<Boolean> = _isSimulationActive.asStateFlow()

    // Internal vehicle dynamic state
    @Volatile private var currentVehicleId: String = "CAR_A"
    @Volatile private var currentLat: Double = 12.971600
    @Volatile private var currentLon: Double = 77.594600
    @Volatile private var currentAlt: Double = 920.0
    @Volatile private var currentSpeedMps: Float = 0.0f
    @Volatile private var targetSpeedMps: Float = 0.0f
    @Volatile private var currentHeadingDeg: Float = 90.0f
    @Volatile private var targetHeadingDeg: Float = 90.0f
    @Volatile private var currentAccelRateMps2: Float = 2.0f
    @Volatile private var currentTurnRateDegPerSec: Float = 15.0f
    @Volatile private var currentBrakeState: SimulatedBrakeState = SimulatedBrakeState.NONE
    @Volatile private var currentMovementState: SimulatedMovementState = SimulatedMovementState.STOPPED
    @Volatile private var isPaused: Boolean = false
    @Volatile private var updateIntervalMs: Long = DEFAULT_INTERVAL_MS
    @Volatile private var lastInjectedEvent: String? = null
    @Volatile private var lastInjectedEventId: String? = null
    @Volatile private var potholeVerticalDisturbanceMps2: Float = 0.0f

    // External listener hooks
    var onLocationGenerated: ((Location) -> Unit)? = null
    var onMotionGenerated: ((MotionSensorData) -> Unit)? = null
    var onOrientationGenerated: ((DeviceOrientationData) -> Unit)? = null
    var onHazardTriggered: ((eventType: String, severity: Double, confidence: Double, eventId: String?, expired: Boolean, lat: Double?, lon: Double?) -> Unit)? = null

    /**
     * Starts vehicle simulation with the specified initial parameters.
     */
    fun startSimulation(
        vehicleId: String = "CAR_A",
        initialLat: Double = 12.971600,
        initialLon: Double = 77.594600,
        initialSpeedMps: Float = 0.0f,
        initialHeadingDeg: Float = 90.0f,
        frequencyHz: Int = DEFAULT_FREQUENCY_HZ
    ) {
        stopSimulation()

        currentVehicleId = vehicleId
        currentLat = initialLat
        currentLon = initialLon
        currentSpeedMps = initialSpeedMps.coerceAtLeast(0.0f)
        targetSpeedMps = currentSpeedMps
        currentHeadingDeg = (initialHeadingDeg % 360.0f + 360.0f) % 360.0f
        targetHeadingDeg = currentHeadingDeg
        currentBrakeState = SimulatedBrakeState.NONE
        currentMovementState = if (currentSpeedMps > 0.1f) SimulatedMovementState.CRUISING else SimulatedMovementState.STOPPED
        isPaused = false
        updateIntervalMs = (1000L / frequencyHz.coerceIn(1, 50)).coerceAtLeast(20L)
        lastInjectedEvent = null
        lastInjectedEventId = null

        _isSimulationActive.value = true
        publishState()

        simulationJob = scope.launch {
            Log.i(TAG, "Simulation started for $currentVehicleId at $currentLat, $currentLon, speed=$currentSpeedMps m/s, heading=$currentHeadingDeg deg")
            var lastTickNs = SystemClock.elapsedRealtimeNanos()

            while (isActive) {
                delay(updateIntervalMs)
                if (isPaused) continue

                val nowNs = SystemClock.elapsedRealtimeNanos()
                val dtSeconds = ((nowNs - lastTickNs) / 1_000_000_000.0f).coerceIn(0.01f, 0.5f)
                lastTickNs = nowNs

                tick(dtSeconds)
            }
        }
    }

    /**
     * Stops the simulation engine cleanly.
     */
    fun stopSimulation() {
        simulationJob?.cancel()
        simulationJob = null
        _isSimulationActive.value = false
        _simulatedVehicle.value = null
        Log.i(TAG, "Simulation stopped.")
    }

    fun pause() {
        isPaused = true
        Log.i(TAG, "Simulation paused.")
    }

    fun resume() {
        isPaused = false
        Log.i(TAG, "Simulation resumed.")
    }

    fun reset() {
        stopSimulation()
        currentSpeedMps = 0.0f
        targetSpeedMps = 0.0f
        currentAccelRateMps2 = 2.0f
        currentBrakeState = SimulatedBrakeState.NONE
        currentMovementState = SimulatedMovementState.STOPPED
        lastInjectedEvent = null
        lastInjectedEventId = null
        potholeVerticalDisturbanceMps2 = 0.0f
        Log.i(TAG, "Simulation reset.")
    }

    fun setVehicleId(id: String) {
        currentVehicleId = id
        publishState()
        Log.i(TAG, "Vehicle ID updated to: $id")
    }

    /**
     * Directly streams externally-calculated vehicle telemetry from the desktop driving simulator.
     * Updates GPS, kinematics, IMU, and orientation without persisting as a RoadEvent.
     */
    fun setTelemetry(
        lat: Double,
        lon: Double,
        speedMps: Float,
        headingDeg: Float,
        accelMps2: Float = 0.0f,
        gpsAccuracyM: Float = 3.0f,
        speedAccuracyMps: Float = 0.5f,
        headingAccuracyDeg: Float = 2.0f,
        altitudeM: Double = 920.0,
        throttle: Float = 0.0f,
        isBraking: Boolean = false,
        brakeState: SimulatedBrakeState = SimulatedBrakeState.NONE
    ) {
        if (!_isSimulationActive.value) {
            _isSimulationActive.value = true
        }

        currentLat = lat
        currentLon = lon
        currentAlt = altitudeM
        currentSpeedMps = speedMps.coerceAtLeast(0.0f)
        targetSpeedMps = currentSpeedMps
        currentHeadingDeg = (headingDeg % 360.0f + 360.0f) % 360.0f
        targetHeadingDeg = currentHeadingDeg
        currentAccelRateMps2 = accelMps2

        currentBrakeState = when {
            brakeState != SimulatedBrakeState.NONE -> brakeState
            isBraking && accelMps2 < -5.0f -> SimulatedBrakeState.EMERGENCY
            isBraking -> SimulatedBrakeState.NORMAL
            else -> SimulatedBrakeState.NONE
        }

        currentMovementState = when {
            currentSpeedMps <= 0.05f -> SimulatedMovementState.STOPPED
            currentBrakeState == SimulatedBrakeState.EMERGENCY -> SimulatedMovementState.EMERGENCY_BRAKING
            currentBrakeState == SimulatedBrakeState.NORMAL -> SimulatedMovementState.BRAKING
            accelMps2 > 0.5f -> SimulatedMovementState.ACCELERATING
            else -> SimulatedMovementState.CRUISING
        }

        val nowMs = System.currentTimeMillis()
        val loc = Location("simulator").apply {
            latitude = currentLat
            longitude = currentLon
            altitude = currentAlt
            speed = currentSpeedMps
            bearing = currentHeadingDeg
            accuracy = gpsAccuracyM
            time = nowMs
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                speedAccuracyMetersPerSecond = speedAccuracyMps
                bearingAccuracyDegrees = headingAccuracyDeg
            }
        }

        val (rawX, rawY, rawZ) = VehicleKinematics.estimateImuMotion(
            speedMps = currentSpeedMps,
            accelerationMps2 = accelMps2,
            turnRateDegPerSec = 0.0f,
            roadRoughnessMps2 = potholeVerticalDisturbanceMps2
        )
        val motionData = MotionSensorData(
            rawAccelX = rawX,
            rawAccelY = rawY,
            rawAccelZ = rawZ,
            vehicleLongitudinalMps2 = accelMps2,
            vehicleLateralMps2 = rawX,
            vehicleVerticalMps2 = potholeVerticalDisturbanceMps2,
            gyroZ = 0.0f,
            timestampUtcMs = nowMs
        )

        val orientationData = DeviceOrientationData(
            headingDegrees = currentHeadingDeg,
            pitchDegrees = if (accelMps2 < -4.0f) -2.5f else 0.0f,
            rollDegrees = 0.0f,
            isAvailable = true,
            timestampUtcMs = nowMs
        )

        onLocationGenerated?.invoke(loc)
        onMotionGenerated?.invoke(motionData)
        onOrientationGenerated?.invoke(orientationData)

        publishState()
    }

    fun setInitialPosition(lat: Double, lon: Double, heading: Float? = null) {
        currentLat = lat
        currentLon = lon
        if (heading != null) {
            currentHeadingDeg = (heading % 360.0f + 360.0f) % 360.0f
            targetHeadingDeg = currentHeadingDeg
        }
        publishState()
        Log.i(TAG, "Position updated: ($currentLat, $currentLon), heading: $currentHeadingDeg")
    }

    fun setSpeed(speedMps: Float) {
        val speed = speedMps.coerceAtLeast(0.0f)
        currentSpeedMps = speed
        targetSpeedMps = speed
        currentBrakeState = SimulatedBrakeState.NONE
        currentMovementState = if (speed > 0.1f) SimulatedMovementState.CRUISING else SimulatedMovementState.STOPPED
        publishState()
        Log.i(TAG, "Speed set to $speed m/s (${speed * 3.6f} km/h)")
    }

    fun accelerate(targetSpeedMps: Float, rateMps2: Float = 2.0f) {
        this.targetSpeedMps = targetSpeedMps.coerceAtLeast(0.0f)
        this.currentAccelRateMps2 = kotlin.math.abs(rateMps2).coerceAtLeast(0.1f)
        this.currentBrakeState = SimulatedBrakeState.NONE
        this.currentMovementState = SimulatedMovementState.ACCELERATING
        Log.i(TAG, "Accelerating to $targetSpeedMps m/s at $rateMps2 m/s^2")
    }

    fun brake(targetSpeedMps: Float = 0.0f, rateMps2: Float = 2.5f) {
        this.targetSpeedMps = targetSpeedMps.coerceAtLeast(0.0f)
        this.currentAccelRateMps2 = kotlin.math.abs(rateMps2).coerceAtLeast(0.1f)
        this.currentBrakeState = SimulatedBrakeState.NORMAL
        this.currentMovementState = SimulatedMovementState.BRAKING
        Log.i(TAG, "Normal braking to $targetSpeedMps m/s at $rateMps2 m/s^2")
    }

    /**
     * Executes emergency braking: rapid deceleration (-8.0 m/s^2) to 0,
     * sets brake state to EMERGENCY, and injects a HARD_BRAKING hazard alert.
     */
    fun hardBrake(rateMps2: Float = 8.0f) {
        val rate = kotlin.math.abs(rateMps2).coerceAtLeast(5.0f)
        this.targetSpeedMps = 0.0f
        this.currentAccelRateMps2 = rate
        this.currentBrakeState = SimulatedBrakeState.EMERGENCY
        this.currentMovementState = SimulatedMovementState.EMERGENCY_BRAKING

        Log.w(TAG, "EMERGENCY BRAKING initiated at $rate m/s^2!")

        // Auto-inject sudden braking event into the safety pipeline
        injectCustomEvent(
            eventType = "HARD_BRAKING",
            severity = 0.95,
            confidence = 0.98
        )
    }

    fun turn(targetHeadingDeg: Float, turnRateDegPerSec: Float = 15.0f) {
        this.targetHeadingDeg = (targetHeadingDeg % 360.0f + 360.0f) % 360.0f
        this.currentTurnRateDegPerSec = kotlin.math.abs(turnRateDegPerSec).coerceAtLeast(1.0f)
        this.currentMovementState = SimulatedMovementState.TURNING
        Log.i(TAG, "Turning towards $targetHeadingDeg deg at $turnRateDegPerSec deg/s")
    }

    fun injectPothole(
        lat: Double? = null,
        lon: Double? = null,
        severity: Double = 0.85,
        confidence: Double = 0.92,
        eventId: String? = null
    ) {
        val eventLat = lat ?: currentLat
        val eventLon = lon ?: currentLon
        val id = eventId ?: UUID.randomUUID().toString()

        lastInjectedEvent = "POTHOLE"
        lastInjectedEventId = id
        potholeVerticalDisturbanceMps2 = 12.5f // Transient vertical spike

        Log.i(TAG, "Injecting POTHOLE at ($eventLat, $eventLon), severity=$severity, confidence=$confidence, id=$id")

        onHazardTriggered?.invoke("POTHOLE", severity, confidence, id, false, eventLat, eventLon)
        publishState()
    }

    fun injectCustomEvent(
        eventType: String,
        severity: Double = 0.85,
        confidence: Double = 0.92,
        eventId: String? = null,
        expired: Boolean = false,
        lat: Double? = null,
        lon: Double? = null
    ) {
        val id = eventId ?: UUID.randomUUID().toString()
        val eventLat = lat ?: currentLat
        val eventLon = lon ?: currentLon
        lastInjectedEvent = eventType
        lastInjectedEventId = id

        Log.i(TAG, "Injecting hazard event: $eventType at ($eventLat, $eventLon), id=$id, expired=$expired, sev=$severity")

        onHazardTriggered?.invoke(eventType, severity, confidence, id, expired, eventLat, eventLon)
        publishState()
    }

    /**
     * Executes one simulation step of duration dtSeconds.
     */
    internal fun tick(dtSeconds: Float) {
        // 1. Update Speed
        val (newSpeed, effectiveAccel) = VehicleKinematics.updateSpeed(
            currentSpeedMps = currentSpeedMps,
            targetSpeedMps = targetSpeedMps,
            accelerationMps2 = currentAccelRateMps2,
            dtSeconds = dtSeconds
        )
        currentSpeedMps = newSpeed

        // 2. Update Heading
        val (newHeading, effectiveTurnRate) = VehicleKinematics.updateHeading(
            currentHeadingDeg = currentHeadingDeg,
            targetHeadingDeg = targetHeadingDeg,
            turnRateDegPerSec = currentTurnRateDegPerSec,
            dtSeconds = dtSeconds
        )
        currentHeadingDeg = newHeading

        // 3. Update Position
        val distanceTraveled = (currentSpeedMps * dtSeconds).toDouble()
        if (distanceTraveled > 0.0) {
            val (nextLat, nextLon) = VehicleKinematics.computeNextPosition(
                latDeg = currentLat,
                lonDeg = currentLon,
                distanceMeters = distanceTraveled,
                headingDeg = currentHeadingDeg
            )
            currentLat = nextLat
            currentLon = nextLon
        }

        // 4. Update Movement State
        currentMovementState = when {
            currentSpeedMps <= 0.05f && targetSpeedMps <= 0.05f -> {
                currentBrakeState = SimulatedBrakeState.NONE
                SimulatedMovementState.STOPPED
            }
            currentBrakeState == SimulatedBrakeState.EMERGENCY -> {
                SimulatedMovementState.EMERGENCY_BRAKING
            }
            currentSpeedMps > targetSpeedMps -> {
                SimulatedMovementState.BRAKING
            }
            currentSpeedMps < targetSpeedMps -> {
                currentBrakeState = SimulatedBrakeState.NONE
                SimulatedMovementState.ACCELERATING
            }
            kotlin.math.abs(effectiveTurnRate) > 0.5f -> {
                SimulatedMovementState.TURNING
            }
            else -> {
                currentBrakeState = SimulatedBrakeState.NONE
                SimulatedMovementState.CRUISING
            }
        }

        // Decay pothole vertical disturbance spike
        val activeRoughness = potholeVerticalDisturbanceMps2
        if (potholeVerticalDisturbanceMps2 > 0.1f) {
            potholeVerticalDisturbanceMps2 *= 0.5f
        } else {
            potholeVerticalDisturbanceMps2 = 0.0f
        }

        // 5. Construct Android Location
        val nowMs = System.currentTimeMillis()
        val loc = Location("simulator").apply {
            latitude = currentLat
            longitude = currentLon
            altitude = currentAlt
            speed = currentSpeedMps
            bearing = currentHeadingDeg
            accuracy = 3.0f
            time = nowMs
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }

        // 6. Construct Motion Sensor Data
        val (rawX, rawY, rawZ) = VehicleKinematics.estimateImuMotion(
            speedMps = currentSpeedMps,
            accelerationMps2 = effectiveAccel,
            turnRateDegPerSec = effectiveTurnRate,
            roadRoughnessMps2 = activeRoughness
        )
        val motionData = MotionSensorData(
            rawAccelX = rawX,
            rawAccelY = rawY,
            rawAccelZ = rawZ,
            vehicleLongitudinalMps2 = effectiveAccel,
            vehicleLateralMps2 = rawX,
            vehicleVerticalMps2 = activeRoughness,
            gyroZ = Math.toRadians(effectiveTurnRate.toDouble()).toFloat(),
            timestampUtcMs = nowMs
        )

        // 7. Construct Device Orientation Data
        val orientationData = DeviceOrientationData(
            headingDegrees = currentHeadingDeg,
            pitchDegrees = if (effectiveAccel < -4.0f) -2.5f else 0.0f, // Slight pitch-down during hard brake
            rollDegrees = if (rawX > 1.0f) 1.5f else 0.0f,
            isAvailable = true,
            timestampUtcMs = nowMs
        )

        // 8. Dispatch Callbacks
        onLocationGenerated?.invoke(loc)
        onMotionGenerated?.invoke(motionData)
        onOrientationGenerated?.invoke(orientationData)

        publishState()
    }

    private fun publishState() {
        _simulatedVehicle.value = SimulatedVehicle(
            vehicleId = currentVehicleId,
            latitude = currentLat,
            longitude = currentLon,
            altitudeMeters = currentAlt,
            speedMps = currentSpeedMps,
            headingDegrees = currentHeadingDeg,
            accelerationMps2 = currentAccelRateMps2,
            movementState = currentMovementState,
            brakeState = currentBrakeState,
            timestampUtcMs = System.currentTimeMillis(),
            sourceIdentifier = "SIMULATOR",
            lastInjectedEvent = lastInjectedEvent,
            lastInjectedEventId = lastInjectedEventId,
            isSimulationActive = _isSimulationActive.value
        )
    }
}
