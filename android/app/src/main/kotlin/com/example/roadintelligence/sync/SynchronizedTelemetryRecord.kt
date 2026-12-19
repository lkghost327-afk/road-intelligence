package com.example.roadintelligence.sync

import com.example.roadintelligence.location.GpsLocationData
import com.example.roadintelligence.sensor.MotionSensorData

/**
 * Synchronised multi-modal telemetry record combining GPS, IMU, and Camera frames
 * mapped onto a common monotonic and UTC time base.
 */
data class SynchronizedTelemetryRecord(
    val timestampUtcMs: Long,
    val timestampMonotonicNs: Long,
    val clockUncertaintyMs: Long,
    val gpsLocation: GpsLocationData?,
    val motionSensor: MotionSensorData?,
    val associatedFrameSequence: Long? = null
)
