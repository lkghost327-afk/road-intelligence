package com.example.roadintelligence.data.sync

import android.util.Log
import com.example.roadintelligence.data.local.RoadEventDao
import com.example.roadintelligence.data.local.RoadEventEntity
import com.example.roadintelligence.data.local.UploadStatus
import com.example.roadintelligence.data.remote.ApiClientFactory
import com.example.roadintelligence.data.remote.DeviceRegisterDto
import com.example.roadintelligence.data.remote.DeviceRegisterResponseDto
import com.example.roadintelligence.data.remote.EventMetadataDto
import com.example.roadintelligence.data.remote.GPSLocationDto
import com.example.roadintelligence.data.remote.HazardNearbyDto
import com.example.roadintelligence.data.remote.RoadEventCreateDto
import com.example.roadintelligence.data.remote.RoadSafetyApi
import com.example.roadintelligence.data.remote.UploadRequestDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File

data class SyncResult(
    val totalPending: Int,
    val successful: Int,
    val failed: Int
)

class RoadEventSyncManager(
    private val database: RoadEventDao,
    private val apiProvider: () -> RoadSafetyApi
) {
    companion object {
        private const val TAG = "RoadEventSyncManager"
    }

    suspend fun syncPendingEvents(): SyncResult = withContext(Dispatchers.IO) {
        val pendingEvents = database.getPendingEvents()
        if (pendingEvents.isEmpty()) {
            return@withContext SyncResult(0, 0, 0)
        }

        val api = apiProvider()
        var successCount = 0
        var failureCount = 0

        for (event in pendingEvents) {
            database.updateUploadStatus(event.clientEventId, UploadStatus.UPLOADING)

            val success = try {
                if (event.hasEvidence && event.evidenceS3Key != null) {
                    syncWithEvidence(api, event)
                } else {
                    syncDirectMetadata(api, event)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Network exception syncing event ${event.clientEventId}", e)
                database.incrementRetryCount(event.clientEventId, e.message)
                false
            }

            if (success) {
                successCount++
            } else {
                failureCount++
            }
        }

        SyncResult(pendingEvents.size, successCount, failureCount)
    }

    private fun normalizeEventType(rawType: String): String {
        return when (val t = rawType.trim().lowercase()) {
            "hard_braking", "braking" -> "near_miss_vehicle"
            "pothole_diagnostic", "pothole" -> "pothole"
            "speed_breaker", "speed_bump" -> "speed_hump"
            "longitudinal_crack", "transverse_crack", "alligator_crack", "crack" -> "crack"
            "near_miss" -> "near_miss_vehicle"
            else -> t
        }
    }

    private suspend fun syncDirectMetadata(api: RoadSafetyApi, event: RoadEventEntity): Boolean {
        val payload = RoadEventCreateDto(
            clientEventId = event.clientEventId,
            source = if (event.isDiagnostic) "diagnostic" else "mobile",
            type = normalizeEventType(event.eventType),
            confidence = event.confidence.toFloat(),
            gps = GPSLocationDto(
                lat = event.latitude,
                lon = event.longitude,
                accuracy = event.gpsAccuracyM
            ),
            bearing = event.bearing,
            timestamp = event.timestampUtcMs,
            metadata = EventMetadataDto(
                severity = event.severity.toFloat()
            )
        )

        val response = api.createEventDirect(payload)
        return when {
            response.isSuccessful -> {
                val serverId = response.body()?.eventId
                database.updateUploadStatus(event.clientEventId, UploadStatus.SENT, serverEventId = serverId)
                Log.i(TAG, "Event ${event.clientEventId} synced successfully (Server ID: $serverId).")
                true
            }
            response.code() == 409 -> {
                // Idempotent duplicate: Server already processed this client_event_id
                database.updateUploadStatus(event.clientEventId, UploadStatus.SENT)
                Log.i(TAG, "Event ${event.clientEventId} already recorded on backend (409 Conflict handled as success).")
                true
            }
            else -> {
                val errorMsg = "HTTP ${response.code()}: ${response.errorBody()?.string()}"
                database.incrementRetryCount(event.clientEventId, errorMsg)
                Log.w(TAG, "Direct event sync failed: $errorMsg")
                false
            }
        }
    }

    private suspend fun syncWithEvidence(api: RoadSafetyApi, event: RoadEventEntity): Boolean {
        // Step 1: Request upload URL
        val uploadReq = UploadRequestDto(
            eventType = normalizeEventType(event.eventType),
            clientEventId = event.clientEventId,
            gps = GPSLocationDto(
                lat = event.latitude,
                lon = event.longitude,
                accuracy = event.gpsAccuracyM
            ),
            confidence = event.confidence.toFloat(),
            bearing = event.bearing,
            hasEvidence = true,
            contentType = "image/jpeg"
        )

        val step1Resp = api.requestUpload(uploadReq)
        if (!step1Resp.isSuccessful || step1Resp.body() == null) {
            val errorMsg = "Upload-request failed: HTTP ${step1Resp.code()}"
            database.incrementRetryCount(event.clientEventId, errorMsg)
            return false
        }

        val uploadResp = step1Resp.body()!!
        val serverEventId = uploadResp.eventId
        val presignedUrl = uploadResp.uploadUrl

        // Step 2: Binary upload to MinIO if local file exists
        val localFile = File(event.evidenceS3Key ?: "")
        if (presignedUrl != null && localFile.exists()) {
            val requestBody = localFile.asRequestBody("image/jpeg".toMediaType())
            val putResp = api.uploadEvidenceBinary(presignedUrl, requestBody)
            if (!putResp.isSuccessful) {
                val errorMsg = "Binary PUT failed: HTTP ${putResp.code()}"
                database.incrementRetryCount(event.clientEventId, errorMsg)
                return false
            }
        }

        // Step 3: Finalise event registration
        val finalisePayload = RoadEventCreateDto(
            clientEventId = event.clientEventId,
            source = if (event.isDiagnostic) "diagnostic" else "mobile",
            type = normalizeEventType(event.eventType),
            confidence = event.confidence.toFloat(),
            gps = GPSLocationDto(
                lat = event.latitude,
                lon = event.longitude,
                accuracy = event.gpsAccuracyM
            ),
            bearing = event.bearing,
            timestamp = event.timestampUtcMs,
            metadata = EventMetadataDto(
                severity = event.severity.toFloat()
            )
        )

        val step3Resp = api.finaliseEvent(serverEventId, finalisePayload)
        return if (step3Resp.isSuccessful || step3Resp.code() == 200 || step3Resp.code() == 202) {
            database.updateUploadStatus(event.clientEventId, UploadStatus.SENT, serverEventId = serverEventId)
            Log.i(TAG, "Event ${event.clientEventId} finalized successfully (Server ID: $serverEventId).")
            true
        } else {
            val errorMsg = "Finalise failed: HTTP ${step3Resp.code()}"
            database.incrementRetryCount(event.clientEventId, errorMsg)
            false
        }
    }

    suspend fun registerDevice(model: String, osVersion: String): DeviceRegisterResponseDto? = withContext(Dispatchers.IO) {
        try {
            val api = apiProvider()
            val response = api.registerDevice(
                DeviceRegisterDto(
                    platform = "android",
                    model = model,
                    osVersion = osVersion
                )
            )
            if (response.isSuccessful) {
                val body = response.body()
                Log.i(TAG, "Device successfully registered with staging backend: ${body?.deviceId}")
                body
            } else {
                Log.e(TAG, "Device registration failed: ${response.code()} ${response.errorBody()?.string()}")
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception during device registration", e)
            null
        }
    }

    suspend fun fetchNearbyHazards(lat: Double, lon: Double, radiusM: Int = 1000): List<HazardNearbyDto> = withContext(Dispatchers.IO) {
        try {
            val api = apiProvider()
            val response = api.getNearbyHazards(lat = lat, lon = lon, radiusM = radiusM)
            if (response.isSuccessful) {
                response.body() ?: emptyList()
            } else {
                Log.e(TAG, "Failed to fetch nearby hazards: ${response.code()}")
                emptyList()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception fetching nearby hazards", e)
            emptyList()
        }
    }
}
