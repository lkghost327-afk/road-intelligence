package com.example.roadintelligence.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.roadintelligence.data.local.RoadEventDao
import com.example.roadintelligence.data.local.RoadEventEntity
import com.example.roadintelligence.data.local.UploadStatus
import com.example.roadintelligence.data.remote.ApiClientFactory
import com.example.roadintelligence.data.remote.HazardNearbyDto
import com.example.roadintelligence.data.sync.RoadEventSyncManager
import com.example.roadintelligence.location.GpsLocationData
import com.example.roadintelligence.location.MotionState
import com.example.roadintelligence.model.AppSettings
import com.example.roadintelligence.model.CameraStatus
import com.example.roadintelligence.model.GpsStatus
import com.example.roadintelligence.model.NetworkStatus
import com.example.roadintelligence.model.RoadEventUiModel
import com.example.roadintelligence.model.SensorStatus
import com.example.roadintelligence.model.SessionState
import com.example.roadintelligence.model.SyncStatus
import com.example.roadintelligence.model.TelemetrySnapshot
import com.example.roadintelligence.sensor.DeviceOrientationData
import com.example.roadintelligence.sensor.MotionSensorData
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class MainUiState(
    val sessionState: SessionState = SessionState.IDLE,
    val sessionDurationSeconds: Long = 0L,
    val hasCameraPermission: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val cameraStatus: CameraStatus = CameraStatus.PERMISSION_REQUIRED,
    val gpsStatus: GpsStatus = GpsStatus.PERMISSION_REQUIRED,
    val sensorStatus: SensorStatus = SensorStatus.IDLE,
    val networkStatus: NetworkStatus = NetworkStatus.ONLINE,
    val telemetry: TelemetrySnapshot = TelemetrySnapshot(),
    val events: List<RoadEventUiModel> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val isSimulationActive: Boolean = false,
    val simulatedVehicle: com.example.roadintelligence.simulation.SimulatedVehicle? = null,
    val registeredBackendDeviceId: String? = null,
    val nearbyBackendHazards: List<HazardNearbyDto> = emptyList()
) {
    val pendingUploadCount: Int
        get() = events.count { it.syncStatus == SyncStatus.PENDING || it.syncStatus == SyncStatus.FAILED }
}

