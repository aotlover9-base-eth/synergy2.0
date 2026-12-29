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

/**
 * Active noise control mode of the earbuds.
 */
enum class RedmiAmbientSoundMode(val rawValue: Byte) {
    OFF(0x00),
    NOISE_CANCELLING(0x01),
    TRANSPARENCY(0x02),
    ;

    companion object {
        /** Returns the matching [RedmiAmbientSoundMode] or `null` if unknown. */
        fun fromRaw(raw: Byte): RedmiAmbientSoundMode? = entries.firstOrNull { it.rawValue == raw }
    }
}

/**
 * Active noise cancelling intensity level.
 */
enum class RedmiNoiseCancellingStrength(val rawValue: Byte) {
    BALANCED(0x00),
    LIGHT(0x01),
    DEEP(0x02),
    ADAPTIVE(0x03),
    ;

    companion object {
        /** Returns the matching [RedmiNoiseCancellingStrength] or `null` if unknown. */
        fun fromRaw(raw: Byte): RedmiNoiseCancellingStrength? = entries.firstOrNull { it.rawValue == raw }
    }
}

/**
 * Transparency / ambient pass-through mode.
 */
enum class RedmiTransparencyStrength(val rawValue: Byte) {
    REGULAR(0x00),
    VOICE(0x01),
    AMBIENT(0x02),
    ;

    companion object {
        /** Returns the matching [RedmiTransparencyStrength] or `null` if unknown. */
        fun fromRaw(raw: Byte): RedmiTransparencyStrength? = entries.firstOrNull { it.rawValue == raw }
    }
}

/**
 * Firmware equalizer preset codes.
 */
enum class RedmiEqualizerPreset(val rawValue: Byte) {
    STANDARD(0x00),
    BALANCED(0x15),
    TREBLE(0x06),
    BASS(0x05),
    VOICE(0x01),
    VOLUME(0x07),
    CUSTOM(0x0A),
    ;

    companion object {
        /** Returns the matching [RedmiEqualizerPreset] or `null` if unknown. */
        fun fromRaw(raw: Byte): RedmiEqualizerPreset? = entries.firstOrNull { it.rawValue == raw }
    }
}

/**
 * Earbud side selector for gesture and locate commands.
 */
enum class RedmiEarbudPosition(val rawValue: Int) {
    LEFT(0),
    RIGHT(1),
}

/**
 * Touch/press gesture trigger types.
 */
enum class RedmiTapType(val rawValue: Byte) {
    SINGLE(0x04),
    DOUBLE(0x01),
    TRIPLE(0x02),
    LONG(0x03),
    ;

    companion object {
        /** Returns the matching [RedmiTapType] or `null` if unknown. */
        fun fromRaw(raw: Byte): RedmiTapType? = entries.firstOrNull { it.rawValue == raw }
    }
}

/**
 * Actions assignable to single/double/triple tap gestures.
 */
enum class RedmiGestureAction(val rawValue: Byte) {
    NONE(0x08),
    PLAY_PAUSE(0x01),
    PREVIOUS_TRACK(0x02),
    NEXT_TRACK(0x03),
    VOLUME_UP(0x04),
    VOLUME_DOWN(0x05),
    ;

    companion object {
        /** Returns the matching [RedmiGestureAction] or `null` if unknown. */
        fun fromRaw(raw: Byte): RedmiGestureAction? = entries.firstOrNull { it.rawValue == raw }
    }
}

/**
 * Actions assignable to the long-press gesture.
 */
enum class RedmiLongGestureAction(val rawValue: Byte) {
    NONE(0x08),
    VOICE_ASSISTANT(0x00),
    AMBIENT_SOUND_CONTROL(0x06),
    ;

    companion object {
        /** Returns the matching [RedmiLongGestureAction] or `null` if unknown. */
        fun fromRaw(raw: Byte): RedmiLongGestureAction? = entries.firstOrNull { it.rawValue == raw }
    }
}

/**
 * Spatial audio rendering mode (config `0x1D`).
 */
enum class RedmiSpatialAudioMode(val rawValue: Byte) {
    OFF(0x02),
    SPATIAL(0x03),
    ;

    companion object {
        /** Returns the matching [RedmiSpatialAudioMode] or `null` if unknown. */
        fun fromRaw(raw: Byte): RedmiSpatialAudioMode? = entries.firstOrNull { it.rawValue == raw }
    }
}

/**
 * Ambient sound modes cycled by a long-press gesture.
 */
