/*
 * Copyright (C) 2026 Synergy contributors
 *
 * Based on Xefise/redmi-buds-bar (commit 85d5211, AGPL-3.0-or-later),
 * which is a port of Gadgetbridge's Xiaomi/Redmi Buds protocol implementation (AGPL-3.0-or-later).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License / GNU Affero General
 * Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 */
package io.github.aotlover9baseeth.synergy.protocol.redmi

import java.util.UUID

/**
 * RFCOMM service UUIDs tried in order when connecting to Redmi / Xiaomi Buds (§15.1).
 */
object RedmiRfcommUuids {
    /** Primary Xiaomi MiWear RFCOMM service UUID. */
    const val MIWEAR_UUID_STRING: String = "df21fe2c-2515-4fdb-8886-f12c4d67927c"

    /** Secondary Fast-Pair / Xiaomi proprietary RFCOMM UUID (`0xFD2D`). */
    const val FD2D_UUID_STRING: String = "0000fd2d-0000-1000-8000-00805f9b34fb"

    /** Standard Bluetooth Serial Port Profile (SPP) fallback UUID (`0x1101`). */
    const val SPP_UUID_STRING: String = "00001101-0000-1000-8000-00805f9b34fb"

    /** [UUID] instance for [MIWEAR_UUID_STRING]. */
    val MIWEAR: UUID = UUID.fromString(MIWEAR_UUID_STRING)

    /** [UUID] instance for [FD2D_UUID_STRING]. */
    val FD2D: UUID = UUID.fromString(FD2D_UUID_STRING)

    /** [UUID] instance for [SPP_UUID_STRING]. */
    val SPP: UUID = UUID.fromString(SPP_UUID_STRING)

    /** Ordered list of RFCOMM UUID strings to try sequentially on connect. */
    val ORDERED_STRINGS: List<String> = listOf(
        MIWEAR_UUID_STRING,
        FD2D_UUID_STRING,
        SPP_UUID_STRING,
    )

    /** Ordered list of RFCOMM [UUID] values to try sequentially on connect. */
    val ORDERED: List<UUID> = listOf(
        MIWEAR,
        FD2D,
        SPP,
    )
}

/**
 * Direction/kind of a Redmi Buds protocol frame.
 * Types with bit `0x40` set carry no status byte before the sequence number.
 */
sealed interface RedmiMessageType {
    /** Raw wire byte representing this frame type. */
    val code: Byte

    /** Requests and notifications omit the `0x00` status byte that precedes sequence in responses. */
    val isRequest: Boolean
        get() = (code.toInt() and 0x40) != 0

    /** Request sent from the phone to the earbuds (`0xC4`). */
    data object PhoneRequest : RedmiMessageType {
        override val code: Byte = 0xC4.toByte()
    }

    /** Response frame carrying a status byte (`0x04`). */
    data object Response : RedmiMessageType {
        override val code: Byte = 0x04.toByte()
    }

    /** Request sent from the earbuds to the phone (`0xC0`). */
    data object EarbudsRequest : RedmiMessageType {
        override val code: Byte = 0xC0.toByte()
    }

    /** Unsolicited notification from the earbuds (`0xC7`). */
    data object EarbudsNotify : RedmiMessageType {
        override val code: Byte = 0xC7.toByte()
    }

    /** Unrecognized frame type preserved for round-tripping and diagnostics. */
    data class Unknown(override val code: Byte) : RedmiMessageType

    companion object {
        /** Decodes a wire type byte into a [RedmiMessageType]. */
        fun fromCode(code: Byte): RedmiMessageType = when (code.toInt() and 0xFF) {
            0xC4 -> PhoneRequest
            0x04 -> Response
            0xC0 -> EarbudsRequest
            0xC7 -> EarbudsNotify
            else -> Unknown(code)
        }
    }
}

/**
 * Protocol command/notification opcodes for Redmi Buds RFCOMM frames.
 */
sealed interface RedmiOpcode {
    /** Raw wire opcode byte. */
    val code: Byte

    /** Query static device metadata (`0x02`). */
    data object GetDeviceInfo : RedmiOpcode {
        override val code: Byte = 0x02.toByte()
    }

