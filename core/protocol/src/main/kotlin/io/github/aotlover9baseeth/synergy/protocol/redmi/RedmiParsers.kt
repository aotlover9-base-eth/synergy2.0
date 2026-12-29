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

import java.util.Locale

/**
 * Single parsed TLV entry from a Redmi Buds payload (`len | index | data...`).
 */
data class RedmiTlvEntry(
    /** Entry tag/index byte. */
    val index: Byte,
    /** Entry payload bytes (excluding length and index bytes). */
    val data: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RedmiTlvEntry) return false
        return index == other.index && data.contentEquals(other.data)
    }

    override fun hashCode(): Int = 31 * index.hashCode() + data.contentHashCode()
}

/**
 * Parses `len | index | data...` TLV entries where `len` counts the `index` byte and `data`.
 * Truncated or invalid (`len < 1`) entries terminate parsing safely without throwing.
 */
fun parseTlv(payload: ByteArray): List<RedmiTlvEntry> {
    val entries = mutableListOf<RedmiTlvEntry>()
    var i = 0
    while (i + 1 < payload.size) {
        val length = payload[i].toInt() and 0xFF
        if (length < 1 || i + 1 + length > payload.size) break
        val index = payload[i + 1]
        val data = payload.copyOfRange(i + 2, i + 1 + length)
        entries.add(RedmiTlvEntry(index = index, data = data))
        i += length + 1
    }
    return entries
}

/**
 * Battery reading for a single earbud or charging case.
 */
data class RedmiBatteryLevel(
    /** Charge percentage (`0..100`). */
    val percent: Int,
    /** Whether the component is currently charging. */
    val isCharging: Boolean,
) {
    companion object {
        /**
         * Decodes a raw battery byte: bit 7 is the charging flag, bits `0..6` are the percentage.
         * Returns `null` for `0xFF` ("unknown / disconnected").
         */
        fun fromRaw(raw: Byte): RedmiBatteryLevel? {
            val unsigned = raw.toInt() and 0xFF
            if (unsigned == 0xFF) return null
            return RedmiBatteryLevel(
                percent = unsigned and 0x7F,
                isCharging = (unsigned and 0x80) != 0,
            )
        }
    }
}

/**
 * Combined battery levels for left earbud, right earbud, and charging case.
 */
data class RedmiBatteryStatus(
    val left: RedmiBatteryLevel? = null,
    val right: RedmiBatteryLevel? = null,
    val case: RedmiBatteryLevel? = null,
) {
    companion object {
        /** Decodes battery status in wire order: left (`0`), right (`1`), case (`2`). */
        fun fromBytes(bytes: ByteArray): RedmiBatteryStatus = RedmiBatteryStatus(
            left = if (bytes.isNotEmpty()) RedmiBatteryLevel.fromRaw(bytes[0]) else null,
            right = if (bytes.size > 1) RedmiBatteryLevel.fromRaw(bytes[1]) else null,
            case = if (bytes.size > 2) RedmiBatteryLevel.fromRaw(bytes[2]) else null,
        )
    }
}

/**
 * Gesture mapping for a single [tap] type across left and right earbuds.
 */
data class RedmiGestureAssignment(
    val tap: RedmiTapType,
    val left: Byte,
    val right: Byte,
)

/**
 * Wear and in-case status bitmask reported by config `0x0C`.
 */
data class RedmiEarbudsPositionFlags(
    /** Raw bitmask byte from the earbuds. */
    val rawValue: Byte,
) {
    val leftWorn: Boolean
        get() = (rawValue.toInt() and 0x01) != 0

    val rightWorn: Boolean
        get() = (rawValue.toInt() and 0x02) != 0

    val leftInCase: Boolean
        get() = (rawValue.toInt() and 0x04) != 0

    val rightInCase: Boolean
        get() = (rawValue.toInt() and 0x08) != 0
}

/**
 * Static device metadata decoded from a `GET_DEVICE_INFO` (`0x02`) response payload.
 */
