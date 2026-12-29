/*
 * Copyright (C) 2026 Synergy Contributors
 *
 * This file is part of Synergy.
 *
 * Synergy is free software: you can redistribute it and/or modify it under the terms of
 * the GNU Affero General Public License as published by the Free Software Foundation,
 * either version 3 of the License, or (at your option) any later version.
 *
 * Attribution: Ported from timschneeb/GalaxyBudsClient (GPL-3.0, commit b5906c4),
 * specifically `GalaxyBudsClient/Message/SppMessage.cs` and `Model/Constants.cs`.
 */
package io.github.aotlover9baseeth.synergy.protocol.galaxy

/**
 * SPP message direction/type encoded in bit `0x1000` of the 16-bit frame header.
 */
enum class GalaxySppMsgType {
    /** Outbound request / command frame (wire header bit `0x1000` cleared on TX). */
    REQUEST,

    /** Response / status notification frame (wire header bit `0x1000` set on TX). */
    RESPONSE,
}

/**
 * Decoded or outbound Samsung Galaxy Buds SPP protocol message.
 *
 * @property id 1-byte SPP message identifier (`MsgIds`).
 * @property payload Payload bytes excluding the message ID and CRC16 trailer.
 * @property type Frame type ([GalaxySppMsgType.REQUEST] or [GalaxySppMsgType.RESPONSE]).
 * @property isFragment Whether the fragment flag (`0x2000`) is set in the frame header.
 */
data class GalaxySppMessage(
    val id: Byte,
    val payload: ByteArray = byteArrayOf(),
    val type: GalaxySppMsgType = GalaxySppMsgType.REQUEST,
    val isFragment: Boolean = false,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GalaxySppMessage) return false
        return id == other.id &&
            type == other.type &&
            isFragment == other.isFragment &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = id.toInt()
        result = 31 * result + payload.contentHashCode()
        result = 31 * result + type.hashCode()
        result = 31 * result + isFragment.hashCode()
        return result
    }
}

/**
 * Binary frame encoder and single-frame decoder for Samsung Galaxy Buds2 SPP packets.
 *
 * Wire layout:
 * `[SOM (0xFD)] [headerLo] [headerHi] [msgId] [payload...] [crcLo] [crcHigh] [EOM (0xDD)]`
 *
 * The 2-byte little-endian header stores `size = 1 + payload.size + 2` in its low 10 bits
 * (`0x03FF`), `isFragment` in bit `0x2000` (`headerHi |= 0x20`), and [GalaxySppMsgType.RESPONSE]
 * in bit `0x1000` (`headerHi |= 0x10`) matching `SppMessage.Encode` in `GalaxyBudsClient`.
 * Decoding accepts both `0x00` and `0x10` in `headerHi` without error.
 */
object GalaxySppFrame {

    /** RFCOMM/SPP service UUID used by Galaxy Buds2 (`Uuids.SppNew`). */
    const val BUDS2_SPP_UUID: String = "2e73a4ad-332d-41fc-90e2-16bef06523f2"

    /** Start-of-message delimiter byte (`0xFD`). */
    const val SOM: Byte = 0xFD.toByte()

    /** End-of-message delimiter byte (`0xDD`). */
    const val EOM: Byte = 0xDD.toByte()

    /** Minimum declared size (`1 byte msgId + 0 byte payload + 2 bytes CRC16`). */
    internal const val MIN_DECLARED_SIZE: Int = 3

    /** Overhead bytes surrounding the declared size (`SOM + 2-byte header + EOM`). */
    internal const val FRAME_WRAPPER_SIZE: Int = 4

    /** Maximum declared size representable in the 10-bit header field (`0x3FF`). */
    internal const val MAX_DECLARED_SIZE: Int = 0x3FF

    /** Maximum payload length (`MAX_DECLARED_SIZE - MIN_DECLARED_SIZE`). */
    const val MAX_PAYLOAD_SIZE: Int = MAX_DECLARED_SIZE - MIN_DECLARED_SIZE

    /**
     * Encodes a [GalaxySppMessage] into a complete wire frame ready for RFCOMM transmission.
     *
     * @throws IllegalArgumentException if [GalaxySppMessage.payload] exceeds [MAX_PAYLOAD_SIZE].
     */
    fun encode(message: GalaxySppMessage): ByteArray =
        encode(
            id = message.id,
            payload = message.payload,
            type = message.type,
            isFragment = message.isFragment,
        )

    /**
     * Encodes an SPP frame from [id], [payload], [type], and [isFragment].
     *
     * @throws IllegalArgumentException if [payload] exceeds [MAX_PAYLOAD_SIZE].
     */
    fun encode(
        id: Byte,
        payload: ByteArray = byteArrayOf(),
        type: GalaxySppMsgType = GalaxySppMsgType.REQUEST,
        isFragment: Boolean = false,
    ): ByteArray {
        require(payload.size <= MAX_PAYLOAD_SIZE) {
            "Payload size ${payload.size} exceeds max SPP payload size $MAX_PAYLOAD_SIZE"
        }
        val declaredSize = MIN_DECLARED_SIZE + payload.size
        val frame = ByteArray(FRAME_WRAPPER_SIZE + declaredSize)

        var headerHigh = (declaredSize ushr 8) and 0x03
        if (isFragment) {
            headerHigh = headerHigh or 0x20
        }
        if (type == GalaxySppMsgType.RESPONSE) {
            headerHigh = headerHigh or 0x10
        }

        val crc = GalaxyCrc16.computeForMessage(id, payload)

        frame[0] = SOM
        frame[1] = (declaredSize and 0xFF).toByte()
        frame[2] = headerHigh.toByte()
        frame[3] = id
        payload.copyInto(frame, destinationOffset = 4)
        frame[frame.size - 3] = crc[0]
        frame[frame.size - 2] = crc[1]
        frame[frame.size - 1] = EOM

        return frame
    }

