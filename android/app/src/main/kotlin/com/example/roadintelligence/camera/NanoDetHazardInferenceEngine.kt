package com.example.roadintelligence.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.util.Log
import androidx.camera.core.ImageProxy
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Collections
import kotlin.math.max
import kotlin.math.min

/**
 * Production NanoDet-Plus on-device road hazard perception engine.
 *
 * Runs ShuffleNetV2 1.0x + GhostPAN + GFL anchor-free object detection head
 * on live CameraX video frames via ONNX Runtime Mobile.
 *
 * License: Apache-2.0
 */
class NanoDetHazardInferenceEngine(
    private val context: Context,
    override val modelName: String = "NanoDet-Plus-M320-RoadHazards",
    private val modelAssetPath: String = "models/nanodet_plus_m320_road_hazards.onnx",
    private val labelsAssetPath: String = "models/hazard_labels.txt",
    private val confThreshold: Float = 0.35f,
    private val iouThreshold: Float = 0.45f,
    private val inputSize: Int = 320
) : HazardInferenceEngine {

    companion object {
        private const val TAG = "NanoDetInference"
        private val IMAGE_MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
        private val IMAGE_STD = floatArrayOf(0.229f, 0.224f, 0.225f)
    }

    private var ortEnv: OrtEnvironment? = null
    private var ortSession: OrtSession? = null
    private var labels: List<String> = emptyList()

    override var isModelLoaded: Boolean = false
        private set

    init {
        loadModel()
    }

    private fun loadModel() {
        try {
            val env = OrtEnvironment.getEnvironment()
            ortEnv = env

            // Load labels
            labels = try {
                context.assets.open(labelsAssetPath).bufferedReader().readLines().filter { it.isNotBlank() }
            } catch (e: Exception) {
                listOf("POTHOLE", "SPEED_BREAKER", "LONGITUDINAL_CRACK", "TRANSVERSE_CRACK", "ALLIGATOR_CRACK")
            }

            // Read model bytes from assets
            val modelBytes = context.assets.open(modelAssetPath).use { it.readBytes() }

            val sessionOptions = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }

            ortSession = env.createSession(modelBytes, sessionOptions)
            isModelLoaded = true
            Log.i(TAG, "NanoDet-Plus ONNX model loaded successfully (${modelBytes.size / 1024} KB).")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize ONNX Runtime session", e)
            isModelLoaded = false
        }
    }

    override suspend fun analyzeFrame(
        imageProxy: ImageProxy,
        metadata: FrameMetadata
    ): InferenceResult = withContext(Dispatchers.Default) {
        val startTime = System.currentTimeMillis()

        val session = ortSession
        val env = ortEnv
        if (session == null || env == null || !isModelLoaded) {
            return@withContext InferenceResult.Error("ONNX session not initialized")
        }

        try {
            // 1. Convert ImageProxy to Bitmap using CameraX utility
            val origBitmap = imageProxy.toBitmap()

            // 2. Rotate to upright portrait if necessary
            val rotationDegrees = metadata.rotationDegrees
            val rotatedBitmap = if (rotationDegrees != 0) {
                val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
                Bitmap.createBitmap(origBitmap, 0, 0, origBitmap.width, origBitmap.height, matrix, true)
            } else {
                origBitmap
            }

            val origW = rotatedBitmap.width.toFloat()
            val origH = rotatedBitmap.height.toFloat()

            // 3. Letterbox resize into inputSize x inputSize with aspect ratio preservation
            val scale = min(inputSize / origW, inputSize / origH)
            val scaledW = (origW * scale).toInt()
            val scaledH = (origH * scale).toInt()
            val padX = (inputSize - scaledW) / 2f
            val padY = (inputSize - scaledH) / 2f

            val letterboxBitmap = Bitmap.createBitmap(inputSize, inputSize, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(letterboxBitmap)
            canvas.drawColor(android.graphics.Color.rgb(114, 114, 114))

            val scaledBitmap = Bitmap.createScaledBitmap(rotatedBitmap, scaledW, scaledH, true)
            canvas.drawBitmap(scaledBitmap, padX, padY, Paint(Paint.FILTER_BITMAP_FLAG))

            // 4. Extract normalized RGB planar FloatBuffer [1, 3, 320, 320]
            val pixels = IntArray(inputSize * inputSize)
            letterboxBitmap.getPixels(pixels, 0, inputSize, 0, 0, inputSize, inputSize)

            val floatBuffer = ByteBuffer.allocateDirect(1 * 3 * inputSize * inputSize * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()

            val planeSize = inputSize * inputSize
            // Write R plane
            for (p in pixels) {
                val r = ((p shr 16) and 0xFF) / 255.0f
                floatBuffer.put((r - IMAGE_MEAN[0]) / IMAGE_STD[0])
            }
            // Write G plane
            for (p in pixels) {
                val g = ((p shr 8) and 0xFF) / 255.0f
                floatBuffer.put((g - IMAGE_MEAN[1]) / IMAGE_STD[1])
            }
            // Write B plane
            for (p in pixels) {
                val b = (p and 0xFF) / 255.0f
                floatBuffer.put((b - IMAGE_MEAN[2]) / IMAGE_STD[2])
            }
            floatBuffer.rewind()

            // 5. Run ONNX Model Inference
            val shape = longArrayOf(1, 3, inputSize.toLong(), inputSize.toLong())
            val inputTensor = OnnxTensor.createTensor(env, floatBuffer, shape)

            val rawOutputs = inputTensor.use { tensor ->
                session.run(Collections.singletonMap("input", tensor))
            }

            val inferenceElapsed = System.currentTimeMillis() - startTime

            // Output tensor: [1, 2100, 9] (x1, y1, x2, y2, c0, c1, c2, c3, c4)
            @Suppress("UNCHECKED_CAST")
            val outputTensor = rawOutputs[0].value as Array<Array<FloatArray>>
            val predictions = outputTensor[0] // 2100 rows, each with 9 floats

            // 6. Filter by confidence threshold and un-letterbox coordinates
            val candidateDetections = mutableListOf<RawDetection>()
            val numClasses = labels.size

            for (row in predictions) {
                val x1 = row[0]
                val y1 = row[1]
                val x2 = row[2]
                val y2 = row[3]

                var maxScore = 0.0f
                var bestClass = -1
                for (c in 0 until min(numClasses, row.size - 4)) {
                    val score = row[4 + c]
                    if (score > maxScore) {
                        maxScore = score
                        bestClass = c
                    }
                }

                if (maxScore >= confThreshold && bestClass >= 0) {
                    // Map from 320x320 letterbox back to original image coordinates (0.0 .. 1.0 normalized)
                    val unpadX1 = max(0.0f, (x1 - padX) / scale)
                    val unpadY1 = max(0.0f, (y1 - padY) / scale)
                    val unpadX2 = min(origW, (x2 - padX) / scale)
                    val unpadY2 = min(origH, (y2 - padY) / scale)

                    if (unpadX2 > unpadX1 && unpadY2 > unpadY1) {
                        val normXMin = unpadX1 / origW
                        val normYMin = unpadY1 / origH
                        val normXMax = unpadX2 / origW
                        val normYMax = unpadY2 / origH

                        candidateDetections.add(
                            RawDetection(
                                classId = bestClass,
                                className = labels.getOrElse(bestClass) { "POTHOLE" },
                                score = maxScore,
                                xMin = normXMin,
                                yMin = normYMin,
                                xMax = normXMax,
                                yMax = normYMax
                            )
                        )
                    }
                }
            }

            // 7. Apply Non-Maximum Suppression (NMS)
            val nmsDetections = applyNms(candidateDetections, iouThreshold)

            // 8. Convert to HazardDetection with ADAS perspective ground-plane distance estimation
            val detections = nmsDetections.map { raw ->
                val boxArea = (raw.xMax - raw.xMin) * (raw.yMax - raw.yMin)
                val severity = min(1.0, (boxArea * 3.0 + raw.score * 0.5))

                // Road-plane distance estimation:
                // Objects at horizon (y ≈ 0.45) are ~35m away, objects at lower frame boundary are ~2.5m away
                val horizonY = 0.45f
                val clampedY = raw.yMax.coerceIn(horizonY + 0.05f, 1.0f)
                val estimatedDistM = (1.8f / (clampedY - horizonY) + 1.2f).coerceIn(1.5f, 40.0f)

                HazardDetection(
                    hazardType = raw.className,
                    confidence = raw.score.toDouble(),
                    estimatedSeverity = severity,
                    boundingBox = DetectionBoundingBox(
                        xMin = raw.xMin,
                        yMin = raw.yMin,
                        xMax = raw.xMax,
                        yMax = raw.yMax
                    ),
                    frameMetadata = metadata,
                    estimatedDistanceM = estimatedDistM
                )
            }

            rawOutputs.close()

            InferenceResult.Success(
                detections = detections,
                inferenceTimeMs = inferenceElapsed,
                frameMetadata = metadata
            )
        } catch (e: Exception) {
            Log.e(TAG, "Inference execution error", e)
            InferenceResult.Error("Inference failed: ${e.message}", e)
        }
    }

    private data class RawDetection(
        val classId: Int,
        val className: String,
        val score: Float,
        val xMin: Float,
        val yMin: Float,
        val xMax: Float,
        val yMax: Float
    )

    private fun applyNms(detections: List<RawDetection>, iouThresh: Float): List<RawDetection> {
        val result = mutableListOf<RawDetection>()
        val byClass = detections.groupBy { it.classId }

        for ((_, classDetections) in byClass) {
            val sorted = classDetections.sortedByDescending { it.score }.toMutableList()
            while (sorted.isNotEmpty()) {
                val best = sorted.removeAt(0)
                result.add(best)
                sorted.removeAll { other ->
                    computeIoU(best, other) > iouThresh
                }
            }
        }
        return result
    }

    private fun computeIoU(b1: RawDetection, b2: RawDetection): Float {
        val interX1 = max(b1.xMin, b2.xMin)
        val interY1 = max(b1.yMin, b2.yMin)
        val interX2 = min(b1.xMax, b2.xMax)
        val interY2 = min(b1.yMax, b2.yMax)

        val interW = max(0.0f, interX2 - interX1)
        val interH = max(0.0f, interY2 - interY1)
        val interArea = interW * interH

        val b1Area = (b1.xMax - b1.xMin) * (b1.yMax - b1.yMin)
        val b2Area = (b2.xMax - b2.xMin) * (b2.yMax - b2.yMin)
        val unionArea = b1Area + b2Area - interArea

        return if (unionArea <= 0f) 0f else interArea / unionArea
    }

    override fun close() {
        try {
            ortSession?.close()
            ortSession = null
            ortEnv?.close()
            ortEnv = null
            isModelLoaded = false
            Log.i(TAG, "NanoDet inference resources released.")
        } catch (e: Exception) {
            Log.e(TAG, "Error closing ONNX session", e)
        }
    }
}
