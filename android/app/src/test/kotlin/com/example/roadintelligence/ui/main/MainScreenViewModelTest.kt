package com.example.roadintelligence.ui.main

import com.example.roadintelligence.model.AppSettings
import com.example.roadintelligence.model.CameraStatus
import com.example.roadintelligence.model.GpsStatus
import com.example.roadintelligence.model.SensorStatus
import com.example.roadintelligence.model.SessionState
import com.example.roadintelligence.model.SyncStatus
import com.example.roadintelligence.model.TelemetrySnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainScreenViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialState_isStandbyWithPermissionsRequired() {
        val viewModel = MainScreenViewModel()
        val state = viewModel.uiState.value

        assertEquals(SessionState.IDLE, state.sessionState)
        assertEquals(0L, state.sessionDurationSeconds)
        assertFalse(state.hasCameraPermission)
        assertFalse(state.hasLocationPermission)
        assertEquals(CameraStatus.PERMISSION_REQUIRED, state.cameraStatus)
        assertEquals(GpsStatus.PERMISSION_REQUIRED, state.gpsStatus)
        assertEquals(SensorStatus.IDLE, state.sensorStatus)
        assertEquals(0, state.pendingUploadCount)
    }

    @Test
    fun updatePermissions_transitionsStatusToReadyAndAcquiring() {
        val viewModel = MainScreenViewModel()

        viewModel.updatePermissions(cameraGranted = true, locationGranted = true)
        val state = viewModel.uiState.value

        assertTrue(state.hasCameraPermission)
        assertTrue(state.hasLocationPermission)
        assertEquals(CameraStatus.READY, state.cameraStatus)
        assertEquals(GpsStatus.ACQUIRING, state.gpsStatus)
    }

    @Test
    fun startMonitoring_blockedWithoutPermissions() {
        val viewModel = MainScreenViewModel()

        viewModel.startMonitoring()
        val state = viewModel.uiState.value

        // Should remain IDLE because permissions are missing
        assertEquals(SessionState.IDLE, state.sessionState)
    }

    @Test
    fun startMonitoring_whenPermissionsGranted_startsActiveSession() {
        val viewModel = MainScreenViewModel()
        viewModel.updatePermissions(cameraGranted = true, locationGranted = true)

        viewModel.startMonitoring()
        val state = viewModel.uiState.value

        assertEquals(SessionState.ACTIVE, state.sessionState)
        assertEquals(CameraStatus.ACTIVE, state.cameraStatus)
        assertEquals(SensorStatus.ACTIVE, state.sensorStatus)
    }

    @Test
    fun stopMonitoring_returnsToStandbyState() {
        val viewModel = MainScreenViewModel()
        viewModel.updatePermissions(cameraGranted = true, locationGranted = true)
        viewModel.startMonitoring()

        viewModel.stopMonitoring()
        val state = viewModel.uiState.value

        assertEquals(SessionState.IDLE, state.sessionState)
        assertEquals(CameraStatus.READY, state.cameraStatus)
        assertEquals(SensorStatus.IDLE, state.sensorStatus)
    }

    @Test
    fun updateTelemetry_updatesSnapshotAndLocksGps() {
        val viewModel = MainScreenViewModel()
        viewModel.updatePermissions(cameraGranted = true, locationGranted = true)

        val snapshot = TelemetrySnapshot(
            latitude = 37.7749,
            longitude = -122.4194,
            accuracyMeters = 3.5f,
            speedKmh = 45.0f,
            bearingDegrees = 180.0f,
            accelX = 0.1f,
            accelY = 0.2f,
            accelZ = 9.8f
        )

        viewModel.updateTelemetry(snapshot)
        val state = viewModel.uiState.value

        assertEquals(GpsStatus.LOCKED, state.gpsStatus)
        assertEquals(37.7749, state.telemetry.latitude!!, 0.0001)
        assertEquals(-122.4194, state.telemetry.longitude!!, 0.0001)
        assertEquals(45.0f, state.telemetry.speedKmh!!, 0.01f)
    }

    @Test
    fun logDiagnosticEvent_addsToEventsListAndIncrementsPendingCount() {
        val viewModel = MainScreenViewModel()
        viewModel.updatePermissions(cameraGranted = true, locationGranted = true)
        viewModel.updateTelemetry(
            TelemetrySnapshot(latitude = 12.9716, longitude = 77.5946)
        )

        viewModel.logDiagnosticEvent(eventType = "POTHOLE", severity = 0.85, confidence = 0.90)
        val state = viewModel.uiState.value

        assertEquals(1, state.events.size)
        assertEquals(1, state.pendingUploadCount)
        assertEquals("POTHOLE", state.events.first().eventType)
        assertEquals(0.85, state.events.first().severity, 0.01)
        assertEquals(SyncStatus.PENDING, state.events.first().syncStatus)
    }

    @Test
    fun triggerSync_marksPendingEventsAsSent() {
        val viewModel = MainScreenViewModel()
        viewModel.logDiagnosticEvent("DEBRIS", 0.70, 0.80)
        assertEquals(1, viewModel.uiState.value.pendingUploadCount)

        viewModel.triggerSync()
        val state = viewModel.uiState.value

        assertEquals(0, state.pendingUploadCount)
        assertEquals(SyncStatus.SENT, state.events.first().syncStatus)
    }

    @Test
    fun updateSettings_persistsNewConfiguration() {
        val viewModel = MainScreenViewModel()
        val newSettings = AppSettings(
            apiBaseUrl = "http://192.168.1.150:8000",
            samplingFps = 5,
            allowEvidenceUpload = false,
            syncOverWifiOnly = true
        )

        viewModel.updateSettings(newSettings)
        val state = viewModel.uiState.value

        assertEquals("http://192.168.1.150:8000", state.settings.apiBaseUrl)
        assertEquals(5, state.settings.samplingFps)
        assertFalse(state.settings.allowEvidenceUpload)
        assertTrue(state.settings.syncOverWifiOnly)
    }
}