    /** Active noise control & wear detection control (`0x08`). */
    data object Anc : RedmiOpcode {
        override val code: Byte = 0x08.toByte()
    }

    /** Query runtime state (`0x09`). */
    data object GetDeviceRunInfo : RedmiOpcode {
        override val code: Byte = 0x09.toByte()
    }

    /** Unsolicited battery and status notifications (`0x0E`). */
    data object ReportStatus : RedmiOpcode {
        override val code: Byte = 0x0E.toByte()
    }

    /** SAFER+ authentication challenge/response (`0x50`). */
    data object AuthChallenge : RedmiOpcode {
        override val code: Byte = 0x50.toByte()
    }

    /** Authentication confirmation (`0x51`). */
    data object AuthConfirm : RedmiOpcode {
        override val code: Byte = 0x51.toByte()
    }

    /** Write configuration entry (`0xF2`). */
    data object SetConfig : RedmiOpcode {
        override val code: Byte = 0xF2.toByte()
    }

    /** Read configuration entry (`0xF3`). */
    data object GetConfig : RedmiOpcode {
        override val code: Byte = 0xF3.toByte()
    }

    /** Unsolicited configuration change notification (`0xF4`). */
    data object NotifyConfig : RedmiOpcode {
        override val code: Byte = 0xF4.toByte()
    }

    /** Unrecognized opcode preserved for diagnostics and acknowledgement. */
    data class Unknown(override val code: Byte) : RedmiOpcode

    companion object {
        /** Decodes a wire opcode byte into a [RedmiOpcode]. */
        fun fromCode(code: Byte): RedmiOpcode = when (code.toInt() and 0xFF) {
            0x02 -> GetDeviceInfo
            0x08 -> Anc
            0x09 -> GetDeviceRunInfo
            0x0E -> ReportStatus
            0x50 -> AuthChallenge
            0x51 -> AuthConfirm
            0xF2 -> SetConfig
            0xF3 -> GetConfig
            0xF4 -> NotifyConfig
            else -> Unknown(code)
        }
    }
}

/**
 * One Redmi Buds protocol frame:
 * `FE DC BA | type | opcode | length(2, BE) | [status=0x00 if !isRequest] | seq | payload | EF`.
 *
 * The `length` field counts the optional status byte, the sequence byte, and [payload].
 */
data class RedmiMessage(
    val type: RedmiMessageType,
    val opcode: RedmiOpcode,
    val sequence: Byte,
    val payload: ByteArray = ByteArray(0),
) {
    /** Encodes this message into its wire frame bytes. */
    fun encode(): ByteArray {
        val extra = if (type.isRequest) 1 else 2
        val length = payload.size + extra
        val out = ByteArray(payload.size + if (type.isRequest) 9 else 10)
        var pos = 0
        out[pos++] = HEADER[0]
        out[pos++] = HEADER[1]
        out[pos++] = HEADER[2]
        out[pos++] = type.code
        out[pos++] = opcode.code
        out[pos++] = ((length ushr 8) and 0xFF).toByte()
        out[pos++] = (length and 0xFF).toByte()
        if (!type.isRequest) {
            out[pos++] = 0x00
        }
        out[pos++] = sequence
        payload.copyInto(out, destinationOffset = pos)
        pos += payload.size
        out[pos] = TRAILER
        return out
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RedmiMessage) return false
        return type == other.type &&
            opcode == other.opcode &&
            sequence == other.sequence &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = type.hashCode()
        result = 31 * result + opcode.hashCode()
        result = 31 * result + sequence.hashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }

    companion object {
        /** 3-byte start-of-frame marker (`FE DC BA`). */
        val HEADER: ByteArray = byteArrayOf(0xFE.toByte(), 0xDC.toByte(), 0xBA.toByte())

        /** 1-byte end-of-frame marker (`EF`). */
        const val TRAILER: Byte = 0xEF.toByte()
    }
}

/**
 * Helpers for constructing standard Redmi Buds protocol frames.
 */