enum class RedmiAmbientSoundCycle(val rawValue: Byte) {
    NOISE_CANCELLING_OFF(0x03),
    TRANSPARENCY_OFF(0x05),
    NOISE_CANCELLING_TRANSPARENCY(0x06),
    ALL(0x07),
    ;

    companion object {
        /** Returns the matching [RedmiAmbientSoundCycle] or `null` if unknown. */
        fun fromRaw(raw: Byte): RedmiAmbientSoundCycle? = entries.firstOrNull { it.rawValue == raw }
    }
}

/**
 * Boolean settings written with `SET_CONFIG`.
 */
enum class RedmiBooleanSetting(val rawValue: Byte) {
    AUTO_ANSWER(0x03),
    DOUBLE_CONNECTION(0x04),
    ADAPTIVE_NOISE_CANCELLING(0x25),
    ADAPTIVE_SOUND(0x29),
}

/**
 * Configuration identifiers used by `GET_CONFIG`, `SET_CONFIG`, and `NOTIFY_CONFIG`.
 */
enum class RedmiConfigCode(val rawValue: Byte) {
    GESTURES(0x02),
    AUTO_ANSWER(0x03),
    DOUBLE_CONNECTION(0x04),
    EAR_DETECTION(0x06),
    EQUALIZER_PRESET(0x07),
    LONG_GESTURES(0x0A),
    EFFECT_STRENGTH(0x0B),
    EARBUDS_POSITION(0x0C),
    SPATIAL_AUDIO(0x1D),
    ADAPTIVE_NOISE_CANCELLING(0x25),
    ADAPTIVE_SOUND(0x29),
    EQUALIZER_CURVE(0x37),
    CUSTOMIZED_NOISE_CANCELLING(0x3B),
    ;

    companion object {
        /** Config codes requested immediately after authentication, matching Gadgetbridge order. */
        val INITIAL_REQUESTS: List<RedmiConfigCode> = listOf(
            EFFECT_STRENGTH,
            ADAPTIVE_NOISE_CANCELLING,
            GESTURES,
            LONG_GESTURES,
            EAR_DETECTION,
            DOUBLE_CONNECTION,
            AUTO_ANSWER,
            ADAPTIVE_SOUND,
            EQUALIZER_PRESET,
            EQUALIZER_CURVE,
        )

        /** Returns the matching [RedmiConfigCode] or `null` if unknown. */
        fun fromRaw(raw: Byte): RedmiConfigCode? = entries.firstOrNull { it.rawValue == raw }
    }
}

/**
 * Target earbud(s) for the find-earbuds locating tone command.
 */
enum class RedmiFindTarget(val rawValue: Byte) {
    LEFT(0x01),
    RIGHT(0x02),
    BOTH(0x03),
}

/**
 * Ten-band custom equalizer curve (`62` to `16000` Hz, `-6` to `+6` dB).
 */
