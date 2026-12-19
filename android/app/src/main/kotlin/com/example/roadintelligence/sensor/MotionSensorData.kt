package com.example.roadintelligence.sensor

data class MotionSensorData(
    // Raw Accelerometer readings (including gravity vector ~9.81 m/s²)
    val rawAccelX: Float = 0.0f,
    val rawAccelY: Float = 0.0f,
    val rawAccelZ: Float = 9.81f,

    // Android LinearAcceleration readings (gravity-compensated dynamic acceleration)
    val linearAccelX: Float = 0.0f,
    val linearAccelY: Float = 0.0f,
    val linearAccelZ: Float = 0.0f,

    // Gyroscope angular velocities (rad/s)
    val gyroX: Float = 0.0f, // Pitch rate
    val gyroY: Float = 0.0f, // Roll rate
    val gyroZ: Float = 0.0f, // Yaw rate

    // Vehicle-frame transformed dynamic accelerations (after mounting calibration)
    val vehicleLateralMps2: Float = 0.0f,      // Cornering (Right = positive)
    val vehicleLongitudinalMps2: Float = 0.0f,  // Forward / Braking (Forward = positive)
    val vehicleVerticalMps2: Float = 0.0f,      // Road bump / pothole shock (Up = positive)

    val timestampMonotonicNs: Long = 0L,
    val timestampUtcMs: Long = 0L,
    val samplingRateHz: Float = 50.0f,
    val isLinearAccelHardwareAvailable: Boolean = true
)
