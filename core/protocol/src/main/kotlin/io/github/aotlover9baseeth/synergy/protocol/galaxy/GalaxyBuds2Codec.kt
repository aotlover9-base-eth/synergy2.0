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
 * specifically `SppMessageEnums.cs`, `Buds2DeviceSpec.cs`,
 * `Decoder/{ExtendedStatusUpdateDecoder,StatusUpdateDecoder,NoiseControlUpdateDecoder,AcknowledgementDecoder}.cs`,
 * and `Encoder/{ManagerInfoEncoder,LockTouchpadEncoder,SetEqualizerEncoder}.cs`.
 */
package io.github.aotlover9baseeth.synergy.protocol.galaxy

import io.github.aotlover9baseeth.synergy.protocol.NoiseMode

/**
 * Earbud physical placement state reported in Galaxy Buds2 status packets.
 *
 * @property code Wire nibble / state code (`0..4`).
 */
enum class Buds2Placement(val code: Int) {
    /** Earbud is disconnected or placement cannot be determined. */
    DISCONNECTED(0),

    /** Earbud is currently worn in the ear. */
    WEARING(1),

    /** Earbud is outside the case and not worn. */
    IDLE(2),

    /** Earbud is seated inside the charging case. */
    IN_CASE(3),

    /** Earbud is actively charging (or inside a closed charging case). */
    CHARGING(4);

    companion object {
        /** Maps a 4-bit wire placement nibble to [Buds2Placement], defaulting to [DISCONNECTED]. */
        fun fromCode(code: Int): Buds2Placement =
            entries.firstOrNull { it.code == code } ?: DISCONNECTED
    }
}

/**
 * Decoded `EXTENDED_STATUS_UPDATED` (`0x61`) telemetry snapshot for Galaxy Buds2.
 *
 * @property revision Firmware protocol revision byte (`payload[0]`).
 * @property batteryLeft Left earbud battery percentage (`payload[2]`, unsigned `0..255`).
 * @property batteryRight Right earbud battery percentage (`payload[3]`, unsigned `0..255`).
 * @property placementLeft Left earbud placement nibble (`payload[6]` high nibble).
 * @property placementRight Right earbud placement nibble (`payload[6]` low nibble).
 * @property batteryCase Charging case battery percentage (`payload[7]`, unsigned `0..255`).
 * @property eqMode Equalizer wire preset index (`payload[9]`, `0` = off, `1..5` = presets).
 * @property touchFlags Raw touchpad gesture & lock bitmask (`payload[10]`).
 * @property touchpadLocked Whether the master touchpad lock is engaged (`(touchFlags and 0x80) == 0`).
 * @property noiseMode Active noise control mode (`payload[12]`), or `null` if unknown.
 * @property ambientVolume Ambient sound pass-through level (`payload[23]`, unsigned `0..255`).
 * @property nrLevel Active noise reduction level (`payload[24]`, unsigned `0..255`).
 * @property isLeftCharging Left earbud charging flag (`payload[36]` bit 4), or `null` when `revision < 10` or truncated.
 * @property isRightCharging Right earbud charging flag (`payload[36]` bit 2), or `null` when `revision < 10` or truncated.
 * @property isCaseCharging Case charging flag (`payload[36]` bit 0), or `null` when `revision < 10` or truncated.
 */
data class Buds2ExtendedStatus(
    val revision: Int,
    val batteryLeft: Int,
    val batteryRight: Int,
    val placementLeft: Buds2Placement,
    val placementRight: Buds2Placement,
    val batteryCase: Int,
    val eqMode: Int,
    val touchFlags: Int,
    val touchpadLocked: Boolean,
    val noiseMode: NoiseMode?,
    val ambientVolume: Int,
    val nrLevel: Int,
    val isLeftCharging: Boolean? = null,
    val isRightCharging: Boolean? = null,
    val isCaseCharging: Boolean? = null,
)

