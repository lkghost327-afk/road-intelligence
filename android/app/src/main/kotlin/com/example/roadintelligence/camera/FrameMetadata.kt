package com.example.roadintelligence.camera

data class FrameMetadata(
    val frameSequence: Long,
    val timestampMonotonicNs: Long,
    val timestampUtcMs: Long,
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
    val format: Int
)

data class DetectionBoundingBox(
    val xMin: Float,
    val yMin: Float,
    val xMax: Float,
    val yMax: Float
)

data class HazardDetection(
    val hazardType: String,
    val confidence: Double,
    val estimatedSeverity: Double,
    val boundingBox: DetectionBoundingBox? = null,
    val frameMetadata: FrameMetadata,
    val estimatedDistanceM: Float? = null,
    val confirmationProgress: Float = 1.0f,
    val isConfirmed: Boolean = false
)

sealed interface InferenceResult {
    data class Success(
        val detections: List<HazardDetection>,
        val inferenceTimeMs: Long,
        val frameMetadata: FrameMetadata
    ) : InferenceResult

    data class Error(
        val message: String,
        val throwable: Throwable? = null
    ) : InferenceResult
}
