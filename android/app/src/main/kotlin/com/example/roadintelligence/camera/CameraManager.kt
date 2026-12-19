package com.example.roadintelligence.camera

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.util.Size
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

sealed interface CameraLifecycleStatus {
    object Uninitialized : CameraLifecycleStatus
    object Initializing : CameraLifecycleStatus
    object Bound : CameraLifecycleStatus
    data class Error(val message: String, val cause: Throwable? = null) : CameraLifecycleStatus
}

class CameraManager(
    private val context: Context,
    val frameSampler: FrameSampler = FrameSampler(initialTargetFps = 2),
    val inferenceEngine: HazardInferenceEngine = NanoDetHazardInferenceEngine(context),
    val temporalTracker: TemporalHazardTracker = TemporalHazardTracker()
) {
    companion object {
        private const val TAG = "CameraManager"
    }

    private val cameraScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var previewUseCase: Preview? = null
    private var imageAnalysisUseCase: ImageAnalysis? = null

    private val _status = MutableStateFlow<CameraLifecycleStatus>(CameraLifecycleStatus.Uninitialized)
    val status: StateFlow<CameraLifecycleStatus> = _status.asStateFlow()

    private val frameSequenceCounter = AtomicLong(0L)

    // Calculated epoch offset for nanosecond timestamp alignment
    private val bootEpochMs = System.currentTimeMillis() - SystemClock.elapsedRealtime()

    fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        onDetectionsReceived: (List<HazardDetection>) -> Unit = {},
        onConfirmedHazard: (HazardDetection) -> Unit = {}
    ) {
        _status.value = CameraLifecycleStatus.Initializing

        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            try {
                val provider = cameraProviderFuture.get()
                cameraProvider = provider

                // Unbind previous bindings before re-binding
                provider.unbindAll()

                val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                // 1. Preview use case
                val preview = Preview.Builder()
                    .build()
                    .also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                previewUseCase = preview

                // 2. ImageAnalysis use case with KEEP_ONLY_LATEST
                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(1280, 720),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .setResolutionSelector(resolutionSelector)
                    .build()

                imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                    processImageProxy(imageProxy, onDetectionsReceived, onConfirmedHazard)
                }
                imageAnalysisUseCase = imageAnalysis

                // 3. Bind to Android Lifecycle
                camera = provider.bindToLifecycle(
                    lifecycleOwner,
                    cameraSelector,
                    preview,
                    imageAnalysis
                )

                _status.value = CameraLifecycleStatus.Bound
                Log.i(TAG, "CameraX bound successfully to rear camera.")

            } catch (exc: Exception) {
                Log.e(TAG, "Use case binding failed", exc)
                _status.value = CameraLifecycleStatus.Error("Failed to bind CameraX: ${exc.message}", exc)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun processImageProxy(
        imageProxy: ImageProxy,
        onDetectionsReceived: (List<HazardDetection>) -> Unit,
        onConfirmedHazard: (HazardDetection) -> Unit
    ) {
        val timestampMonotonicNs = imageProxy.imageInfo.timestamp
        val sequence = frameSequenceCounter.incrementAndGet()

        if (!frameSampler.shouldSample(timestampMonotonicNs)) {
            // Drop immediately to free CameraX buffer
            imageProxy.close()
            return
        }

        // Frame is accepted by rate limiter
        val timestampUtcMs = bootEpochMs + (timestampMonotonicNs / 1_000_000L)
        val metadata = FrameMetadata(
            frameSequence = sequence,
            timestampMonotonicNs = timestampMonotonicNs,
            timestampUtcMs = timestampUtcMs,
            width = imageProxy.width,
            height = imageProxy.height,
            rotationDegrees = imageProxy.imageInfo.rotationDegrees,
            format = imageProxy.format
        )

        cameraScope.launch {
            try {
                when (val result = inferenceEngine.analyzeFrame(imageProxy, metadata)) {
                    is InferenceResult.Success -> {
                        // 1. Pass to temporal tracker for multi-frame confirmation & track smoothing
                        val confirmed = temporalTracker.processDetections(
                            rawDetections = result.detections,
                            currentTimestampMs = metadata.timestampUtcMs
                        )
                        for (hazard in confirmed) {
                            onConfirmedHazard(hazard)
                        }

                        // 2. Deliver smoothed tracked candidates with confirmation progress to UI
                        val tracked = temporalTracker.getTrackedDetections()
                        onDetectionsReceived(if (tracked.isNotEmpty()) tracked else result.detections)
                    }
                    is InferenceResult.Error -> {
                        Log.w(TAG, "Inference error: ${result.message}")
                    }
                }
            } finally {
                // Must always close ImageProxy once analysis completes
                imageProxy.close()
            }
        }
    }

    fun unbindCamera() {
        try {
            cameraProvider?.unbindAll()
            _status.value = CameraLifecycleStatus.Uninitialized
            Log.i(TAG, "CameraX unbound.")
        } catch (e: Exception) {
            Log.e(TAG, "Error unbinding CameraX", e)
        }
    }

    fun shutdown() {
        unbindCamera()
        analysisExecutor.shutdown()
        inferenceEngine.close()
    }
}
