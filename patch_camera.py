# 1. Patch TemporalHazardTracker.kt
path_tracker = r'C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\camera\TemporalHazardTracker.kt'
with open(path_tracker, 'r', encoding='utf-8') as f:
    text_tracker = f.read()

text_tracker = text_tracker.replace('private val windowDurationMs: Long = 1500L', 'private val windowDurationMs: Long = 4000L')
with open(path_tracker, 'w', encoding='utf-8') as f:
    f.write(text_tracker)
print("Updated TemporalHazardTracker.kt windowDurationMs to 4000L")

# 2. Patch CameraScreen.kt
path_cam = r'C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\camera\CameraScreen.kt'
with open(path_cam, 'r', encoding='utf-8') as f:
    text_cam = f.read()

# Add imports
if 'import android.os.SystemClock' not in text_cam:
    text_cam = text_cam.replace('import androidx.compose.foundation.Canvas', 'import android.os.SystemClock\nimport androidx.compose.foundation.Canvas\nimport androidx.compose.material3.Button\nimport androidx.compose.material3.ButtonDefaults')

# Add onToggleMonitoring parameter
old_signature = """fun CameraScreen(
    sessionState: SessionState,
    cameraStatus: CameraStatus,
    targetFps: Int,
    hasCameraPermission: Boolean,
    cameraManager: CameraManager? = null,
    onConfirmedHazard: (HazardDetection) -> Unit = {},
    onRequestCameraPermission: () -> Unit,
    modifier: Modifier = Modifier
) {"""

new_signature = """fun CameraScreen(
    sessionState: SessionState,
    cameraStatus: CameraStatus,
    targetFps: Int,
    hasCameraPermission: Boolean,
    cameraManager: CameraManager? = null,
    onConfirmedHazard: (HazardDetection) -> Unit = {},
    onRequestCameraPermission: () -> Unit,
    onToggleMonitoring: () -> Unit = {},
    modifier: Modifier = Modifier
) {"""

text_cam = text_cam.replace(old_signature, new_signature)

# Latch detection display
old_preview_call = """                        CameraPreviewView(
                            cameraManager = cameraManager,
                            onDetectionsReceived = { detections ->
                                activeDetections = detections
                            },
                            onConfirmedHazard = onConfirmedHazard,
                            modifier = Modifier.fillMaxSize()
                        )"""

new_preview_call = """                        CameraPreviewView(
                            cameraManager = cameraManager,
                            onDetectionsReceived = { detections ->
                                if (detections.isNotEmpty()) {
                                    activeDetections = detections
                                    lastDetectionTimestampMs = SystemClock.elapsedRealtime()
                                } else {
                                    // Latch active hazard display for 3500ms so detection boxes don't disappear prematurely
                                    if (SystemClock.elapsedRealtime() - lastDetectionTimestampMs > 3500L) {
                                        activeDetections = emptyList()
                                    }
                                }
                            },
                            onConfirmedHazard = onConfirmedHazard,
                            modifier = Modifier.fillMaxSize()
                        )"""

text_cam = text_cam.replace(
    'var activeDetections by remember { mutableStateOf<List<HazardDetection>>(emptyList()) }',
    'var activeDetections by remember { mutableStateOf<List<HazardDetection>>(emptyList()) }\n    var lastDetectionTimestampMs by remember { mutableStateOf(0L) }'
)
text_cam = text_cam.replace(old_preview_call, new_preview_call)

# Add Start/Stop Monitoring toggle button in HUD
old_reticle_col = """                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "NanoDet-Plus M320 • ONNX Runtime Mobile",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = Color(0xFFE2E8F0)
                    )
                }"""

new_reticle_col = """                    Spacer(modifier = Modifier.height(12.dp))

                    if (sessionState == SessionState.IDLE) {
                        Button(
                            onClick = onToggleMonitoring,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("▶ START LIVE AI MONITORING", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color.White)
                        }
                    } else {
                        Button(
                            onClick = onToggleMonitoring,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("⏹ STOP MONITORING", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color.White)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "NanoDet-Plus M320 • ONNX Runtime Mobile",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = Color(0xFFE2E8F0)
                    )
                }"""

text_cam = text_cam.replace(old_reticle_col, new_reticle_col)

with open(path_cam, 'w', encoding='utf-8') as f:
    f.write(text_cam)
print("Updated CameraScreen.kt with display latching and onToggleMonitoring button")

# 3. Patch MainScreen.kt to pass onToggleMonitoring
path_main = r'C:\BuildX\android\app\src\main\kotlin\com\example\roadintelligence\ui\main\MainScreen.kt'
with open(path_main, 'r', encoding='utf-8') as f:
    text_main = f.read()

old_cam_call = """                AutomotiveNavTab.CAMERA -> {
                    CameraScreen(
                        sessionState = uiState.sessionState,
                        cameraStatus = uiState.cameraStatus,
                        targetFps = uiState.settings.samplingFps,
                        hasCameraPermission = uiState.hasCameraPermission,
                        cameraManager = cameraManager,
                        onConfirmedHazard = { hazard ->
                            viewModel.recordCameraAiHazard(hazard)
                        },
                        onRequestCameraPermission = { permissionLauncher.launch(permissionsToRequest) }
                    )
                }"""

new_cam_call = """                AutomotiveNavTab.CAMERA -> {
                    CameraScreen(
                        sessionState = uiState.sessionState,
                        cameraStatus = uiState.cameraStatus,
                        targetFps = uiState.settings.samplingFps,
                        hasCameraPermission = uiState.hasCameraPermission,
                        cameraManager = cameraManager,
                        onConfirmedHazard = { hazard ->
                            viewModel.recordCameraAiHazard(hazard)
                        },
                        onRequestCameraPermission = { permissionLauncher.launch(permissionsToRequest) },
                        onToggleMonitoring = {
                            if (uiState.sessionState == com.example.roadintelligence.model.SessionState.ACTIVE) {
                                viewModel.stopMonitoring()
                            } else {
                                viewModel.startMonitoring()
                            }
                        }
                    )
                }"""

text_main = text_main.replace(old_cam_call, new_cam_call)
with open(path_main, 'w', encoding='utf-8') as f:
    f.write(text_main)
print("Updated MainScreen.kt with onToggleMonitoring call")
