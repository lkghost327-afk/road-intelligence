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

/**
 * Physical orientation of the device (Euler angles derived from Android Rotation Vector).
 *
 * Distinct from GPS Course Over Ground (direction of physical vehicle travel).
 */
data class DeviceOrientationData(
    val headingDegrees: Float? = null,     // Compass Azimuth relative to Magnetic North [0, 360)
    val pitchDegrees: Float? = null,       // Tilt forward/backward [-180, 180]
    val rollDegrees: Float? = null,        // Tilt left/right [-90, 90]
    val accuracy: Int = SensorManager.SENSOR_STATUS_UNRELIABLE,
    val isAvailable: Boolean = false,
    val timestampUtcMs: Long = 0L
)

/**
 * Tracks device physical orientation using Android Sensor.TYPE_ROTATION_VECTOR
 * (hardware sensor fusion combining accelerometer, gyroscope, and magnetometer).
 */
class OrientationTracker(
    context: Context,
    private val clockSynchronizer: ClockSynchronizer = ClockSynchronizer(),
    private val sensorManager: SensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
) : SensorEventListener {

    companion object {
        private const val TAG = "OrientationTracker"
    }

    private val rotationVectorSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    val isAvailable: Boolean = rotationVectorSensor != null

    private val _orientationData = MutableStateFlow(DeviceOrientationData(isAvailable = isAvailable))
    val orientationData: StateFlow<DeviceOrientationData> = _orientationData.asStateFlow()

    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private var isListening = false
    private var onDataCallback: ((DeviceOrientationData) -> Unit)? = null

    fun startListening(
        samplingDelay: Int = SensorManager.SENSOR_DELAY_UI,
        onObservationReceived: (DeviceOrientationData) -> Unit = {}
    ) {
        if (isListening || rotationVectorSensor == null) return
        onDataCallback = onObservationReceived

        sensorManager.registerListener(this, rotationVectorSensor, samplingDelay)
        isListening = true
        Log.i(TAG, "Orientation tracking started using Rotation Vector sensor.")
    }

    fun stopListening() {
        if (!isListening) return
        sensorManager.unregisterListener(this)
        isListening = false
        onDataCallback = null
        Log.i(TAG, "Orientation tracking stopped.")
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ROTATION_VECTOR) return

        val timestampUtcMs = clockSynchronizer.monotonicNanosToUtcMs(event.timestamp)

        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        SensorManager.getOrientation(rotationMatrix, orientationAngles)

        // Azimuth (Heading relative to North)
        var headingDeg = Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
        if (headingDeg < 0f) {
            headingDeg += 360f
        }

        // Pitch & Roll in degrees
        val pitchDeg = Math.toDegrees(orientationAngles[1].toDouble()).toFloat()
        val rollDeg = Math.toDegrees(orientationAngles[2].toDouble()).toFloat()

        val data = DeviceOrientationData(
            headingDegrees = headingDeg,
            pitchDegrees = pitchDeg,
            rollDegrees = rollDeg,
            accuracy = event.accuracy,
            isAvailable = true,
            timestampUtcMs = timestampUtcMs
        )

        _orientationData.value = data
        onDataCallback?.invoke(data)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        // Monitored for magnetic interference / calibration status
    }
}
