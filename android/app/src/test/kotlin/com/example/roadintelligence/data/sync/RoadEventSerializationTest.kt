package com.example.roadintelligence.data.sync

import com.example.roadintelligence.data.remote.EventMetadataDto
import com.example.roadintelligence.data.remote.GPSLocationDto
import com.example.roadintelligence.data.remote.RoadEventCreateDto
import com.example.roadintelligence.data.remote.UploadRequestDto
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoadEventSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun serializeRoadEventCreateDto_matchesBackendPydanticSchema() {
        val payload = RoadEventCreateDto(
            clientEventId = "123e4567-e89b-12d3-a456-426614174000",
            source = "mobile",
            type = "pothole",
            confidence = 0.95f,
            gps = GPSLocationDto(
                lat = 12.9716,
                lon = 77.5946,
                accuracy = 3.5f
            ),
            bearing = 180.5f,
            timestamp = 1700000000000L,
            schemaVersion = "v1.0",
            metadata = EventMetadataDto(
                severity = 0.85f,
                sensorFusionConfidence = 0.90f
            )
        )

        val encoded = json.encodeToString(payload)

        // Verify JSON fields expected by backend RoadEventCreate schema
        assertTrue(encoded.contains("\"client_event_id\":\"123e4567-e89b-12d3-a456-426614174000\""))
        assertTrue(encoded.contains("\"source\":\"mobile\""))
        assertTrue(encoded.contains("\"type\":\"pothole\""))
        assertTrue(encoded.contains("\"schema_version\":\"v1.0\""))
        assertTrue(encoded.contains("\"lat\":12.9716"))
        assertTrue(encoded.contains("\"lon\":77.5946"))
        assertTrue(encoded.contains("\"accuracy\":3.5"))
        assertTrue(encoded.contains("\"severity\":0.85"))
        assertTrue(encoded.contains("\"sensor_fusion_confidence\":0.9"))
    }

    @Test
    fun serializeUploadRequestDto_matchesDeliverable5Step1Schema() {
        val payload = UploadRequestDto(
            eventType = "debris",
            clientEventId = "client-ev-99",
            gps = GPSLocationDto(lat = 37.7749, lon = -122.4194, accuracy = 4.0f),
            confidence = 0.80f,
            bearing = 90.0f,
            hasEvidence = true,
            contentType = "image/jpeg"
        )

        val encoded = json.encodeToString(payload)

        assertTrue(encoded.contains("\"event_type\":\"debris\""))
        assertTrue(encoded.contains("\"client_event_id\":\"client-ev-99\""))
        assertTrue(encoded.contains("\"has_evidence\":true"))
        assertTrue(encoded.contains("\"content_type\":\"image/jpeg\""))
    }
}