/**
 * Decoded `STATUS_UPDATED` (`0x60`) telemetry update for Galaxy Buds2.
 *
 * @property revision Firmware protocol revision byte (`payload[0]`).
 * @property batteryLeft Left earbud battery percentage (`payload[1]`, unsigned `0..255`).
 * @property batteryRight Right earbud battery percentage (`payload[2]`, unsigned `0..255`).
 * @property placementLeft Left earbud placement nibble (`payload[5]` high nibble).
 * @property placementRight Right earbud placement nibble (`payload[5]` low nibble).
 * @property batteryCase Charging case battery percentage (`payload[6]`, unsigned `0..255`).
 * @property isLeftCharging Left earbud charging flag (`payload[7]` bit 4), or `null` if omitted.
 * @property isRightCharging Right earbud charging flag (`payload[7]` bit 2), or `null` if omitted.
 * @property isCaseCharging Case charging flag (`payload[7]` bit 0), or `null` if omitted.
 */
data class Buds2StatusUpdate(
    val revision: Int,
    val batteryLeft: Int,
    val batteryRight: Int,
    val placementLeft: Buds2Placement,
    val placementRight: Buds2Placement,
    val batteryCase: Int,
    val isLeftCharging: Boolean? = null,
    val isRightCharging: Boolean? = null,
    val isCaseCharging: Boolean? = null,
)

/**
 * Decoded `UNIVERSAL_ACK` (`0x42`) response payload.
 *
 * @property ackedMsgId Message ID being acknowledged (`payload[0]`).
 * @property rawParameters Remaining acknowledgement parameter bytes (`payload[1..]`).
 * @property simpleValue First parameter byte as unsigned int (`0..255`), or `null` if empty.
 */
data class Buds2Ack(
    val ackedMsgId: Byte,
    val rawParameters: ByteArray,
    val simpleValue: Int? = rawParameters.firstOrNull()?.let { it.toInt() and 0xFF },
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Buds2Ack) return false
        return ackedMsgId == other.ackedMsgId &&
            simpleValue == other.simpleValue &&
            rawParameters.contentEquals(other.rawParameters)
    }

    override fun hashCode(): Int {
        var result = ackedMsgId.toInt()
        result = 31 * result + rawParameters.contentHashCode()
        result = 31 * result + (simpleValue ?: 0)
        return result
    }
}

/**
 * Pure Kotlin/JVM protocol codec for Samsung Galaxy Buds2 (SM-R177).
 *
 * Provides safe outbound command builders (explicitly excluding FOTA, factory reset,
 * reboot, power-off, and hidden debug commands) and bounds-checked telemetry decoders.
 */
object GalaxyBuds2Codec {

    /** SPP message identifiers used by Galaxy Buds2. */
    object MsgId {
        /** Universal command acknowledgement (`66`). */
        const val UNIVERSAL_ACK: Byte = 0x42.toByte()

        /** Periodic battery, placement, and charging update (`96`). */
        const val STATUS_UPDATED: Byte = 0x60.toByte()

        /** Full device status snapshot sent on connect (`97`). */
        const val EXTENDED_STATUS_UPDATED: Byte = 0x61.toByte()

        /** Unsolicited noise control mode change notification (`119`). */
        const val NOISE_CONTROLS_UPDATE: Byte = 0x77.toByte()

        /** Set active noise control mode (`120`). */
        const val NOISE_CONTROLS: Byte = 0x78.toByte()

        /** Set or report ambient sound pass-through volume (`132`). */
        const val AMBIENT_VOLUME: Byte = 0x84.toByte()

        /** Set equalizer preset (`134`). */
        const val EQUALIZER: Byte = 0x86.toByte()

        /** Send client manager info handshake (`136`). */
        const val MANAGER_INFO: Byte = 0x88.toByte()

        /** Lock/unlock touchpad and configure gesture enables (`144`). */
        const val LOCK_TOUCHPAD: Byte = 0x90.toByte()

        /** Start ringing earbuds for Find My Earbuds (`160`). */
        const val FIND_MY_EARBUDS_START: Byte = 0xA0.toByte()