    /**
     * Decodes a single exact SPP frame from [raw], returning `null` if framing, length, EOM, or
     * CRC16 validation fails.
     */
    fun decode(raw: ByteArray): GalaxySppMessage? {
        if (raw.size < FRAME_WRAPPER_SIZE + MIN_DECLARED_SIZE) return null
        if (raw[0] != SOM) return null

        val header = (raw[1].toInt() and 0xFF) or ((raw[2].toInt() and 0xFF) shl 8)
        val declaredSize = header and MAX_DECLARED_SIZE
        if (declaredSize < MIN_DECLARED_SIZE) return null

        val expectedFrameLength = FRAME_WRAPPER_SIZE + declaredSize
        if (raw.size != expectedFrameLength) return null
        if (raw[expectedFrameLength - 1] != EOM) return null

        val isFragment = (header and 0x2000) != 0
        val type = if ((header and 0x1000) != 0) {
            GalaxySppMsgType.RESPONSE
        } else {
            GalaxySppMsgType.REQUEST
        }

        val msgId = raw[3]
        val payloadSize = declaredSize - MIN_DECLARED_SIZE
        val payload = raw.copyOfRange(4, 4 + payloadSize)
        val crcLow = raw[4 + payloadSize]
        val crcHigh = raw[4 + payloadSize + 1]

        if (!GalaxyCrc16.verifyMessage(msgId, payload, crcLow, crcHigh)) return null

        return GalaxySppMessage(
            id = msgId,
            payload = payload,
            type = type,
            isFragment = isFragment,
        )
    }
}

/**
 * Stateful streaming SPP frame reassembler for Bluetooth RFCOMM byte streams.
 *
 * Uses each candidate frame's declared 10-bit length rather than scanning for `0xFD`/`0xDD`
 * inside payloads, safely handles split and concatenated frames across arbitrary chunk
 * boundaries, discards corrupt leading bytes, and never throws on random or truncated input.
 */
class GalaxyStreamDecoder {

    private var buffer: ByteArray = ByteArray(1024)
    private var count: Int = 0

    /** Number of unconsumed bytes currently buffered while awaiting frame completion. */
    val bufferedByteCount: Int
        get() = count

    /** Clears all buffered bytes. */
    fun reset() {
        count = 0
    }

    /**
     * Appends [bytes] to the internal reassembly buffer and extracts every complete, CRC-verified
     * [GalaxySppMessage] available.
     *
     * @param bytes Incoming stream chunk (may be empty, split mid-frame, contain multiple frames,
     * or start with arbitrary corrupt bytes).
     * @return List of decoded messages in arrival order.
     */
    fun feed(bytes: ByteArray): List<GalaxySppMessage> {
        if (bytes.isNotEmpty()) {
            ensureCapacity(count + bytes.size)
            bytes.copyInto(buffer, destinationOffset = count)
            count += bytes.size
        }

        if (count == 0) return emptyList()

        val decoded = ArrayList<GalaxySppMessage>()

        while (count > 0) {
            if (buffer[0] != GalaxySppFrame.SOM) {
                val nextSom = findSom(startIndex = 1)
                if (nextSom < 0) {
                    count = 0
                    break
                }
                consumePrefix(nextSom)
                continue
            }

            if (count < 3) {
                break
            }

            val header = (buffer[1].toInt() and 0xFF) or ((buffer[2].toInt() and 0xFF) shl 8)
            val declaredSize = header and GalaxySppFrame.MAX_DECLARED_SIZE
            if (declaredSize < GalaxySppFrame.MIN_DECLARED_SIZE) {
                // Corrupt header length: drop the false SOM and resync on subsequent bytes.
                consumePrefix(1)
                continue
            }

            val totalPacketSize = GalaxySppFrame.FRAME_WRAPPER_SIZE + declaredSize
            if (count < totalPacketSize) {
                // Wait for remaining bytes without scanning inside the declared payload.
                break
            }

            val candidate = buffer.copyOfRange(0, totalPacketSize)
            val msg = GalaxySppFrame.decode(candidate)
            if (msg != null) {
                decoded.add(msg)
                consumePrefix(totalPacketSize)
            } else {
                // Corrupt frame or false SOM: drop only the SOM byte so an embedded valid frame
                // starting inside the discarded span is not skipped.
                consumePrefix(1)
            }
        }

        return decoded
    }

    private fun ensureCapacity(required: Int) {
        if (required <= buffer.size) return
        var newCapacity = buffer.size.coerceAtLeast(1024)
        while (newCapacity < required) {
            newCapacity *= 2
        }
        buffer = buffer.copyOf(newCapacity)
    }

    private fun findSom(startIndex: Int): Int {
        for (i in startIndex until count) {
            if (buffer[i] == GalaxySppFrame.SOM) return i
        }
        return -1
    }

    private fun consumePrefix(length: Int) {
        if (length >= count) {
            count = 0
            return
        }
        val remaining = count - length
        buffer.copyInto(buffer, destinationOffset = 0, startIndex = length, endIndex = count)
        count = remaining
    }
}