data class RedmiDeviceInfo(
    val name: String? = null,
    val firmware: String? = null,
    val secondaryFirmware: String? = null,
    val hardware: String? = null,
    val battery: RedmiBatteryStatus = RedmiBatteryStatus(),
) {
    companion object {
        private fun version(a: Byte, b: Byte): String {
            val ua = a.toInt() and 0xFF
            val ub = b.toInt() and 0xFF
            return "${ua ushr 4}.${ua and 0xF}.${ub ushr 4}.${ub and 0xF}"
        }

        /** Decodes a `GET_DEVICE_INFO` response payload. */
        fun parse(payload: ByteArray): RedmiDeviceInfo {
            var name: String? = null
            var firmware: String? = null
            var secondaryFirmware: String? = null
            var hardware: String? = null
            var battery = RedmiBatteryStatus()

            for ((index, data) in parseTlv(payload)) {
                when (index.toInt() and 0xFF) {
                    0x00 -> {
                        val end = data.indexOf(0x00.toByte()).let { if (it < 0) data.size else it }
                        val decoded = String(data, 0, end, Charsets.UTF_8).trim()
                        name = decoded.ifEmpty { null }
                    }
                    0x01 -> if (data.size >= 4) {
                        firmware = version(data[0], data[1])
                        secondaryFirmware = version(data[2], data[3])
                    }
                    0x03 -> if (data.size >= 4) {
                        hardware = String.format(
                            Locale.US,
                            "VID: 0x%02X%02X, PID: 0x%02X%02X",
                            data[0].toInt() and 0xFF,
                            data[1].toInt() and 0xFF,
                            data[2].toInt() and 0xFF,
                            data[3].toInt() and 0xFF,
                        )
                    }
                    0x07 -> {
                        battery = RedmiBatteryStatus.fromBytes(data)
                    }
                }
            }

            return RedmiDeviceInfo(
                name = name,
                firmware = firmware,
                secondaryFirmware = secondaryFirmware,
                hardware = hardware,
                battery = battery,
            )
        }
    }
}

/**
 * Unsolicited or periodic `REPORT_STATUS` (`0x0E`) entries.
 */
sealed interface RedmiStatusUpdate {
    /** Battery level update for earbuds and/or case. */
    data class Battery(val status: RedmiBatteryStatus) : RedmiStatusUpdate

    /** Active ambient sound mode update. */
    data class NoiseMode(val mode: RedmiAmbientSoundMode?) : RedmiStatusUpdate

    /** Unrecognized status TLV entry preserved for diagnostics. */
    data class Unknown(val index: Byte, val data: ByteArray) : RedmiStatusUpdate {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Unknown) return false
            return index == other.index && data.contentEquals(other.data)
        }

        override fun hashCode(): Int = 31 * index.hashCode() + data.contentHashCode()
    }

    companion object {
        /** Parses a `REPORT_STATUS` payload into typed [RedmiStatusUpdate] entries. */
        fun parse(payload: ByteArray): List<RedmiStatusUpdate> =
            parseTlv(payload).map { (index, data) ->
                when (index.toInt() and 0xFF) {
                    0x00 -> if (data.size >= 3) {
                        Battery(RedmiBatteryStatus.fromBytes(data))
                    } else {
                        Unknown(index = index, data = data)
                    }
                    0x04 -> if (data.isNotEmpty()) {
                        NoiseMode(RedmiAmbientSoundMode.fromRaw(data[0]))
                    } else {
                        Unknown(index = index, data = data)
                    }
                    else -> Unknown(index = index, data = data)
                }
            }
    }
}

/**
 * Runtime device state decoded from a `GET_DEVICE_RUN_INFO` (`0x09`) response payload.
 */