        /** Stop ringing earbuds (`161`). */
        const val FIND_MY_EARBUDS_STOP: Byte = 0xA1.toByte()

        /** Read-only firmware software version info notification (`180`). */
        const val FOTA_SW_VERSION: Byte = 0xB4.toByte()
    }

    private const val MIN_EXTENDED_STATUS_LENGTH = 25
    private const val EXTENDED_STATUS_CHARGING_OFFSET = 36
    private const val MIN_STATUS_UPDATE_LENGTH = 7
    private const val STATUS_UPDATE_CHARGING_OFFSET = 7

    private const val CLIENT_PROTOCOL_VERSION: Byte = 0x01
    private const val CLIENT_TYPE_OTHER: Byte = 0x02

    private const val CHARGING_LEFT_MASK = 1 shl 4
    private const val CHARGING_RIGHT_MASK = 1 shl 2
    private const val CHARGING_CASE_MASK = 1 shl 0

    /**
     * Builds an SPP command frame to switch the Galaxy Buds2 noise control mode.
     *
     * @param mode Target [NoiseMode] ([NoiseMode.OFF], [NoiseMode.NOISE_CANCELLING], or
     * [NoiseMode.TRANSPARENCY]).
     * @throws IllegalArgumentException if [NoiseMode.ADAPTIVE] is passed (unsupported on Buds2).
     */
    fun setNoiseMode(mode: NoiseMode): ByteArray {
        val wireMode: Byte = when (mode) {
            NoiseMode.OFF -> 0x00
            NoiseMode.NOISE_CANCELLING -> 0x01
            NoiseMode.TRANSPARENCY -> 0x02
            NoiseMode.ADAPTIVE -> throw IllegalArgumentException(
                "Galaxy Buds2 does not support ADAPTIVE noise mode",
            )
        }
        return GalaxySppFrame.encode(MsgId.NOISE_CONTROLS, byteArrayOf(wireMode))
    }

    /**
     * Builds an SPP command frame to set ambient sound pass-through volume, clamped to `0..2`.
     *
     * @param level Desired ambient volume level (clamped to `0..2` per `Buds2DeviceSpec`).
     */
    fun setAmbientVolume(level: Int): ByteArray {
        val clamped = level.coerceIn(0, 2).toByte()
        return GalaxySppFrame.encode(MsgId.AMBIENT_VOLUME, byteArrayOf(clamped))
    }

    /**
     * Builds an SPP command frame to select a built-in Buds2 equalizer preset.
     *
     * Wire values: `0` = off, `1` = bass boost, `2` = soft, `3` = dynamic, `4` = clear,
     * `5` = treble boost (clamped to `0..5`).
     *
     * @param presetIndex Preset index in `0..5`.
     */
    fun setEqualizerPreset(presetIndex: Int): ByteArray {
        val clamped = presetIndex.coerceIn(0, 5).toByte()
        return GalaxySppFrame.encode(MsgId.EQUALIZER, byteArrayOf(clamped))
    }

    /**
     * Builds the `MANAGER_INFO` (`0x88`) handshake frame identifying this client as `Other` (`0x02`).
     *
     * @param androidSdkInt Host Android API level (`Build.VERSION.SDK_INT`).
     */
    fun managerInfo(androidSdkInt: Int): ByteArray {
        val payload = byteArrayOf(
            CLIENT_PROTOCOL_VERSION,
            CLIENT_TYPE_OTHER,
            androidSdkInt.toByte(),
        )
        return GalaxySppFrame.encode(MsgId.MANAGER_INFO, payload)
    }

