package com.example.roadintelligence.ui.camera

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.roadintelligence.camera.CameraManager
import com.example.roadintelligence.camera.CameraPreviewView
import com.example.roadintelligence.camera.HazardDetection
import com.example.roadintelligence.model.CameraStatus
import com.example.roadintelligence.model.SessionState
import com.example.roadintelligence.ui.components.PermissionBanner

@Composable
fun CameraScreen(
    sessionState: SessionState,
    cameraStatus: CameraStatus,
    targetFps: Int,
    hasCameraPermission: Boolean,
    cameraManager: CameraManager? = null,
    onConfirmedHazard: (HazardDetection) -> Unit = {},
    onRequestCameraPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeDetections by remember { mutableStateOf<List<HazardDetection>>(emptyList()) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (!hasCameraPermission) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                PermissionBanner(
                    hasCameraPermission = false,
                    hasLocationPermission = true,
                    onRequestPermissions = onRequestCameraPermission
                )
            }
        } else {
            // Viewfinder Surface Container
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                // If CameraManager is provided, render live CameraX preview
                if (cameraManager != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(16.dp))
                    ) {
                        CameraPreviewView(
                            cameraManager = cameraManager,
                            onDetectionsReceived = { detections ->
                                activeDetections = detections
                            },
                            onConfirmedHazard = onConfirmedHazard,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Real-time Bounding Box Overlays with ADAS Distance & Temporal Badges
                        if (activeDetections.isNotEmpty()) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val canvasW = size.width
                                val canvasH = size.height

                                for (detection in activeDetections) {
                                    val box = detection.boundingBox ?: continue
                                    val left = box.xMin * canvasW
                                    val top = box.yMin * canvasH
                                    val right = box.xMax * canvasW
                                    val bottom = box.yMax * canvasH
                                    val boxWidth = (right - left).coerceAtLeast(16f)
                                    val boxHeight = (bottom - top).coerceAtLeast(16f)

                                    val baseColor = when (detection.hazardType.uppercase()) {
                                        "POTHOLE" -> Color(0xFFEF4444)       // Red
                                        "SPEED_BREAKER" -> Color(0xFFF97316) // Orange
                                        else -> Color(0xFFEAB308)            // Yellow for cracks
                                    }

                                    val boxColor = if (detection.isConfirmed) baseColor else baseColor.copy(alpha = 0.70f)

                                    // Main Bounding Box
                                    drawRect(
                                        color = boxColor,
                                        topLeft = Offset(left, top),
                                        size = Size(boxWidth, boxHeight),
                                        style = Stroke(width = if (detection.isConfirmed) 3.5.dp.toPx() else 2.dp.toPx())
                                    )

                                    // Semi-transparent fill highlight
                                    drawRect(
                                        color = boxColor.copy(alpha = if (detection.isConfirmed) 0.18f else 0.08f),
                                        topLeft = Offset(left, top),
                                        size = Size(boxWidth, boxHeight)
                                    )

                                    // Corner brackets
                                    val cornerLen = (boxWidth.coerceAtMost(boxHeight) * 0.25f).coerceIn(12f, 28f)
                                    val strokeW = 4.dp.toPx()
                                    drawLine(color = baseColor, start = Offset(left, top), end = Offset(left + cornerLen, top), strokeWidth = strokeW)
                                    drawLine(color = baseColor, start = Offset(left, top), end = Offset(left, top + cornerLen), strokeWidth = strokeW)
                                    drawLine(color = baseColor, start = Offset(right, top), end = Offset(right - cornerLen, top), strokeWidth = strokeW)
                                    drawLine(color = baseColor, start = Offset(right, top), end = Offset(right, top + cornerLen), strokeWidth = strokeW)
                                    drawLine(color = baseColor, start = Offset(left, bottom), end = Offset(left + cornerLen, bottom), strokeWidth = strokeW)
                                    drawLine(color = baseColor, start = Offset(left, bottom), end = Offset(left, bottom - cornerLen), strokeWidth = strokeW)
                                    drawLine(color = baseColor, start = Offset(right, bottom), end = Offset(right - cornerLen, bottom), strokeWidth = strokeW)
                                    drawLine(color = baseColor, start = Offset(right, bottom), end = Offset(right, bottom - cornerLen), strokeWidth = strokeW)

                                    // Overlay Badge Text
                                    val distStr = detection.estimatedDistanceM?.let { " • ${"%.1f".format(it)}m" } ?: ""
                                    val statusStr = if (detection.isConfirmed) "CONFIRMED" else "CONFIRMING ${(detection.confirmationProgress * 100).toInt()}%"
                                    val badgeLabel = "${detection.hazardType} ${(detection.confidence * 100).toInt()}%$distStr [$statusStr]"

                                    val textPaint = android.graphics.Paint().apply {
                                        color = android.graphics.Color.WHITE
                                        textSize = 30f
                                        isFakeBoldText = true
                                        isAntiAlias = true
                                    }
                                    val bgPaint = android.graphics.Paint().apply {
                                        color = if (detection.isConfirmed) android.graphics.Color.parseColor("#E60F172A") else android.graphics.Color.parseColor("#CC1E293B")
                                        style = android.graphics.Paint.Style.FILL
                                    }
                                    val badgeBorderPaint = android.graphics.Paint().apply {
                                        color = if (detection.isConfirmed) android.graphics.Color.parseColor("#22C55E") else android.graphics.Color.parseColor("#EAB308")
                                        style = android.graphics.Paint.Style.STROKE
                                        strokeWidth = 2f
                                    }

                                    val textWidth = textPaint.measureText(badgeLabel)
                                    val textHeight = 36f
                                    val badgeLeft = left.coerceAtLeast(8f)
                                    val badgeTop = (top - textHeight - 10f).coerceAtLeast(8f)
                                    val badgeRight = badgeLeft + textWidth + 18f
                                    val badgeBottom = badgeTop + textHeight + 8f

                                    drawContext.canvas.nativeCanvas.drawRoundRect(
                                        badgeLeft, badgeTop, badgeRight, badgeBottom,
                                        10f, 10f, bgPaint
                                    )
                                    drawContext.canvas.nativeCanvas.drawRoundRect(
                                        badgeLeft, badgeTop, badgeRight, badgeBottom,
                                        10f, 10f, badgeBorderPaint
                                    )
                                    drawContext.canvas.nativeCanvas.drawText(
                                        badgeLabel, badgeLeft + 9f, badgeTop + textHeight - 2f, textPaint
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF0F172A))
                    )
                }

                // Vision HUD Overlay / Reticle
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(240.dp, 150.dp)
                            .border(
                                width = 2.dp,
                                color = if (sessionState == SessionState.ACTIVE) Color(0xFF22C55E) else Color(0xFF64748B),
                                shape = RoundedCornerShape(8.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (activeDetections.isNotEmpty()) {
                                "DETECTIONS: ${activeDetections.size} HAZARDS ACTIVE"
                            } else if (sessionState == SessionState.ACTIVE) {
                                "HAZARD DETECTION ROI ACTIVE"
                            } else {
                                "STANDBY (MONITORING IDLE)"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            ),
                            color = if (activeDetections.isNotEmpty()) Color(0xFFEF4444)
                                    else if (sessionState == SessionState.ACTIVE) Color(0xFF4ADE80)
                                    else Color(0xFF94A3B8)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "NanoDet-Plus M320 • ONNX Runtime Mobile",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = Color(0xFFE2E8F0)
                    )
                }

                // HUD Top Status Bar
                Card(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 16.dp)
                        .fillMaxWidth(0.92f),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xCC000000))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val dotColor = if (activeDetections.isNotEmpty()) Color(0xFFEF4444)
                                           else if (sessionState == SessionState.ACTIVE) Color(0xFF22C55E)
                                           else Color(0xFFEAB308)
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (activeDetections.isNotEmpty()) {
                                    val first = activeDetections.first()
                                    val dist = first.estimatedDistanceM?.let { " • ${"%.1f".format(it)}m" } ?: ""
                                    val status = if (first.isConfirmed) "CONFIRMED" else "${(first.confirmationProgress * 100).toInt()}%"
                                    "AI: ${first.hazardType} (${(first.confidence * 100).toInt()}%)$dist [$status]"
                                } else {
                                    "CAMERA: ${cameraStatus.name}"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                        }

                        Text(
                            text = "SAMPLE: $targetFps FPS",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = Color(0xFF94A3B8)
                        )
                    }
                }

                // HUD Bottom Notice
                Text(
                    text = "Automotive Notice: Mount device securely on windshield / dashboard",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = Color(0xFFCBD5E1),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                )
            }
        }
    }
}