@ConsistentCopyVisibility
data class RedmiEqualizerCurve private constructor(
    /** Per-band gain values in dB, clamped to [GAIN_RANGE] and ordered by [BAND_FREQUENCIES]. */
    val gains: List<Int>,
) {
    /**
     * Encodes this curve into a `SET_CONFIG` payload:
     * `24 00 37 05 01 01 0A` followed by `freq(BE16) level` for each of the 10 bands.
     */
    fun encodePayload(): ByteArray {
        val payload = ByteArray(7 + BAND_FREQUENCIES.size * 3)
        payload[0] = 0x24
        payload[1] = 0x00
        payload[2] = RedmiConfigCode.EQUALIZER_CURVE.rawValue
        payload[3] = 0x05
        payload[4] = 0x01
        payload[5] = 0x01
        payload[6] = gains.size.toByte()
        var pos = 7
        for (i in BAND_FREQUENCIES.indices) {
            val frequency = BAND_FREQUENCIES[i]
            payload[pos++] = ((frequency ushr 8) and 0xFF).toByte()
            payload[pos++] = (frequency and 0xFF).toByte()
            payload[pos++] = levelCode(gains[i])
        }
        return payload
    }

    companion object {
        /** Band centre frequencies in Hz (note the 2016 Hz band, matching Gadgetbridge). */
        val BAND_FREQUENCIES: List<Int> = listOf(62, 125, 250, 500, 1000, 2016, 4000, 8000, 12000, 16000)

        /** Allowed gain range in dB. */
        val GAIN_RANGE: IntRange = -6..6

        /** Gains used for the built-in bass-boost custom curve. */
        val BASS_BOOST_GAINS: List<Int> = listOf(6, 6, 5, 3, 1, 0, 0, 0, 0, 0)

        /** Flat 0 dB curve across all 10 bands. */
        val FLAT: RedmiEqualizerCurve = RedmiEqualizerCurve(List(BAND_FREQUENCIES.size) { 0 })

        /**
         * Creates a [RedmiEqualizerCurve] from 10 band [gains], clamping each to [GAIN_RANGE].
         * Returns `null` unless `gains.size == BAND_FREQUENCIES.size`.
         */
        operator fun invoke(gains: List<Int>): RedmiEqualizerCurve? = fromGains(gains)

        /**
         * Creates a [RedmiEqualizerCurve] from 10 band [gains], clamping each to [GAIN_RANGE].
         * Returns `null` unless `gains.size == BAND_FREQUENCIES.size`.
         */
        fun fromGains(gains: List<Int>): RedmiEqualizerCurve? {
            if (gains.size != BAND_FREQUENCIES.size) return null
            return RedmiEqualizerCurve(gains.map { it.coerceIn(GAIN_RANGE) })
        }

        /**
         * Encodes a dB gain to its wire byte: non-negative as-is, negative as `0x80 | magnitude`.
         */
        fun levelCode(gain: Int): Byte {
            val clamped = gain.coerceIn(GAIN_RANGE)
            return if (clamped >= 0) clamped.toByte() else (0x80 or (-clamped)).toByte()
        }

        /**
         * Inverse of [levelCode]. Returns `null` for wire bytes outside `-6..6`.
         */
        fun gainForCode(code: Byte): Int? {
            val raw = code.toInt() and 0xFF
            val magnitude = raw and 0x7F
            if (magnitude > 6) return null
            return if ((raw and 0x80) != 0) {
                if (magnitude == 0) 0 else -magnitude
            } else {
                magnitude
            }
        }

        /**
         * Builds a [RedmiEqualizerCurve] from raw level bytes reported by the earbuds.
         * Returns `null` if fewer than 10 bands are present or any level code is out of range.
         */
        fun fromLevelCodes(levelCodes: ByteArray): RedmiEqualizerCurve? {
            if (levelCodes.size < BAND_FREQUENCIES.size) return null
            val gains = ArrayList<Int>(BAND_FREQUENCIES.size)
            for (i in BAND_FREQUENCIES.indices) {
                val gain = gainForCode(levelCodes[i]) ?: return null
                gains.add(gain)
            }
            return RedmiEqualizerCurve(gains)
        }
    }
}

/**
 * App-defined equalizer presets encoded as custom 10-band curves.
 */
enum class RedmiCustomEqualizerPreset(val curve: RedmiEqualizerCurve) {
    /** Strong low-end boost, tapering off by 1 kHz. */
    BASS_BOOST(RedmiEqualizerCurve.fromGains(RedmiEqualizerCurve.BASS_BOOST_GAINS)!!),

    /** Lows slightly reduced, rising presence and air bands for fine detail. */
    ASMR(RedmiEqualizerCurve.fromGains(listOf(-2, -2, -1, 0, 1, 2, 3, 4, 5, 4))!!),

    /** Cuts the low end and lifts the 500 Hz - 4 kHz speech range. */
    VOCAL_CLARITY(RedmiEqualizerCurve.fromGains(listOf(-2, -2, -1, 1, 2, 3, 3, 2, 0, 0))!!),

    /** Gentle curve with a small bass lift and progressively reduced highs for quiet listening. */
    NIGHT(RedmiEqualizerCurve.fromGains(listOf(1, 1, 1, 0, 0, -1, -2, -3, -3, -4))!!),
    ;

    /** ASMR is meant for immersive listening, so the UI may suggest enabling noise cancelling. */
    val suggestsNoiseCancelling: Boolean
        get() = this == ASMR

    companion object {
        /** Returns the matching [RedmiCustomEqualizerPreset] for [curve], or `null` if none matches. */
        fun matching(curve: RedmiEqualizerCurve): RedmiCustomEqualizerPreset? =
            entries.firstOrNull { it.curve == curve }
    }
}

/**
 * Commands the phone can send to Redmi Buds earbuds.
 */
sealed interface RedmiCommand {
    /** Requests static device info (`GET_DEVICE_INFO`). */
    data object RequestDeviceInfo : RedmiCommand