    /**
     * Builds a `LOCK_TOUCHPAD` (`0x90`) command frame matching `LockTouchpadEncoder.cs` for Buds2.
     *
     * @param locked When `true`, locks the touchpad (`byte[0] = 0`); when `false`, unlocks it (`byte[0] = 1`).
     * @param singleTapOn Enable single-tap gesture when unlocked.
     * @param doubleTapOn Enable double-tap gesture when unlocked.
     * @param tripleTapOn Enable triple-tap gesture when unlocked.
     * @param touchAndHoldOn Enable touch-and-hold gesture when unlocked.
     * @param doubleTapForCallOn Enable double-tap for calls (Buds2 firmware revision >= 7).
     * @param touchAndHoldForCallOn Enable touch-and-hold for calls (Buds2 firmware revision >= 7).
     * @param includeCallControls Whether to append the 2 call-control gesture bytes (7-byte payload
     * for firmware revision >= 7, or 5-byte payload for older revisions).
     */
    fun lockTouchpad(
        locked: Boolean,
        singleTapOn: Boolean = true,
        doubleTapOn: Boolean = true,
        tripleTapOn: Boolean = true,
        touchAndHoldOn: Boolean = true,
        doubleTapForCallOn: Boolean = true,
        touchAndHoldForCallOn: Boolean = true,
        includeCallControls: Boolean = true,
    ): ByteArray {
        val masterByte: Byte = if (!locked) 1 else 0
        val payload = if (includeCallControls) {
            byteArrayOf(
                masterByte,
                boolByte(singleTapOn),
                boolByte(doubleTapOn),
                boolByte(tripleTapOn),
                boolByte(touchAndHoldOn),
                boolByte(doubleTapForCallOn),
                boolByte(touchAndHoldForCallOn),
            )
        } else {
            byteArrayOf(
                masterByte,
                boolByte(singleTapOn),
                boolByte(doubleTapOn),
                boolByte(tripleTapOn),
                boolByte(touchAndHoldOn),
            )
        }
        return GalaxySppFrame.encode(MsgId.LOCK_TOUCHPAD, payload)
    }

    /**
     * Builds the `FIND_MY_EARBUDS_START` (`0xA0`) command frame to ring the earbuds.
     */
    fun startFindMyEarbuds(): ByteArray =
        GalaxySppFrame.encode(MsgId.FIND_MY_EARBUDS_START, byteArrayOf())

    /**
     * Builds the `FIND_MY_EARBUDS_STOP` (`0xA1`) command frame to silence the earbuds.
     */
    fun stopFindMyEarbuds(): ByteArray =
        GalaxySppFrame.encode(MsgId.FIND_MY_EARBUDS_STOP, byteArrayOf())

    /**
     * Parses an `EXTENDED_STATUS_UPDATED` (`0x61`) payload for Galaxy Buds2.
     *
     * Returns `null` if [payload] is shorter than the minimum required 25 bytes (`0..24`).
     * Optional charging flags at offset `36` are populated only when `revision >= 10` and
     * `payload.size > 36`.
     */
    fun parseExtendedStatus(payload: ByteArray): Buds2ExtendedStatus? {
        if (payload.size < MIN_EXTENDED_STATUS_LENGTH) return null

        val revision = payload[0].toInt() and 0xFF
        val batteryLeft = payload[2].toInt() and 0xFF
        val batteryRight = payload[3].toInt() and 0xFF
        val placementByte = payload[6].toInt() and 0xFF
        val placementLeft = Buds2Placement.fromCode((placementByte ushr 4) and 0x0F)
        val placementRight = Buds2Placement.fromCode(placementByte and 0x0F)
        val batteryCase = payload[7].toInt() and 0xFF
        val eqMode = payload[9].toInt() and 0xFF
        val touchFlags = payload[10].toInt() and 0xFF
        val touchpadLocked = (touchFlags and (1 shl 7)) == 0
        val noiseMode = noiseModeFromWire(payload[12].toInt() and 0xFF)
        val ambientVolume = payload[23].toInt() and 0xFF
        val nrLevel = payload[24].toInt() and 0xFF

        val hasChargingFlags = revision >= 10 && payload.size > EXTENDED_STATUS_CHARGING_OFFSET
        val chargingByte = if (hasChargingFlags) {
            payload[EXTENDED_STATUS_CHARGING_OFFSET].toInt() and 0xFF
        } else {
            null
        }

        return Buds2ExtendedStatus(
            revision = revision,
            batteryLeft = batteryLeft,
            batteryRight = batteryRight,
            placementLeft = placementLeft,
            placementRight = placementRight,
            batteryCase = batteryCase,
            eqMode = eqMode,
            touchFlags = touchFlags,
            touchpadLocked = touchpadLocked,
            noiseMode = noiseMode,
            ambientVolume = ambientVolume,
            nrLevel = nrLevel,
            isLeftCharging = chargingByte?.let { (it and CHARGING_LEFT_MASK) != 0 },
            isRightCharging = chargingByte?.let { (it and CHARGING_RIGHT_MASK) != 0 },
            isCaseCharging = chargingByte?.let { (it and CHARGING_CASE_MASK) != 0 },
        )
    }