object RedmiFrame {
    /**
     * Builds an acknowledgement frame (`FE DC BA 04 <opcode> 00 02 00 <sequence> EF`)
     * for an earbuds request or notification.
     */
    fun acknowledge(opcode: Byte, sequence: Byte): ByteArray =
        RedmiMessage(
            type = RedmiMessageType.Response,
            opcode = RedmiOpcode.fromCode(opcode),
            sequence = sequence,
            payload = ByteArray(0),
        ).encode()

    /** Builds an acknowledgement frame for a typed [RedmiOpcode] and [sequence]. */
    fun acknowledge(opcode: RedmiOpcode, sequence: Byte): ByteArray =
        acknowledge(opcode.code, sequence)

    /** Builds an acknowledgement frame replying to [message]. */
    fun acknowledge(message: RedmiMessage): ByteArray =
        acknowledge(message.opcode.code, message.sequence)
}

/**
 * Streaming frame decoder. Handles concatenated frames, frames split across reads,
 * truncated frames, and stray garbage bytes without throwing.
 */
class RedmiStreamDecoder {
    private var buffer: ByteArray = ByteArray(0)

    /** Number of stray or corrupt bytes dropped while resynchronising (diagnostics). */
    var discardedByteCount: Int = 0
        private set

    /** Clears any buffered partial data and resets [discardedByteCount]. */
    fun reset() {
        buffer = ByteArray(0)
        discardedByteCount = 0
    }

    /**
     * Appends [bytes] to the internal stream buffer and returns all complete, valid
     * [RedmiMessage] frames decoded so far.
     */
    fun feed(bytes: ByteArray): List<RedmiMessage> {
        if (bytes.isNotEmpty()) {
            buffer += bytes
        }
        val messages = mutableListOf<RedmiMessage>()

        while (true) {
            val start = headerIndex()
            if (start == null) {
                // Keep up to 2 trailing bytes in case a header spans read boundaries.
                val keep = minOf(buffer.size, RedmiMessage.HEADER.size - 1)
                val drop = buffer.size - keep
                if (drop > 0) discard(drop)
                break
            }
            if (start > 0) discard(start)
            if (buffer.size < FIXED_PREFIX) break

            val type = RedmiMessageType.fromCode(buffer[3])
            val length = ((buffer[5].toInt() and 0xFF) shl 8) or (buffer[6].toInt() and 0xFF)
            val minimum = if (type.isRequest) 1 else 2
            if (length < minimum || length > MAX_BODY_LENGTH) {
                discard(1) // Corrupt length field; resynchronise on next candidate header.
                continue
            }

            val total = FIXED_PREFIX + length + 1
            if (buffer.size < total) break // Wait for remaining frame bytes.

            if (buffer[total - 1] != RedmiMessage.TRAILER) {
                discard(1) // Missing trailer; resynchronise on next candidate header.
                continue
            }

            val bodyStart = FIXED_PREFIX + if (type.isRequest) 0 else 1
            val sequence = buffer[bodyStart]
            val payload = buffer.copyOfRange(bodyStart + 1, total - 1)
            messages.add(
                RedmiMessage(
                    type = type,
                    opcode = RedmiOpcode.fromCode(buffer[4]),
                    sequence = sequence,
                    payload = payload,
                ),
            )
            buffer = buffer.copyOfRange(total, buffer.size)
        }
        return messages
    }

    private fun headerIndex(): Int? {
        if (buffer.size < 3) return null
        val h0 = RedmiMessage.HEADER[0]
        val h1 = RedmiMessage.HEADER[1]
        val h2 = RedmiMessage.HEADER[2]
        for (i in 0..(buffer.size - 3)) {
            if (buffer[i] == h0 && buffer[i + 1] == h1 && buffer[i + 2] == h2) {
                return i
            }
        }
        return null
    }

    private fun discard(count: Int) {
        buffer = buffer.copyOfRange(count, buffer.size)
        discardedByteCount += count
    }

    companion object {
        /** Frames announcing a longer body than this are treated as corrupt. */
        const val MAX_BODY_LENGTH: Int = 4096

        private const val FIXED_PREFIX: Int = 7 // header(3) + type(1) + opcode(1) + length(2)
    }
}