class MainScreenViewModel(
    private val database: RoadEventDao? = null,
    private val syncManager: RoadEventSyncManager? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null

    /** Callback invoked only after an event is successfully persisted to the local database */
    var onEventPersistedForV2v: ((RoadEventEntity) -> Unit)? = null

    init {
        loadPersistedEvents()
        registerDeviceWithBackend()
    }

    private fun registerDeviceWithBackend() {
        if (syncManager != null) {
            viewModelScope.launch {
                val model = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
                val osVer = "Android ${android.os.Build.VERSION.RELEASE} / API ${android.os.Build.VERSION.SDK_INT}"
                val reg = syncManager.registerDevice(model, osVer)
                if (reg != null) {
                    _uiState.update { it.copy(registeredBackendDeviceId = reg.deviceId) }
                    fetchNearbyHazards()
                }
            }
        }
    }

    private fun loadPersistedEvents() {
        database ?: return
        viewModelScope.launch {
            val entities = database.getAllEvents()
            val uiModels = entities.map { entityToUiModel(it) }
            _uiState.update { it.copy(events = uiModels) }
        }
    }

    fun updatePermissions(cameraGranted: Boolean, locationGranted: Boolean) {
        _uiState.update { current ->
            val updatedCamera = if (cameraGranted) {
                if (current.sessionState == SessionState.ACTIVE) CameraStatus.ACTIVE else CameraStatus.READY
            } else {
                CameraStatus.PERMISSION_REQUIRED
            }

            val updatedGps = if (locationGranted) {
                if (current.gpsStatus == GpsStatus.PERMISSION_REQUIRED) GpsStatus.ACQUIRING else current.gpsStatus
            } else {
                GpsStatus.PERMISSION_REQUIRED
            }

            current.copy(
                hasCameraPermission = cameraGranted,
                hasLocationPermission = locationGranted,
                cameraStatus = updatedCamera,
                gpsStatus = updatedGps
            )
        }
    }

    fun startMonitoring() {
        val current = _uiState.value
        if (!current.hasCameraPermission || !current.hasLocationPermission) {
            return
        }

        _uiState.update {
            it.copy(
                sessionState = SessionState.ACTIVE,
                sessionDurationSeconds = 0L,
                cameraStatus = CameraStatus.ACTIVE,
                sensorStatus = SensorStatus.ACTIVE
            )
        }

        startTimer()
        fetchNearbyHazards()
    }

    fun stopMonitoring() {
        stopTimer()
        _uiState.update {
            it.copy(
                sessionState = SessionState.IDLE,
                cameraStatus = if (it.hasCameraPermission) CameraStatus.READY else CameraStatus.PERMISSION_REQUIRED,
                sensorStatus = SensorStatus.IDLE
            )
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                _uiState.update {
                    if (it.sessionState == SessionState.ACTIVE) {
                        it.copy(sessionDurationSeconds = it.sessionDurationSeconds + 1)
                    } else {
                        it
                    }
                }
            }
        }
    }

    private fun stopTimer() {
        timerJob?.cancel()
        timerJob = null
    }

    fun updateTelemetry(snapshot: TelemetrySnapshot) {
        _uiState.update { current ->
            val updatedGpsStatus = if (snapshot.latitude != null && snapshot.longitude != null) {
                GpsStatus.LOCKED
            } else {
                current.gpsStatus
            }
            current.copy(
                telemetry = snapshot,
                gpsStatus = updatedGpsStatus
            )
        }
    }

    fun updateGpsLocation(loc: GpsLocationData) {
        _uiState.update { current ->
            val updatedTelemetry = current.telemetry.copy(
                latitude = loc.latitude,
                longitude = loc.longitude,
                altitudeMeters = loc.altitudeMeters,
                accuracyMeters = loc.horizontalAccuracyMeters,
                speedKmh = loc.speedKmh,
                bearingDegrees = loc.bearingDegrees,
                motionState = loc.motionState,
                rawSpeedMps = loc.rawSpeedMps,
                speedAccuracyMps = loc.speedAccuracyMps,
                courseOverGroundDegrees = loc.courseOverGroundDegrees,
                lastTrustedCourseDegrees = loc.lastTrustedCourseDegrees,
                lastTrustedCourseTimestampUtcMs = loc.lastTrustedCourseTimestampUtcMs,
                rawBearingDegrees = loc.rawBearingDegrees,
                bearingAccuracyDegrees = loc.bearingAccuracyDegrees,
                locationAgeMs = loc.locationAgeMs,
                locationProvider = loc.provider,
                hasSpeed = loc.hasSpeed,
                hasBearing = loc.hasBearing,
                isSpeedTrusted = loc.isSpeedTrusted,
                isCourseTrusted = loc.isCourseTrusted,
                timestampUtcMs = loc.timestampUtcMs
            )
            val updatedGpsStatus = if (loc.isQualityAcceptable && !loc.isStale) GpsStatus.LOCKED else GpsStatus.ACQUIRING
            current.copy(
                telemetry = updatedTelemetry,
                gpsStatus = updatedGpsStatus
            )
        }
    }

    fun updateMotionSensor(motion: MotionSensorData) {
        _uiState.update { current ->
            val updatedTelemetry = current.telemetry.copy(
                accelX = motion.rawAccelX,
                accelY = motion.rawAccelY,
                accelZ = motion.rawAccelZ,
                linearAccelZ = motion.vehicleVerticalMps2,
                gyroRateX = motion.gyroX,
                gyroRateY = motion.gyroY,
                gyroRateZ = motion.gyroZ
            )
            current.copy(
                telemetry = updatedTelemetry,
                sensorStatus = SensorStatus.ACTIVE
            )
        }
    }

    fun updateDeviceOrientation(orientation: DeviceOrientationData) {
        _uiState.update { current ->
            val updatedTelemetry = current.telemetry.copy(
                deviceHeadingDegrees = orientation.headingDegrees,
                devicePitchDegrees = orientation.pitchDegrees,
                deviceRollDegrees = orientation.rollDegrees
            )
            current.copy(telemetry = updatedTelemetry)
        }
    }

    fun updateSimulationState(active: Boolean, vehicle: com.example.roadintelligence.simulation.SimulatedVehicle?) {
        _uiState.update { current ->
            if (!active) {
                // Ensure stale simulation values are not shown as real vehicle measurements
                current.copy(
                    isSimulationActive = false,
                    simulatedVehicle = null,
                    telemetry = TelemetrySnapshot()
                )
            } else {
                current.copy(
                    isSimulationActive = true,
                    simulatedVehicle = vehicle
                )
            }
        }
    }

    fun clearSimulationTelemetry() {
        _uiState.update { current ->
            current.copy(
                isSimulationActive = false,
                simulatedVehicle = null,
                telemetry = TelemetrySnapshot()
            )
        }
    }

    fun logDiagnosticEvent(
        eventType: String = "POTHOLE",
        severity: Double = 0.85,
        confidence: Double = 0.92,
        customEventId: String? = null,
        isExpired: Boolean = false,
        sourceDeviceId: String = "LOCAL",
        overrideLat: Double? = null,
        overrideLon: Double? = null
    ) {
        val current = _uiState.value
        val lat = overrideLat ?: current.simulatedVehicle?.latitude ?: current.telemetry.latitude ?: 12.971600
        val lon = overrideLon ?: current.simulatedVehicle?.longitude ?: current.telemetry.longitude ?: 77.594600
        val eventId = customEventId ?: UUID.randomUUID().toString()
        val timestamp = if (isExpired) {
            System.currentTimeMillis() - 60_000L // 60s ago, well beyond TTL of 30s
        } else {
            System.currentTimeMillis()
        }

        // Strict physical separation: Course Over Ground represents vehicular track (never substitute compass heading)
        val courseOverGround = current.simulatedVehicle?.headingDegrees
            ?: current.telemetry.courseOverGroundDegrees
            ?: current.telemetry.lastTrustedCourseDegrees

        val newEvent = RoadEventUiModel(
            id = eventId,
            eventType = eventType,
            severity = severity,
            confidence = confidence,
            latitude = lat,
            longitude = lon,
            timestampMs = timestamp,
            syncStatus = SyncStatus.PENDING,
            hasEvidenceMedia = current.settings.allowEvidenceUpload
        )

        val entity = RoadEventEntity(
            clientEventId = eventId,
            eventType = eventType,
            confidence = confidence,
            severity = severity,
            latitude = lat,
            longitude = lon,
            gpsAccuracyM = if (current.isSimulationActive) 3.0f else (current.telemetry.accuracyMeters ?: 5.0f),
            bearing = courseOverGround,
            timestampUtcMs = timestamp,
            uploadStatus = UploadStatus.PENDING,
            hasEvidence = current.settings.allowEvidenceUpload,
            isDiagnostic = (sourceDeviceId != "CAMERA_AI"),
            sourceDeviceId = sourceDeviceId
        )

        // Rule: Persist to local offline database FIRST before transmission
        database?.let { db ->
            viewModelScope.launch {
                val persisted = db.insertEvent(entity)
                if (persisted) {
                    // Enqueue to V2V transmission pipeline ONLY after persistence confirms
                    onEventPersistedForV2v?.invoke(entity)
                }
            }
        } ?: run {
            // Standalone test fallback
            onEventPersistedForV2v?.invoke(entity)
        }

        _uiState.update { it.copy(events = listOf(newEvent) + it.events) }
    }

    fun recordCameraAiHazard(detection: com.example.roadintelligence.camera.HazardDetection) {
        logDiagnosticEvent(
            eventType = detection.hazardType,
            severity = detection.estimatedSeverity,
            confidence = detection.confidence,
            sourceDeviceId = "CAMERA_AI"
        )
    }

    fun triggerSync() {
        if (syncManager != null) {
            viewModelScope.launch {
                syncManager.syncPendingEvents()
                database?.let { db ->
                    val entities = db.getAllEvents()
                    _uiState.update { it.copy(events = entities.map { e -> entityToUiModel(e) }) }
                }
            }
        } else {
            // Standalone in-memory fallback
            _uiState.update { current ->
                val updated = current.events.map { event ->
                    if (event.syncStatus == SyncStatus.PENDING || event.syncStatus == SyncStatus.FAILED) {
                        event.copy(syncStatus = SyncStatus.SENT)
                    } else {
                        event
                    }
                }
                current.copy(events = updated)
            }
        }
    }

    fun updateSettings(newSettings: AppSettings) {
        _uiState.update { it.copy(settings = newSettings) }
    }

    fun fetchNearbyHazards(lat: Double? = null, lon: Double? = null, radiusM: Int = 1000) {
        val current = _uiState.value
        val targetLat = lat ?: current.simulatedVehicle?.latitude ?: current.telemetry.latitude ?: 12.9716
        val targetLon = lon ?: current.simulatedVehicle?.longitude ?: current.telemetry.longitude ?: 77.5946
        if (syncManager != null) {
            viewModelScope.launch {
                val hazards = syncManager.fetchNearbyHazards(targetLat, targetLon, radiusM)
                _uiState.update { it.copy(nearbyBackendHazards = hazards) }
            }
        }
    }

    private fun entityToUiModel(entity: RoadEventEntity): RoadEventUiModel {
        val uiStatus = when (entity.uploadStatus) {
            UploadStatus.PENDING -> SyncStatus.PENDING
            UploadStatus.UPLOADING -> SyncStatus.UPLOADING
            UploadStatus.SENT -> SyncStatus.SENT
            UploadStatus.RETRY_REQUIRED, UploadStatus.PERMANENTLY_FAILED -> SyncStatus.FAILED
        }
        return RoadEventUiModel(
            id = entity.clientEventId,
            eventType = entity.eventType,
            severity = entity.severity,
            confidence = entity.confidence,
            latitude = entity.latitude,
            longitude = entity.longitude,
            timestampMs = entity.timestampUtcMs,
            syncStatus = uiStatus,
            hasEvidenceMedia = entity.hasEvidence,
            evidenceS3Key = entity.evidenceS3Key
        )
    }

    override fun onCleared() {
        super.onCleared()
        stopTimer()
    }
}
