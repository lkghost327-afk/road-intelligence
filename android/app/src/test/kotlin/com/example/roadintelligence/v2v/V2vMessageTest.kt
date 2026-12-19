package com.example.roadintelligence.v2v

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class V2vMessageTest {

    @Test
    fun testSerializationDeserialization_canonicalMessage() {
        val original = V2vMessage(
            protocolVersion = 1,
            messageId = UUID.randomUUID().toString(),
            senderDeviceId = "BUILDX-TEST01",
            eventId = UUID.randomUUID().toString(),
            eventType = "POTHOLE",
            latitude = 12.902231,
            longitude = 80.230742,
            gpsAccuracyM = 3.5f,
            speedMps = 11.2f,
            courseOverGroundDeg = 185.0f,
            deviceHeadingDeg = 190.5f,
            severity = 0.85,
            confidence = 0.92,
            createdAtUtc = 1_700_000_000_000L,
            expiresAtUtc = 1_700_000_030_000L,
            sequenceNumber = 42L,
            messageType = V2vMessageType.HAZARD_ALERT.name,
            acknowledgementReference = null
        )

        val json = original.toJson()
        assertTrue(json.contains("POTHOLE"))
        assertTrue(json.contains("BUILDX-TEST01"))

        val deserialized = V2vMessage.fromJson(json)
        assertEquals(original, deserialized)
        assertTrue(deserialized.validate().isSuccess)
    }

    @Test
    fun testCourseOverGroundAndDeviceHeadingSeparation_nullableSupport() {
        // When vehicle is stationary, courseOverGround is null, but deviceHeading is calibrated
        val stationaryMsg = V2vMessage(
            senderDeviceId = "NODE-A",
            eventType = "DEBRIS",
            latitude = 12.9022,
            longitude = 80.2307,
            gpsAccuracyM = 4.0f,
            speedMps = 0.0f,
            courseOverGroundDeg = null, // Must remain null, NOT defaulted to 0.0°
            deviceHeadingDeg = 270.0f,
            severity = 0.7,
            confidence = 0.85
        )

        assertNull("Course over ground must be null when stationary", stationaryMsg.courseOverGroundDeg)
        assertEquals(270.0f, stationaryMsg.deviceHeadingDeg!!, 0.001f)
        assertNotEquals(stationaryMsg.courseOverGroundDeg, stationaryMsg.deviceHeadingDeg)

        val json = stationaryMsg.toJson()
        val deserialized = V2vMessage.fromJson(json)
        assertNull(deserialized.courseOverGroundDeg)
        assertEquals(270.0f, deserialized.deviceHeadingDeg!!, 0.001f)
    }

    @Test
    fun testValidation_rejectsInvalidCoordinates() {
        val invalidLat = V2vMessage(
            senderDeviceId = "NODE-A",
            eventType = "POTHOLE",
            latitude = 95.0, // Invalid latitude > 90
            longitude = 80.0,
            gpsAccuracyM = 5.0f,
            speedMps = 10.0f,
            severity = 0.5,
            confidence = 0.5
        )
        assertFalse(invalidLat.validate().isSuccess)

        val invalidLon = V2vMessage(
            senderDeviceId = "NODE-A",
            eventType = "POTHOLE",
            latitude = 12.0,
            longitude = -190.0, // Invalid longitude < -180
            gpsAccuracyM = 5.0f,
            speedMps = 10.0f,
            severity = 0.5,
            confidence = 0.5
        )
        assertFalse(invalidLon.validate().isSuccess)
    }

    @Test
    fun testValidation_rejectsInvalidAngles() {
        val invalidCog = V2vMessage(
            senderDeviceId = "NODE-A",
            eventType = "POTHOLE",
            latitude = 12.0,
            longitude = 80.0,
            gpsAccuracyM = 5.0f,
            speedMps = 10.0f,
            courseOverGroundDeg = 360.5f, // Invalid: must be [0, 360)
            severity = 0.5,
            confidence = 0.5
        )
        assertFalse(invalidCog.validate().isSuccess)

        val invalidHeading = V2vMessage(
            senderDeviceId = "NODE-A",
            eventType = "POTHOLE",
            latitude = 12.0,
            longitude = 80.0,
            gpsAccuracyM = 5.0f,
            speedMps = 10.0f,
            deviceHeadingDeg = -5.0f, // Invalid: negative angle
            severity = 0.5,
            confidence = 0.5
        )
        assertFalse(invalidHeading.validate().isSuccess)
    }

    @Test
    fun testValidation_rejectsInvalidSeverityOrConfidence() {
        val invalidSeverity = V2vMessage(
            senderDeviceId = "NODE-A",
            eventType = "POTHOLE",
            latitude = 12.0,
            longitude = 80.0,
            gpsAccuracyM = 5.0f,
            speedMps = 10.0f,
            severity = 1.5, // > 1.0
            confidence = 0.5
        )
        assertFalse(invalidSeverity.validate().isSuccess)
    }

    @Test
    fun testExpiryAndFreshness() {
        val now = 1_700_000_000_000L
        val expiredMsg = V2vMessage(
            senderDeviceId = "NODE-A",
            eventType = "POTHOLE",
            latitude = 12.0,
            longitude = 80.0,
            gpsAccuracyM = 5.0f,
            speedMps = 10.0f,
            severity = 0.5,
            confidence = 0.5,
            createdAtUtc = now - 60_000L,
            expiresAtUtc = now - 10_000L // Expired 10 seconds ago
        )
        assertTrue(expiredMsg.isExpired(now))
        assertFalse(expiredMsg.isFresh(now))

        val activeMsg = V2vMessage(
            senderDeviceId = "NODE-A",
            eventType = "POTHOLE",
            latitude = 12.0,
            longitude = 80.0,
            gpsAccuracyM = 5.0f,
            speedMps = 10.0f,
            severity = 0.5,
            confidence = 0.5,
            createdAtUtc = now,
            expiresAtUtc = now + 30_000L
        )
        assertFalse(activeMsg.isExpired(now))
        assertTrue(activeMsg.isFresh(now))
    }

    @Test
    fun testAckCreationAndMatching() {
        val alert = V2vMessage(
            senderDeviceId = "NODE-A",
            eventType = "COLLISION_RISK",
            latitude = 12.0,
            longitude = 80.0,
            gpsAccuracyM = 3.0f,
            speedMps = 15.0f,
            severity = 0.95,
            confidence = 0.98,
            messageType = V2vMessageType.HAZARD_ALERT.name
        )

        val ack = V2vMessage.createAck(alert, responderDeviceId = "NODE-B")
        assertEquals(V2vMessageType.ACK.name, ack.messageType)
        assertEquals("NODE-B", ack.senderDeviceId)
        assertEquals(alert.messageId, ack.acknowledgementReference)
        assertEquals(alert.eventId, ack.eventId)
        assertTrue(ack.validate().isSuccess)
    }
}
