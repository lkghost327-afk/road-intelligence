package com.example.roadintelligence.v2v

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Handles fragmentation, framing, CRC16 verification, and reassembly
 * of V2V messages across negotiated BLE ATT MTU boundaries.
 */
class V2vPacketFramer(
    private val maxReassemblyTimeoutMs: Long = 3_000L
) {
    companion object {
        const val MAGIC_BYTE: Byte = 0x58 // 'X'
        const val HEADER_SIZE: Int = 10

        const val FLAG_START: Byte = 0x01
        const val FLAG_END: Byte = 0x02

        /**
         * Standard CRC-16-CCITT (polynomial 0x1021, initial value 0xFFFF).
         */
        fun calculateCrc16(data: ByteArray): Short {
            var crc = 0xFFFF
            for (b in data) {
                val byteVal = b.toInt() and 0xFF
                crc = crc xor (byteVal shl 8)
                for (i in 0 until 8) {
                    crc = if ((crc and 0x8000) != 0) {
                        (crc shl 1) xor 0x1021
                    } else {
                        crc shl 1
                    }
                    crc = crc and 0xFFFF
                }
            }
            return crc.toShort()
        }
    }

    private data class ReassemblySession(
        val messageHash: Short,
        val totalChunks: Int,
        val totalPayloadLen: Int,
        val expectedCrc16: Short,
        val receivedChunks: MutableMap<Int, ByteArray> = mutableMapOf(),
        val createdAtMs: Long = System.currentTimeMillis()
    )

    private val activeSessions = mutableMapOf<Short, ReassemblySession>()

    /**
     * Splits a V2V message into binary chunks suitable for transmission over BLE GATT.
     *
     * @param message The V2V message to frame.
     * @param maxPacketSize The maximum packet size permitted by the current ATT MTU (mtu - 3).
     */
    fun frameMessage(message: V2vMessage, maxPacketSize: Int = 20): List<ByteArray> {
        val payloadBytes = message.toJson().toByteArray(Charsets.UTF_8)
        val payloadLen = payloadBytes.size
        val crc16 = calculateCrc16(payloadBytes)
        val messageHash = (message.messageId.hashCode() and 0xFFFF).toShort()

        val maxChunkDataSize = (maxPacketSize - HEADER_SIZE).coerceAtLeast(1)
        val totalChunks = ((payloadLen + maxChunkDataSize - 1) / maxChunkDataSize).coerceAtLeast(1)

        val packets = mutableListOf<ByteArray>()

        for (chunkIndex in 0 until totalChunks) {
            val offset = chunkIndex * maxChunkDataSize
            val length = (payloadLen - offset).coerceAtMost(maxChunkDataSize)

            var flags: Byte = 0x00
            if (chunkIndex == 0) flags = (flags.toInt() or FLAG_START.toInt()).toByte()
            if (chunkIndex == totalChunks - 1) flags = (flags.toInt() or FLAG_END.toInt()).toByte()

            val packetBuffer = ByteBuffer.allocate(HEADER_SIZE + length).apply {
                order(ByteOrder.BIG_ENDIAN)
                put(MAGIC_BYTE)
                put(flags)
                putShort(messageHash)
                put(chunkIndex.toByte())
                put(totalChunks.toByte())
                putShort(payloadLen.toShort())
                putShort(crc16)
                put(payloadBytes, offset, length)
            }

            packets.add(packetBuffer.array())
        }

        return packets
    }

    /**
     * Processes an incoming raw BLE byte array packet and reconstructs the message
     * when all fragments have arrived.
     *
     * @return Reassembled and validated V2vMessage, or null if more fragments are pending or packet was corrupted.
     */
    fun processIncomingPacket(packet: ByteArray, currentTimestampMs: Long = System.currentTimeMillis()): V2vMessage? {
        if (packet.size < HEADER_SIZE) {
            return null // Malformed or truncated packet
        }

        val buffer = ByteBuffer.wrap(packet).apply { order(ByteOrder.BIG_ENDIAN) }
        val magic = buffer.get()
        if (magic != MAGIC_BYTE) {
            return null // Invalid magic byte
        }

        val flags = buffer.get()
        val messageHash = buffer.short
        val chunkIndex = buffer.get().toInt() and 0xFF
        val totalChunks = buffer.get().toInt() and 0xFF
        val totalPayloadLen = buffer.short.toInt() and 0xFFFF
        val expectedCrc16 = buffer.short

        val chunkDataLen = packet.size - HEADER_SIZE
        if (chunkDataLen <= 0 || chunkIndex >= totalChunks) {
            return null
        }

        val chunkData = ByteArray(chunkDataLen)
        buffer.get(chunkData)

        // Evict expired reassembly sessions
        activeSessions.entries.removeIf { (_, session) ->
            (currentTimestampMs - session.createdAtMs) > maxReassemblyTimeoutMs
        }

        var session = activeSessions[messageHash]
        if (session == null) {
            session = ReassemblySession(
                messageHash = messageHash,
                totalChunks = totalChunks,
                totalPayloadLen = totalPayloadLen,
                expectedCrc16 = expectedCrc16,
                createdAtMs = currentTimestampMs
            )
            activeSessions[messageHash] = session
        }

        session.receivedChunks[chunkIndex] = chunkData

        if (session.receivedChunks.size == session.totalChunks) {
            // All chunks received, assemble payload
            val fullPayload = ByteArray(session.totalPayloadLen)
            var writeOffset = 0
            for (i in 0 until session.totalChunks) {
                val part = session.receivedChunks[i] ?: return null
                if (writeOffset + part.size > fullPayload.size) {
                    activeSessions.remove(messageHash)
                    return null // Length mismatch
                }
                System.arraycopy(part, 0, fullPayload, writeOffset, part.size)
                writeOffset += part.size
            }

            activeSessions.remove(messageHash)

            if (writeOffset != session.totalPayloadLen) {
                return null // Incomplete payload
            }

            // Verify CRC16
            val actualCrc16 = calculateCrc16(fullPayload)
            if (actualCrc16 != session.expectedCrc16) {
                return null // Corrupted payload rejected
            }

            return try {
                val jsonStr = String(fullPayload, Charsets.UTF_8)
                val msg = V2vMessage.fromJson(jsonStr)
                if (msg.validate().isSuccess) msg else null
            } catch (e: Exception) {
                null
            }
        }

        return null
    }

    fun clear() {
        activeSessions.clear()
    }
}
