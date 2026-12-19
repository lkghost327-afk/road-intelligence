package com.example.roadintelligence.v2v

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.UUID

class V2vPacketFramerTest {

    private lateinit var framer: V2vPacketFramer

    @Before
    fun setUp() {
        framer = V2vPacketFramer(maxReassemblyTimeoutMs = 1_000L)
    }

    private fun createSampleMessage(): V2vMessage {
        return V2vMessage(
            messageId = UUID.randomUUID().toString(),
            senderDeviceId = "BUILDX-TEST-DEVICE",
            eventType = "POTHOLE",
            latitude = 12.902231,
            longitude = 80.230742,
            gpsAccuracyM = 4.2f,
            speedMps = 12.5f,
            courseOverGroundDeg = 180.0f,
            deviceHeadingDeg = 182.0f,
            severity = 0.85,
            confidence = 0.92,
            createdAtUtc = 1_700_000_000_000L,
            expiresAtUtc = 1_700_000_030_000L
        )
    }

    @Test
    fun testSingleChunkFramingAndReassembly_largeMtu() {
        val original = createSampleMessage()
        // With maxPacketSize larger than payload + header, fits in 1 chunk
        val packets = framer.frameMessage(original, maxPacketSize = 1000)
        assertEquals(1, packets.size)

        val reconstructed = framer.processIncomingPacket(packets[0])
        assertNotNull(reconstructed)
        assertEquals(original.messageId, reconstructed!!.messageId)
        assertEquals(original.eventType, reconstructed.eventType)
        assertEquals(original.latitude, reconstructed.latitude, 0.000001)
    }

    @Test
    fun testTwoChunkFramingAndReassembly_negotiatedAttMtu512() {
        val original = createSampleMessage()
        // With 512 MTU (maxPacketSize = 509), payload ~515 bytes splits into 2 chunks
        val packets = framer.frameMessage(original, maxPacketSize = 509)
        assertEquals(2, packets.size)

        val chunk1Result = framer.processIncomingPacket(packets[0])
        assertNull("First chunk alone should not yield reconstructed message", chunk1Result)

        val reconstructed = framer.processIncomingPacket(packets[1])
        assertNotNull("Reconstructed message must be available after second chunk", reconstructed)
        assertEquals(original.messageId, reconstructed!!.messageId)
        assertEquals(original.eventType, reconstructed.eventType)
    }

    @Test
    fun testMultiChunkFramingAndReassembly_defaultAttMtu() {
        val original = createSampleMessage()
        // Default BLE ATT MTU = 23 (maxPacketSize = 20 bytes).
        // Since header is 10 bytes, each packet holds 10 bytes of payload.
        val packets = framer.frameMessage(original, maxPacketSize = 20)
        assertTrue("Message should be fragmented across multiple packets", packets.size > 20)

        var reconstructed: V2vMessage? = null
        for (i in packets.indices) {
            reconstructed = framer.processIncomingPacket(packets[i])
            if (i < packets.size - 1) {
                assertNull("Reconstructed message must be null until all chunks arrive", reconstructed)
            }
        }

        assertNotNull("Reconstructed message must be available after last chunk", reconstructed)
        assertEquals(original.messageId, reconstructed!!.messageId)
        assertEquals(original.eventType, reconstructed.eventType)
        assertEquals(original.speedMps, reconstructed.speedMps, 0.001f)
    }

    @Test
    fun testCorruptPayload_crcMismatchRejection() {
        val original = createSampleMessage()
        val packets = framer.frameMessage(original, maxPacketSize = 100)
        assertTrue(packets.size >= 2)

        // Corrupt a byte in the payload of the first packet
        val corruptedFirst = packets[0].copyOf()
        corruptedFirst[corruptedFirst.size - 1] = (corruptedFirst[corruptedFirst.size - 1] + 1).toByte()

        framer.processIncomingPacket(corruptedFirst)
        for (i in 1 until packets.size) {
            val result = framer.processIncomingPacket(packets[i])
            // Because CRC16 will fail upon full assembly, result must be rejected as null
            if (i == packets.size - 1) {
                assertNull("Corrupted packet with CRC mismatch must be rejected", result)
            }
        }
    }

    @Test
    fun testReassemblyTimeout_evictsStaleSessions() {
        val original = createSampleMessage()
        val packets = framer.frameMessage(original, maxPacketSize = 20)

        // Feed first 2 chunks at t = 0
        framer.processIncomingPacket(packets[0], currentTimestampMs = 1_000L)
        framer.processIncomingPacket(packets[1], currentTimestampMs = 1_100L)

        // Time advances past timeout (1,000ms timeout -> t = 3,000L)
        // Feed remaining chunks
        var reconstructed: V2vMessage? = null
        for (i in 2 until packets.size) {
            reconstructed = framer.processIncomingPacket(packets[i], currentTimestampMs = 3_000L)
        }

        // Because initial chunks were evicted due to timeout, assembly fails
        assertNull("Reassembly past timeout window must be evicted and return null", reconstructed)
    }
}