data class RedmiRunInfo(
    val noiseMode: RedmiAmbientSoundMode? = null,
    val wearingDetectionEnabled: Boolean? = null,
) {
    companion object {
        /** Decodes a `GET_DEVICE_RUN_INFO` response payload. */
        fun parse(payload: ByteArray): RedmiRunInfo {
            var noiseMode: RedmiAmbientSoundMode? = null
            var wearingDetectionEnabled: Boolean? = null
            for ((index, data) in parseTlv(payload)) {
                val value = data.firstOrNull() ?: continue
                when (index.toInt() and 0xFF) {
                    0x09 -> noiseMode = RedmiAmbientSoundMode.fromRaw(value)
                    0x0A -> wearingDetectionEnabled = (value == 0x00.toByte())
                }
            }
            return RedmiRunInfo(
                noiseMode = noiseMode,
                wearingDetectionEnabled = wearingDetectionEnabled,
            )
        }
    }
}

/**
 * Entries decoded from `GET_CONFIG` (`0xF3`) responses and `NOTIFY_CONFIG` (`0xF4`) notifications.
 */
sealed interface RedmiConfigUpdate {
    data class Gestures(val assignments: List<RedmiGestureAssignment>) : RedmiConfigUpdate
    data class AmbientSoundCycle(
        val left: RedmiAmbientSoundCycle?,
        val right: RedmiAmbientSoundCycle?,
    ) : RedmiConfigUpdate

    data class AutoAnswer(val enabled: Boolean) : RedmiConfigUpdate
    data class DoubleConnection(val enabled: Boolean) : RedmiConfigUpdate
    data class AdaptiveNoiseCancelling(val enabled: Boolean) : RedmiConfigUpdate
    data class AdaptiveSound(val enabled: Boolean) : RedmiConfigUpdate
    data class EqualizerPreset(val preset: RedmiEqualizerPreset?) : RedmiConfigUpdate
    data class NoiseCancellingStrength(val strength: RedmiNoiseCancellingStrength?) : RedmiConfigUpdate
    data class TransparencyStrength(val strength: RedmiTransparencyStrength?) : RedmiConfigUpdate

    /** Notification update indicating the active mode changed; [strength] is the mode-specific level. */
    data class NoiseModeChanged(val mode: RedmiAmbientSoundMode?, val strength: Byte) : RedmiConfigUpdate

