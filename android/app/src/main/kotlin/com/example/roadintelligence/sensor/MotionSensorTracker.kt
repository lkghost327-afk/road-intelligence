package com.example.roadintelligence.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import com.example.roadintelligence.sync.ClockSynchronizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MotionSensorTracker(
    context: Context,
    val clockSynchronizer: ClockSynchronizer = ClockSynchronizer(),
    val calibration: SensorCalibration = SensorCalibration(),
    private val sensorManager: SensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
) : SensorEventListener {

    companion object {
        private const val TAG = "MotionSensorTracker"
        private const val ALPHA_GRAVITY_FILTER = 0.8f
    }

    private val rawAccelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val linearAccelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val gyroscope: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    val isRawAccelAvailable: Boolean = rawAccelerometer != null
    val isLinearAccelAvailable: Boolean = linearAccelerometer != null
    val isGyroAvailable: Boolean = gyroscope != null

    private val _sensorData = MutableStateFlow(MotionSensorData())
    val sensorData: StateFlow<MotionSensorData> = _sensorData.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    // Software gravity estimation fallback if TYPE_LINEAR_ACCELERATION is missing
    private val gravityEstimate = FloatArray(3) { if (it == 2) 9.81f else 0.0f }

    // Latest snapshot components
    @Volatile private var latestRawX = 0f
    @Volatile private var latestRawY = 0f
    @Volatile private var latestRawZ = 9.81f

    @Volatile private var latestLinX = 0f
    @Volatile private var latestLinY = 0f
    @Volatile private var latestLinZ = 0f

    @Volatile private var latestGyroX = 0f
    @Volatile private var latestGyroY = 0f
    @Volatile private var latestGyroZ = 0f

    private var onDataCallback: ((MotionSensorData) -> Unit)? = null

    fun startListening(
        samplingDelay: Int = SensorManager.SENSOR_DELAY_GAME,
        onObservationReceived: (MotionSensorData) -> Unit = {}
    ) {
        if (_isListening.value) return
        onDataCallback = onObservationReceived

        rawAccelerometer?.let {
            sensorManager.registerListener(this, it, samplingDelay)
        }
        linearAccelerometer?.let {
            sensorManager.registerListener(this, it, samplingDelay)
        }
        gyroscope?.let {
            sensorManager.registerListener(this, it, samplingDelay)
        }

        _isListening.value = true
        Log.i(TAG, "Motion sensor tracking started (RawAccel: $isRawAccelAvailable, LinAccel: $isLinearAccelAvailable, Gyro: $isGyroAvailable).")
    }

    fun stopListening() {
        if (!_isListening.value) return
        sensorManager.unregisterListener(this)
        _isListening.value = false
        onDataCallback = null
        Log.i(TAG, "Motion sensor tracking stopped.")
    }

    override fun onSensorChanged(event: SensorEvent) {
        val monotonicNs = event.timestamp
        val timestampUtcMs = clockSynchronizer.monotonicNanosToUtcMs(monotonicNs)

        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                latestRawX = event.values[0]
                latestRawY = event.values[1]
                latestRawZ = event.values[2]

                // If hardware linear acceleration is not available, estimate gravity & dynamic acceleration
                if (linearAccelerometer == null) {
                    gravityEstimate[0] = ALPHA_GRAVITY_FILTER * gravityEstimate[0] + (1 - ALPHA_GRAVITY_FILTER) * latestRawX
                    gravityEstimate[1] = ALPHA_GRAVITY_FILTER * gravityEstimate[1] + (1 - ALPHA_GRAVITY_FILTER) * latestRawY
                    gravityEstimate[2] = ALPHA_GRAVITY_FILTER * gravityEstimate[2] + (1 - ALPHA_GRAVITY_FILTER) * latestRawZ

                    latestLinX = latestRawX - gravityEstimate[0]
                    latestLinY = latestRawY - gravityEstimate[1]
                    latestLinZ = latestRawZ - gravityEstimate[2]
                }
            }

            Sensor.TYPE_LINEAR_ACCELERATION -> {
                latestLinX = event.values[0]
                latestLinY = event.values[1]
                latestLinZ = event.values[2]
            }

            Sensor.TYPE_GYROSCOPE -> {
                latestGyroX = event.values[0]
                latestGyroY = event.values[1]
                latestGyroZ = event.values[2]
            }
        }

        val vehicleVert = calibration.computeVehicleVerticalAcceleration(latestLinX, latestLinY, latestLinZ)

        val snapshot = MotionSensorData(
            rawAccelX = latestRawX,
            rawAccelY = latestRawY,
            rawAccelZ = latestRawZ,
            linearAccelX = latestLinX,
            linearAccelY = latestLinY,
            linearAccelZ = latestLinZ,
            gyroX = latestGyroX,
            gyroY = latestGyroY,
            gyroZ = latestGyroZ,
            vehicleVerticalMps2 = vehicleVert,
            timestampMonotonicNs = monotonicNs,
            timestampUtcMs = timestampUtcMs,
            isLinearAccelHardwareAvailable = isLinearAccelAvailable
        )

        _sensorData.value = snapshot
        onDataCallback?.invoke(snapshot)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        // Monitor sensor accuracy degradation (e.g. magnetic interference or calibration need)
    }
}
