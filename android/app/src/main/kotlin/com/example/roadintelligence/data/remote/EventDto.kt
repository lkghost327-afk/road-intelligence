package com.example.roadintelligence.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GPSLocationDto(
    val lat: Double,
    val lon: Double,
    val accuracy: Float
)

@Serializable
data class EventMetadataDto(
    val bbox: List<Float>? = null,
    @SerialName("device_orientation") val deviceOrientation: String? = null,
    @SerialName("sensor_fusion_confidence") val sensorFusionConfidence: Float? = null,
    val severity: Float? = null
)

@Serializable
data class RoadEventCreateDto(
    @SerialName("event_id") val eventId: String? = null,
    @SerialName("client_event_id") val clientEventId: String? = null,
    val source: String = "mobile",
    val type: String,
    val confidence: Float,
    val gps: GPSLocationDto,
    val bearing: Float? = null,
    val timestamp: Long? = null,
    @SerialName("schema_version") val schemaVersion: String = "v1.0",
    val metadata: EventMetadataDto? = null
)

@Serializable
data class UploadRequestDto(
    @SerialName("event_type") val eventType: String,
    @SerialName("client_event_id") val clientEventId: String? = null,
    val gps: GPSLocationDto,
    val confidence: Float,
    val bearing: Float? = null,
    @SerialName("has_evidence") val hasEvidence: Boolean = true,
    @SerialName("content_type") val contentType: String = "image/jpeg"
)

@Serializable
data class UploadResponseDto(
    @SerialName("event_id") val eventId: String,
    @SerialName("upload_url") val uploadUrl: String? = null,
    @SerialName("object_key") val objectKey: String? = null,
    val status: String = "PENDING_UPLOAD",
    @SerialName("expires_in_seconds") val expiresInSeconds: Int = 300
)

@Serializable
data class FinaliseResponseDto(
    @SerialName("event_id") val eventId: String,
    val status: String = "queued",
    val message: String = "Event accepted for processing"
)

@Serializable
data class RoadEventResponseDto(
    @SerialName("event_id") val eventId: String,
    @SerialName("client_event_id") val clientEventId: String? = null,
    @SerialName("event_type") val eventType: String,
    val confidence: Float,
    val lat: Double,
    val lon: Double,
    @SerialName("gps_accuracy_m") val gpsAccuracyM: Float,
    val status: String
)

@Serializable
data class DeviceRegisterDto(
    @SerialName("device_id") val deviceId: String? = null,
    val platform: String = "android",
    val model: String? = null,
    @SerialName("os_version") val osVersion: String? = null
)

@Serializable
data class DeviceRegisterResponseDto(
    @SerialName("device_id") val deviceId: String,
    @SerialName("user_id") val userId: String,
    val platform: String,
    val model: String? = null,
    @SerialName("os_version") val osVersion: String? = null,
    @SerialName("created_at") val createdAt: String,
    val status: String = "registered"
)

@Serializable
data class HazardNearbyDto(
    @SerialName("hazard_id") val hazardId: String,
    val type: String,
    val lat: Double,
    val lon: Double,
    val status: String,
    @SerialName("report_count") val reportCount: Int = 1,
    @SerialName("average_confidence") val averageConfidence: Float = 0.0f,
    @SerialName("risk_score") val riskScore: Int? = null,
    @SerialName("risk_category") val riskCategory: String? = null
)

@Serializable
data class AheadHazardDto(
    @SerialName("event_id") val eventId: String,
    @SerialName("hazard_id") val hazardId: String? = null,
    val type: String,
    val latitude: Double,
    val longitude: Double,
    val severity: Float = 0.5f,
    val confidence: Float = 0.85f,
    @SerialName("distance_ahead_m") val distanceAheadM: Float,
    @SerialName("lateral_offset_m") val lateralOffsetM: Float = 0.0f,
    @SerialName("estimated_time_to_reach_s") val estimatedTimeToReachS: Float? = null,
    @SerialName("last_reported_at") val lastReportedAt: String = "",
    @SerialName("verification_status") val verificationStatus: String = "VERIFIED",
    val source: String = "CAMERA_AI",
    @SerialName("uncertainty_radius_m") val uncertaintyRadiusM: Float = 5.0f,
    @SerialName("is_diagnostic") val isDiagnostic: Boolean = false,
    @SerialName("is_simulated") val isSimulated: Boolean = false,
    @SerialName("alert_title") val alertTitle: String,
    @SerialName("alert_message") val alertMessage: String
)

@Serializable
data class AheadHazardsResponseDto(
    val timestamp: String = "",
    @SerialName("heading_deg") val headingDeg: Float = 0.0f,
    @SerialName("speed_mps") val speedMps: Float = 0.0f,
    @SerialName("lookahead_meters") val lookaheadMeters: Float = 1000.0f,
    val disclaimer: String = "",
    @SerialName("hazards_ahead") val hazardsAhead: List<AheadHazardDto> = emptyList(),
    val count: Int = 0
)