    /** Raw band level codes of the custom equalizer curve. */
    data class EqualizerCurve(val levels: ByteArray) : RedmiConfigUpdate {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is EqualizerCurve) return false
            return levels.contentEquals(other.levels)
        }

        override fun hashCode(): Int = levels.contentHashCode()
    }

    data class EarbudsPosition(val flags: RedmiEarbudsPositionFlags) : RedmiConfigUpdate

    /** In-ear wear detection (`0x00` means enabled on the wire). */
    data class WearingDetection(val enabled: Boolean) : RedmiConfigUpdate

    /** Raw spatial audio mode byte (`0x1D`). */
    data class SpatialAudio(val rawValue: Byte) : RedmiConfigUpdate

    /** Unrecognized or malformed config entry preserved for diagnostics. */
    data class Unknown(val code: Byte, val data: ByteArray) : RedmiConfigUpdate {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Unknown) return false
            return code == other.code && data.contentEquals(other.data)
        }

        override fun hashCode(): Int = 31 * code.hashCode() + data.contentHashCode()
    }

    companion object {
        private const val CURVE_FIRST_LEVEL: Int = 12
        private const val CURVE_STRIDE: Int = 3

        /**
         * Decodes a `GET_CONFIG` (`isNotification = false`) or `NOTIFY_CONFIG` (`isNotification = true`)
         * payload formatted as `len | 00 | code | data...` TLV entries.
         */
        fun parse(payload: ByteArray, isNotification: Boolean): List<RedmiConfigUpdate> {
            val updates = mutableListOf<RedmiConfigUpdate>()
            for ((_, entry) in parseTlv(payload)) {
                if (entry.isEmpty()) continue
                val code = entry[0]
                val data = entry.copyOfRange(1, entry.size)
                val update: RedmiConfigUpdate = when (RedmiConfigCode.fromRaw(code)) {
                    RedmiConfigCode.GESTURES -> {
                        val assignments = mutableListOf<RedmiGestureAssignment>()
                        var i = 0
                        while (i + 2 < data.size) {
                            val tap = RedmiTapType.fromRaw(data[i])
                            if (tap != null) {
                                assignments.add(
                                    RedmiGestureAssignment(
                                        tap = tap,
                                        left = data[i + 1],
                                        right = data[i + 2],
                                    ),
                                )
                            }
                            i += 3
                        }
                        Gestures(assignments)
                    }
                    RedmiConfigCode.LONG_GESTURES -> if (data.size >= 2) {
                        AmbientSoundCycle(
                            left = RedmiAmbientSoundCycle.fromRaw(data[0]),
                            right = RedmiAmbientSoundCycle.fromRaw(data[1]),
                        )
                    } else {
                        Unknown(code = code, data = data)
                    }
                    RedmiConfigCode.AUTO_ANSWER -> if (data.isNotEmpty()) {
                        AutoAnswer(data[0] == 0x01.toByte())
                    } else {
                        Unknown(code = code, data = data)
                    }
                    RedmiConfigCode.DOUBLE_CONNECTION -> if (data.isNotEmpty()) {
                        DoubleConnection(data[0] == 0x01.toByte())
                    } else {
                        Unknown(code = code, data = data)
                    }
                    RedmiConfigCode.ADAPTIVE_NOISE_CANCELLING -> if (data.isNotEmpty()) {
                        AdaptiveNoiseCancelling(data[0] == 0x01.toByte())
                    } else {
                        Unknown(code = code, data = data)
                    }
                    RedmiConfigCode.ADAPTIVE_SOUND -> if (data.isNotEmpty()) {
                        AdaptiveSound(data[0] == 0x01.toByte())
                    } else {
                        Unknown(code = code, data = data)
                    }
                    RedmiConfigCode.EQUALIZER_PRESET -> if (data.isNotEmpty()) {
                        EqualizerPreset(RedmiEqualizerPreset.fromRaw(data[0]))
                    } else {
                        Unknown(code = code, data = data)
                    }
                    RedmiConfigCode.EFFECT_STRENGTH -> if (data.size >= 2) {
                        when {
                            isNotification -> NoiseModeChanged(
                                mode = RedmiAmbientSoundMode.fromRaw(data[0]),
                                strength = data[1],
                            )
                            data[0] == 0x01.toByte() -> NoiseCancellingStrength(
                                RedmiNoiseCancellingStrength.fromRaw(data[1]),
                            )
                            data[0] == 0x02.toByte() -> TransparencyStrength(
                                RedmiTransparencyStrength.fromRaw(data[1]),
                            )
                            else -> Unknown(code = code, data = data)
                        }
                    } else {
                        Unknown(code = code, data = data)
                    }
                    RedmiConfigCode.EARBUDS_POSITION -> if (data.isNotEmpty()) {
                        EarbudsPosition(RedmiEarbudsPositionFlags(data[0]))
                    } else {
                        Unknown(code = code, data = data)
                    }
                    RedmiConfigCode.EAR_DETECTION -> if (data.isNotEmpty()) {
                        WearingDetection(data[0] == 0x00.toByte())
                    } else {
                        Unknown(code = code, data = data)
                    }
                    RedmiConfigCode.SPATIAL_AUDIO -> if (data.isNotEmpty()) {
                        SpatialAudio(data[0])
                    } else {
                        Unknown(code = code, data = data)
                    }
                    RedmiConfigCode.EQUALIZER_CURVE -> {
                        // `entry` starts at the config code (2 bytes into the TLV entry).
                        val levels = mutableListOf<Byte>()
                        var index = CURVE_FIRST_LEVEL - 2
                        while (index < entry.size) {
                            levels.add(entry[index])
                            index += CURVE_STRIDE
                        }
                        EqualizerCurve(levels.toByteArray())
                    }
                    else -> Unknown(code = code, data = data)
                }
                updates.add(update)
            }
            return updates
        }
    }
}
