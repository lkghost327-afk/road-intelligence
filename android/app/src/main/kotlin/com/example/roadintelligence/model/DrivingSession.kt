package com.example.roadintelligence.model

enum class SessionState {
    IDLE,
    ACTIVE,
    PAUSED
}

enum class CameraStatus {
    READY,
    ACTIVE,
    PERMISSION_REQUIRED,
    ERROR
}

enum class GpsStatus {
    NO_FIX,
    ACQUIRING,
    LOCKED,
    PERMISSION_REQUIRED
}

enum class SensorStatus {
    ACTIVE,
    IDLE,
    UNAVAILABLE
}

enum class NetworkStatus {
    ONLINE,
    OFFLINE
}

enum class SyncStatus {
    PENDING,
    UPLOADING,
    SENT,
    FAILED
}