    /** Requests runtime status (`GET_DEVICE_RUN_INFO`). */
    data object RequestRunInfo : RedmiCommand

    /** Requests one or more configuration entries (`GET_CONFIG`). */
    data class RequestConfig(val codes: List<RedmiConfigCode>) : RedmiCommand

    /** Switches the active ambient sound mode (`ANC`). */
    data class SetNoiseMode(val mode: RedmiAmbientSoundMode) : RedmiCommand

    /** Sets the noise cancelling intensity level (`SET_CONFIG`). */
    data class SetAncStrength(val strength: RedmiNoiseCancellingStrength) : RedmiCommand

    /** Sets the transparency mode variant (`SET_CONFIG`). */
    data class SetTransparencyStrength(val strength: RedmiTransparencyStrength) : RedmiCommand

    /** Selects a firmware equalizer preset (`SET_CONFIG`). */
    data class SetEqualizerPreset(val preset: RedmiEqualizerPreset) : RedmiCommand

    /** Toggles a boolean configuration entry (`SET_CONFIG`). */
    data class SetBoolean(val setting: RedmiBooleanSetting, val enabled: Boolean) : RedmiCommand

    /** Enables or disables in-ear wear detection (inverted wire flag `0x00` = enabled). */
    data class SetWearingDetection(val enabled: Boolean) : RedmiCommand

    /** Assigns a tap gesture action on the specified earbud (`SET_CONFIG`). */
    data class SetGesture(
        val tap: RedmiTapType,
        val position: RedmiEarbudPosition,
        val action: Byte,
    ) : RedmiCommand

    /** Configures which noise modes a long press cycles through (`SET_CONFIG`). */
    data class SetAmbientSoundCycle(
        val position: RedmiEarbudPosition,
        val cycle: RedmiAmbientSoundCycle,
    ) : RedmiCommand

    /** Writes a 10-band custom equalizer curve (`SET_CONFIG`). */
    data class SetCustomEqualizer(val curve: RedmiEqualizerCurve) : RedmiCommand

    /** Sets spatial audio rendering mode (`SET_CONFIG`). */
    data class SetSpatialAudio(val mode: RedmiSpatialAudioMode) : RedmiCommand

    /** Plays the locating tone on [target] after stopping any prior tone. */
    data class StartFindEarbuds(val target: RedmiFindTarget = RedmiFindTarget.BOTH) : RedmiCommand

    /** Stops the locating tone on both earbuds. */
    data object StopFindEarbuds : RedmiCommand
}

/**
 * Encodes Redmi Buds commands and handshake frames and owns the phone-side 8-bit sequence counter.
 */
