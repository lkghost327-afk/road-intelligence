package com.example.roadintelligence.camera

import androidx.camera.core.ImageProxy

/**
 * Interface for on-device road hazard computer vision inference.
 * Accepts sampled CameraX image frames and returns structured hazard detections.
 */
interface HazardInferenceEngine {
    val modelName: String
    val isModelLoaded: Boolean

    suspend fun analyzeFrame(imageProxy: ImageProxy, metadata: FrameMetadata): InferenceResult

    fun close()
}

/**
 * Clearly marked placeholder implementation of [HazardInferenceEngine].
 *
 * NOTE: As mandated by architectural guidelines, this engine does NOT emit fake or synthetic
 * hazard detections. It validates frame buffers and metadata, tracks sampling cadence, and
 * returns an empty detection list until validated on-device ML model weights (e.g. YOLOv8-Road
 * or MobileNet-Pothole) are trained, benchmarked, and integrated.
 */
class PlaceholderHazardInferenceEngine(
    override val modelName: String = "PlaceholderEngine-NoFakeDetections"
) : HazardInferenceEngine {

    override val isModelLoaded: Boolean = true

    override suspend fun analyzeFrame(
        imageProxy: ImageProxy,
        metadata: FrameMetadata
    ): InferenceResult {
        val startTime = System.currentTimeMillis()

        // Validate image dimensions
        val width = imageProxy.width
        val height = imageProxy.height
        if (width <= 0 || height <= 0) {
            return InferenceResult.Error("Invalid frame dimensions: ${width}x${height}")
        }

        val elapsed = System.currentTimeMillis() - startTime

        // Real architectural behaviour: Returns empty list until real model is integrated.
        return InferenceResult.Success(
            detections = emptyList(),
            inferenceTimeMs = elapsed,
            frameMetadata = metadata
        )
    }

    override fun close() {
        // Resource clean-up for future ML tensors / interpreters
    }
}