    /**
     * Parses a `STATUS_UPDATED` (`0x60`) payload for Galaxy Buds2.
     *
     * Returns `null` if [payload] is shorter than 7 bytes (`0..6`).
     * Optional charging flags at offset `7` are populated when `payload.size > 7`.
     */
    fun parseStatusUpdate(payload: ByteArray): Buds2StatusUpdate? {
        if (payload.size < MIN_STATUS_UPDATE_LENGTH) return null

        val revision = payload[0].toInt() and 0xFF
        val batteryLeft = payload[1].toInt() and 0xFF
        val batteryRight = payload[2].toInt() and 0xFF
        val placementByte = payload[5].toInt() and 0xFF
        val placementLeft = Buds2Placement.fromCode((placementByte ushr 4) and 0x0F)
        val placementRight = Buds2Placement.fromCode(placementByte and 0x0F)
        val batteryCase = payload[6].toInt() and 0xFF

        val chargingByte = if (payload.size > STATUS_UPDATE_CHARGING_OFFSET) {
            payload[STATUS_UPDATE_CHARGING_OFFSET].toInt() and 0xFF
        } else {
            null
        }

        return Buds2StatusUpdate(
            revision = revision,
            batteryLeft = batteryLeft,
            batteryRight = batteryRight,
            placementLeft = placementLeft,
            placementRight = placementRight,
            batteryCase = batteryCase,
            isLeftCharging = chargingByte?.let { (it and CHARGING_LEFT_MASK) != 0 },
            isRightCharging = chargingByte?.let { (it and CHARGING_RIGHT_MASK) != 0 },
            isCaseCharging = chargingByte?.let { (it and CHARGING_CASE_MASK) != 0 },
        )
    }

    /**
     * Parses a `NOISE_CONTROLS_UPDATE` (`0x77`) payload into a [NoiseMode], or `null` if empty
     * or unrecognized.
     */
    fun parseNoiseControlUpdate(payload: ByteArray): NoiseMode? {
        if (payload.isEmpty()) return null
        return noiseModeFromWire(payload[0].toInt() and 0xFF)
    }

    /**
     * Parses an `AMBIENT_VOLUME` (`0x84`) payload into an unsigned ambient volume level, or `null`
     * if [payload] is empty.
     */
    fun parseAmbientVolume(payload: ByteArray): Int? {
        if (payload.isEmpty()) return null
        return payload[0].toInt() and 0xFF
    }

    /**
     * Parses a `UNIVERSAL_ACK` (`0x42`) payload, or returns `null` if [payload] is empty.
     */
    fun parseAcknowledgement(payload: ByteArray): Buds2Ack? {
        if (payload.isEmpty()) return null
        val ackedMsgId = payload[0]
        val rawParams = payload.copyOfRange(1, payload.size)
        return Buds2Ack(
            ackedMsgId = ackedMsgId,
            rawParameters = rawParams,
        )
    }

    private fun noiseModeFromWire(wireValue: Int): NoiseMode? = when (wireValue) {
        0 -> NoiseMode.OFF
        1 -> NoiseMode.NOISE_CANCELLING
        2 -> NoiseMode.TRANSPARENCY
        3 -> NoiseMode.ADAPTIVE
        else -> null
    }

    private fun boolByte(value: Boolean): Byte = if (value) 1 else 0
}