class RedmiCommandBuilder(
    /** Current 8-bit outgoing phone sequence counter (`0..255`). */
    var sequence: UByte = 0u,
) {
    /** Creates a builder initialized with an integer [sequence] masked to `0..255`. */
    constructor(sequence: Int) : this((sequence and 0xFF).toUByte())

    /** Returns the current sequence byte and increments [sequence] modulo 256. */
    fun nextSequence(): Byte {
        val current = sequence.toByte()
        sequence = ((sequence.toInt() + 1) and 0xFF).toUByte()
        return current
    }

    /** Builds a phone-originated [RedmiMessage] with the next sequence byte. */
    fun message(opcode: RedmiOpcode, payload: ByteArray = ByteArray(0)): RedmiMessage =
        RedmiMessage(
            type = RedmiMessageType.PhoneRequest,
            opcode = opcode,
            sequence = nextSequence(),
            payload = payload,
        )

    /** Encodes the phone's 16-byte authentication challenge request (`0x50`). */
    fun phoneAuthChallenge(challenge: ByteArray): ByteArray {
        require(challenge.size == RedmiAuth.BLOCK_SIZE) {
            "Challenge must be ${RedmiAuth.BLOCK_SIZE} bytes, got ${challenge.size}"
        }
        val payload = ByteArray(1 + RedmiAuth.BLOCK_SIZE)
        payload[0] = 0x01
        challenge.copyInto(payload, destinationOffset = 1)
        return message(RedmiOpcode.AuthChallenge, payload).encode()
    }

    /** Encodes the phone's authentication confirmation request (`0x51`). */
    fun phoneAuthConfirm(): ByteArray =
        message(RedmiOpcode.AuthConfirm, byteArrayOf(0x01, 0x00)).encode()

    /**
     * Encodes the phone's response (`0x04`, `0x50`) carrying the 16-byte SAFER+ [answer]
     * and echoing the earbuds' challenge [sequence].
     */
    fun phoneAuthAnswer(sequence: Byte, answer: ByteArray): ByteArray {
        require(answer.size == RedmiAuth.BLOCK_SIZE) {
            "Answer must be ${RedmiAuth.BLOCK_SIZE} bytes, got ${answer.size}"
        }
        val payload = ByteArray(1 + RedmiAuth.BLOCK_SIZE)
        payload[0] = 0x01
        answer.copyInto(payload, destinationOffset = 1)
        return RedmiMessage(
            type = RedmiMessageType.Response,
            opcode = RedmiOpcode.AuthChallenge,
            sequence = sequence,
            payload = payload,
        ).encode()
    }

    /**
     * Encodes the phone's confirmation reply (`0x04`, `0x51`) echoing the earbuds' [sequence].
     */
    fun phoneAuthConfirmReply(sequence: Byte): ByteArray =
        RedmiMessage(
            type = RedmiMessageType.Response,
            opcode = RedmiOpcode.AuthConfirm,
            sequence = sequence,
            payload = byteArrayOf(0x01),
        ).encode()

    /** Encodes a `GET_DEVICE_INFO` request frame. */
    fun requestDeviceInfo(): ByteArray =
        message(RedmiOpcode.GetDeviceInfo, byteArrayOf(-1, -1, -1, -1)).encode()

    /** Encodes a `GET_DEVICE_RUN_INFO` request frame. */
    fun requestRunInfo(): ByteArray =
        message(RedmiOpcode.GetDeviceRunInfo, byteArrayOf(-1, -1, -1, -1)).encode()

    /** Encodes a single `GET_CONFIG` request frame for [code]. */
    fun requestConfig(code: RedmiConfigCode): ByteArray =
        message(RedmiOpcode.GetConfig, byteArrayOf(0x00, code.rawValue)).encode()

    /** Encodes one `GET_CONFIG` request frame per entry in [codes]. */
    fun requestConfig(codes: List<RedmiConfigCode> = RedmiConfigCode.INITIAL_REQUESTS): List<ByteArray> =
        codes.map { requestConfig(it) }

    /** Encodes an `ANC` command switching to [mode]. */
    fun setNoiseMode(mode: RedmiAmbientSoundMode): ByteArray =
        message(RedmiOpcode.Anc, byteArrayOf(0x02, 0x04, mode.rawValue)).encode()

    /** Encodes a `SET_CONFIG` command setting noise cancelling [strength]. */
    fun setAncStrength(strength: RedmiNoiseCancellingStrength): ByteArray =
        message(RedmiOpcode.SetConfig, byteArrayOf(0x04, 0x00, 0x0B, 0x01, strength.rawValue)).encode()

    /** Encodes a `SET_CONFIG` command setting transparency [strength]. */
    fun setTransparencyStrength(strength: RedmiTransparencyStrength): ByteArray =
        message(RedmiOpcode.SetConfig, byteArrayOf(0x04, 0x00, 0x0B, 0x02, strength.rawValue)).encode()

    /** Encodes a `SET_CONFIG` command selecting firmware equalizer [preset]. */
    fun setEqualizerPreset(preset: RedmiEqualizerPreset): ByteArray =
        message(
            RedmiOpcode.SetConfig,
            byteArrayOf(0x03, 0x00, RedmiConfigCode.EQUALIZER_PRESET.rawValue, preset.rawValue),
        ).encode()

    /** Encodes a `SET_CONFIG` command writing a custom 10-band equalizer [curve]. */
    fun setCustomEqualizer(curve: RedmiEqualizerCurve): ByteArray =
        message(RedmiOpcode.SetConfig, curve.encodePayload()).encode()

    /** Encodes a `SET_CONFIG` command toggling a boolean [setting]. */
    fun setBoolean(setting: RedmiBooleanSetting, enabled: Boolean): ByteArray =
        message(
            RedmiOpcode.SetConfig,
            byteArrayOf(0x03, 0x00, setting.rawValue, if (enabled) 0x01.toByte() else 0x00.toByte()),
        ).encode()

    /**
     * Encodes an `ANC` command toggling in-ear wear detection.
     * Note: the wire flag is inverted (`0x00` = enabled, `0x01` = disabled).
     */
    fun setWearingDetection(enabled: Boolean): ByteArray =
        message(RedmiOpcode.Anc, byteArrayOf(0x02, 0x06, if (enabled) 0x00.toByte() else 0x01.toByte())).encode()

    /** Encodes a `SET_CONFIG` command assigning a gesture [action] for [tap] on [position]. */
    fun setGesture(tap: RedmiTapType, position: RedmiEarbudPosition, action: Byte): ByteArray {
        val payload = byteArrayOf(0x05, 0x00, 0x02, tap.rawValue, 0xFF.toByte(), 0xFF.toByte())
        payload[if (position == RedmiEarbudPosition.LEFT) 4 else 5] = action
        return message(RedmiOpcode.SetConfig, payload).encode()
    }

    /** Encodes a `SET_CONFIG` command configuring the long-press [cycle] for [position]. */
    fun setAmbientSoundCycle(position: RedmiEarbudPosition, cycle: RedmiAmbientSoundCycle): ByteArray {
        val payload = byteArrayOf(0x04, 0x00, 0x0A, 0xFF.toByte(), 0xFF.toByte())
        payload[if (position == RedmiEarbudPosition.LEFT) 3 else 4] = cycle.rawValue
        return message(RedmiOpcode.SetConfig, payload).encode()
    }

    /** Encodes a `SET_CONFIG` command setting spatial audio [mode]. */
    fun setSpatialAudio(mode: RedmiSpatialAudioMode): ByteArray =
        message(
            RedmiOpcode.SetConfig,
            byteArrayOf(0x03, 0x00, RedmiConfigCode.SPATIAL_AUDIO.rawValue, mode.rawValue),
        ).encode()

    /**
     * Encodes the locating-sound sequence for [target]: stops any active tone on both earbuds first,
     * then starts the tone on [target] (matching Gadgetbridge).
     */
    fun startFindEarbuds(target: RedmiFindTarget = RedmiFindTarget.BOTH): List<ByteArray> = listOf(
        message(RedmiOpcode.SetConfig, findPayload(start = false, target = RedmiFindTarget.BOTH)).encode(),
        message(RedmiOpcode.SetConfig, findPayload(start = true, target = target)).encode(),
    )

    /** Encodes a `SET_CONFIG` command stopping the locating tone on both earbuds. */
    fun stopFindEarbuds(): ByteArray =
        message(RedmiOpcode.SetConfig, findPayload(start = false, target = RedmiFindTarget.BOTH)).encode()

    /** Returns one encoded frame per message required to execute [command]. */
    fun frames(command: RedmiCommand): List<ByteArray> = when (command) {
        RedmiCommand.RequestDeviceInfo -> listOf(requestDeviceInfo())
        RedmiCommand.RequestRunInfo -> listOf(requestRunInfo())
        is RedmiCommand.RequestConfig -> requestConfig(command.codes)
        is RedmiCommand.SetNoiseMode -> listOf(setNoiseMode(command.mode))
        is RedmiCommand.SetAncStrength -> listOf(setAncStrength(command.strength))
        is RedmiCommand.SetTransparencyStrength -> listOf(setTransparencyStrength(command.strength))
        is RedmiCommand.SetEqualizerPreset -> listOf(setEqualizerPreset(command.preset))
        is RedmiCommand.SetBoolean -> listOf(setBoolean(command.setting, command.enabled))
        is RedmiCommand.SetWearingDetection -> listOf(setWearingDetection(command.enabled))
        is RedmiCommand.SetGesture -> listOf(setGesture(command.tap, command.position, command.action))
        is RedmiCommand.SetAmbientSoundCycle -> listOf(setAmbientSoundCycle(command.position, command.cycle))
        is RedmiCommand.SetCustomEqualizer -> listOf(setCustomEqualizer(command.curve))
        is RedmiCommand.SetSpatialAudio -> listOf(setSpatialAudio(command.mode))
        is RedmiCommand.StartFindEarbuds -> startFindEarbuds(command.target)
        RedmiCommand.StopFindEarbuds -> listOf(stopFindEarbuds())
    }

    /** Returns the concatenated encoded frames for [command]. */
    fun encode(command: RedmiCommand): ByteArray {
        val parts = frames(command)
        val totalSize = parts.sumOf { it.size }
        val result = ByteArray(totalSize)
        var pos = 0
        for (part in parts) {
            part.copyInto(result, destinationOffset = pos)
            pos += part.size
        }
        return result
    }

    private fun findPayload(start: Boolean, target: RedmiFindTarget): ByteArray =
        byteArrayOf(0x04, 0x00, 0x09, if (start) 0x01.toByte() else 0x00.toByte(), target.rawValue)
}
