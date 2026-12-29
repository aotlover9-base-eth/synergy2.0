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

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID
import kotlin.math.abs
import kotlin.random.Random

class RedmiProtocolTest {

    private object Fixture {
        const val PHONE_AUTH_CHALLENGE = "fedcbac4500012000167c6697351ff4aec29cdbaabf2fbe346ef"
        const val BUDS_AUTH_RESPONSE = "fedcba0450001300000112953ffa34f0b875cd3b6850b974856cef"
        const val PHONE_AUTH_CONFIRM = "fedcbac4510003010100ef"
        const val BUDS_AUTH_CONFIRM_RESPONSE = "fedcba04510003000101ef"
        const val BUDS_AUTH_CHALLENGE = "fedcbac05000125d0100000000000000000000000000000000ef"
        const val PHONE_AUTH_ANSWER = "fedcba04500013005d01bca5905bc849392e7bf9fdcdc570ef77ef"
        const val BUDS_AUTH_CONFIRM = "fedcbac05100035e0100ef"
        const val PHONE_AUTH_CONFIRM_REPLY = "fedcba04510003005e01ef"
        const val DEVICE_INFO_REQUEST = "fedcbac402000502ffffffffef"
        const val DEVICE_INFO_RESPONSE =
            "fedcba0402003c00020d005245444d49204275647320380501520252020503271750f30204010205000407dede4f020800020900020a01020b01020d01020e03020f01ef"
        const val STATUS_NOTIFY_1 = "fedcbac70e0006600400dede4fef"
        const val STATUS_NOTIFY_2 = "fedcbac70e00066804005f5effef"
        const val STATUS_NOTIFY_3 = "fedcbac70e00067b04005e5dffef"
        const val ANC_OFF = "fedcbac40800040a020400ef"
        const val ANC_ON = "fedcbac40800040b020401ef"
        const val ANC_TRANSPARENCY = "fedcbac40800040d020402ef"
        const val ANC_NOTIFY = "fedcbac70e000470020400ef"
        const val CONFIG_NOTIFY = "fedcbac7f400067104000b0000ef"
        const val GET_CONFIG_REQUEST = "fedcbac4f30005100002000aef"
        const val GET_CONFIG_RESPONSE = "fedcba04f30019001011000201010102030303060604080805000004000a0606ef"
        const val SET_CONFIG_REQUEST = "fedcbac4f20007110500020402ffef"
        const val SET_CONFIG_RESPONSE = "fedcba04f200020011ef"

        const val CHALLENGE_FROM_PHONE = "67c6697351ff4aec29cdbaabf2fbe346"
        const val ANSWER_FROM_BUDS = "12953ffa34f0b875cd3b6850b974856c"
        const val ANSWER_FROM_PHONE = "bca5905bc849392e7bf9fdcdc570ef77"

        val ALL_CAPTURED_FRAMES: List<String> = listOf(
            PHONE_AUTH_CHALLENGE,
            BUDS_AUTH_RESPONSE,
            PHONE_AUTH_CONFIRM,
            BUDS_AUTH_CONFIRM_RESPONSE,
            BUDS_AUTH_CHALLENGE,
            PHONE_AUTH_ANSWER,
            BUDS_AUTH_CONFIRM,
            PHONE_AUTH_CONFIRM_REPLY,
            DEVICE_INFO_REQUEST,
            DEVICE_INFO_RESPONSE,
            STATUS_NOTIFY_1,
            STATUS_NOTIFY_2,
            STATUS_NOTIFY_3,
            ANC_OFF,
            ANC_ON,
            ANC_TRANSPARENCY,
            ANC_NOTIFY,
            CONFIG_NOTIFY,
            GET_CONFIG_REQUEST,
            GET_CONFIG_RESPONSE,
            SET_CONFIG_REQUEST,
            SET_CONFIG_RESPONSE,
        )
    }

    private fun hex(string: String): ByteArray {
        val digits = string.filter { !it.isWhitespace() }
        require(digits.length % 2 == 0) { "Odd hex length: $string" }
        return ByteArray(digits.length / 2) { i ->
            digits.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun decodePayload(frameHex: String): ByteArray {
        val decoder = RedmiStreamDecoder()
        val messages = decoder.feed(hex(frameHex))
        assertEquals(1, messages.size)
        return messages[0].payload
    }

    // --- §15.1 RFCOMM UUIDs ---

    @Test
    fun rfcommUuidsAreInExactSpecificationOrder() {
        assertEquals(
            listOf(
                "df21fe2c-2515-4fdb-8886-f12c4d67927c",
                "0000fd2d-0000-1000-8000-00805f9b34fb",
                "00001101-0000-1000-8000-00805f9b34fb",
            ),
            RedmiRfcommUuids.ORDERED_STRINGS,
        )
        assertEquals(
            listOf(
                UUID.fromString("df21fe2c-2515-4fdb-8886-f12c4d67927c"),
                UUID.fromString("0000fd2d-0000-1000-8000-00805f9b34fb"),
                UUID.fromString("00001101-0000-1000-8000-00805f9b34fb"),
            ),
            RedmiRfcommUuids.ORDERED,
        )
    }

    // --- §15.3 SAFER+ Authentication ---

    @Test
    fun authAnswerToAllZeroChallengeMatchesVector1() {
        val answer = RedmiAuth.computeResponse(ByteArray(16))
        assertArrayEquals(hex(Fixture.ANSWER_FROM_PHONE), answer)
    }

    @Test
    fun authAnswerToPhoneChallengeMatchesVector2() {
        val answer = RedmiAuth.computeResponse(hex(Fixture.CHALLENGE_FROM_PHONE))
        assertArrayEquals(hex(Fixture.ANSWER_FROM_BUDS), answer)
    }

    @Test
    fun authRandomChallengeSizeAndDeterminism() {
        assertEquals(16, RedmiAuth.randomChallenge().size)
        val challenge = hex(Fixture.CHALLENGE_FROM_PHONE)
        assertArrayEquals(
            RedmiAuth.computeResponse(challenge),
            RedmiAuth.computeResponse(challenge),
        )
        assertEquals(0, RedmiAuth.computeResponse(ByteArray(15)).size)
        assertEquals(0, RedmiAuth.computeResponse(ByteArray(17)).size)
    }

    // --- Frame Codec & Stream Decoder ---

    @Test
    fun encodesPhoneRequestAndResponseWithStatusByte() {
        val challengePayload = byteArrayOf(0x01) + hex(Fixture.CHALLENGE_FROM_PHONE)
        val reqMsg = RedmiMessage(
            type = RedmiMessageType.PhoneRequest,
            opcode = RedmiOpcode.AuthChallenge,
            sequence = 0x00,
            payload = challengePayload,
        )
        assertArrayEquals(hex(Fixture.PHONE_AUTH_CHALLENGE), reqMsg.encode())

        val answerPayload = byteArrayOf(0x01) + hex(Fixture.ANSWER_FROM_PHONE)
        val respMsg = RedmiMessage(
            type = RedmiMessageType.Response,
            opcode = RedmiOpcode.AuthChallenge,
            sequence = 0x5d,
            payload = answerPayload,
        )
        assertArrayEquals(hex(Fixture.PHONE_AUTH_ANSWER), respMsg.encode())
    }

    @Test
    fun decodesRequestResponseEmptyPayloadAndNotifyFrames() {
        val decoder = RedmiStreamDecoder()

        val reqMessages = decoder.feed(hex(Fixture.BUDS_AUTH_CHALLENGE))
        assertEquals(1, reqMessages.size)
        assertEquals(RedmiMessageType.EarbudsRequest, reqMessages[0].type)
        assertEquals(RedmiOpcode.AuthChallenge, reqMessages[0].opcode)
        assertEquals(0x5d.toByte(), reqMessages[0].sequence)
        assertArrayEquals(byteArrayOf(0x01) + ByteArray(16), reqMessages[0].payload)

        val cfgMessages = decoder.feed(hex(Fixture.GET_CONFIG_RESPONSE))
        assertEquals(1, cfgMessages.size)
        assertEquals(RedmiMessageType.Response, cfgMessages[0].type)
        assertEquals(RedmiOpcode.GetConfig, cfgMessages[0].opcode)
        assertEquals(0x10.toByte(), cfgMessages[0].sequence)
        assertEquals(23, cfgMessages[0].payload.size)

        val emptyMessages = decoder.feed(hex(Fixture.SET_CONFIG_RESPONSE))
        assertEquals(
            listOf(
                RedmiMessage(
                    type = RedmiMessageType.Response,
                    opcode = RedmiOpcode.SetConfig,
                    sequence = 0x11,
                    payload = ByteArray(0),
                ),
            ),
            emptyMessages,
        )

        val notifyMessages = decoder.feed(hex(Fixture.STATUS_NOTIFY_1))
        assertEquals(1, notifyMessages.size)
        assertEquals(RedmiMessageType.EarbudsNotify, notifyMessages[0].type)
        assertEquals(RedmiOpcode.ReportStatus, notifyMessages[0].opcode)
        assertArrayEquals(hex("0400dede4f"), notifyMessages[0].payload)
    }

    @Test
    fun everyCapturedFixtureRoundTrips() {
        assertEquals(22, Fixture.ALL_CAPTURED_FRAMES.size)
        for (frameHex in Fixture.ALL_CAPTURED_FRAMES) {
            val raw = hex(frameHex)
            val decoder = RedmiStreamDecoder()
            val messages = decoder.feed(raw)
            assertEquals("Failed frame count for $frameHex", 1, messages.size)
            assertArrayEquals("Round-trip mismatch for $frameHex", raw, messages[0].encode())
        }
    }

    @Test
    fun decodesConcatenatedFramesInSingleRead() {
        val decoder = RedmiStreamDecoder()
        val bytes = hex(Fixture.BUDS_AUTH_CONFIRM_RESPONSE) +
            hex(Fixture.BUDS_AUTH_CHALLENGE) +
            hex(Fixture.STATUS_NOTIFY_1)
        val messages = decoder.feed(bytes)
        assertEquals(
            listOf(RedmiOpcode.AuthConfirm, RedmiOpcode.AuthChallenge, RedmiOpcode.ReportStatus),
            messages.map { it.opcode },
        )
    }

    @Test
    fun decodesPartialFramesAtEverySplitOffset() {
        val bytes = hex(Fixture.DEVICE_INFO_RESPONSE) + hex(Fixture.STATUS_NOTIFY_2)
        for (split in 1 until bytes.size) {
            val decoder = RedmiStreamDecoder()
            val first = decoder.feed(bytes.copyOfRange(0, split))
            val second = decoder.feed(bytes.copyOfRange(split, bytes.size))
            val combined = first + second
            assertEquals(
                "Split at $split",
                listOf(RedmiOpcode.GetDeviceInfo, RedmiOpcode.ReportStatus),
                combined.map { it.opcode },
            )
        }
    }

    @Test
    fun decodesByteByByteFeed() {
        val decoder = RedmiStreamDecoder()
        val decoded = mutableListOf<RedmiMessage>()
        for (b in hex(Fixture.GET_CONFIG_RESPONSE)) {
            decoded += decoder.feed(byteArrayOf(b))
        }
        assertEquals(1, decoded.size)
        assertArrayEquals(hex(Fixture.GET_CONFIG_RESPONSE), decoded[0].encode())
    }

    @Test
    fun resynchronisesAfterGarbageAndTracksDiscardedBytes() {
        val decoder = RedmiStreamDecoder()
        val garbage = byteArrayOf(0x00, 0xEF.toByte(), 0xFE.toByte(), 0xDC.toByte())
        val messages = decoder.feed(garbage + hex(Fixture.STATUS_NOTIFY_1))
        assertEquals(1, messages.size)
        assertEquals(RedmiOpcode.ReportStatus, messages[0].opcode)
        assertEquals(4, decoder.discardedByteCount)
    }

    @Test
    fun payloadContainingTrailerOrHeaderBytesIsNotTruncated() {
        val message = RedmiMessage(
            type = RedmiMessageType.PhoneRequest,
            opcode = RedmiOpcode.SetConfig,
            sequence = 1,
            payload = byteArrayOf(
                0xEF.toByte(),
                0xFE.toByte(),
                0xDC.toByte(),
                0xBA.toByte(),
                0xEF.toByte(),
            ),
        )
        val decoder = RedmiStreamDecoder()
        assertEquals(listOf(message), decoder.feed(message.encode()))
    }

    @Test
    fun rejectsFrameWithoutTrailerAndRecovers() {
        val broken = hex(Fixture.STATUS_NOTIFY_1).also { it[it.size - 1] = 0x00 }
        val decoder = RedmiStreamDecoder()
        val messages = decoder.feed(broken + hex(Fixture.STATUS_NOTIFY_2))
        assertEquals(1, messages.size)
        assertEquals(0x68.toByte(), messages[0].sequence)
    }

    @Test
    fun unknownTypeAndOpcodeArePreserved() {
        val message = RedmiMessage(
            type = RedmiMessageType.Unknown(0x44),
            opcode = RedmiOpcode.Unknown(0x99.toByte()),
            sequence = 3,
            payload = byteArrayOf(1, 2),
        )
        val decoder = RedmiStreamDecoder()
        assertEquals(listOf(message), decoder.feed(message.encode()))
    }

    @Test
    fun acknowledgeFrameFormatMatchesSpec() {
        val ack = RedmiFrame.acknowledge(opcode = 0x0E, sequence = 0x60)
        assertArrayEquals(hex("fedcba040e00020060ef"), ack)

        val ackSigned = RedmiFrame.acknowledge(opcode = 0xF4.toByte(), sequence = 0xFE.toByte())
        assertArrayEquals(hex("fedcba04f4000200feef"), ackSigned)
    }

    // --- Command Builder & Handshake ---

    @Test
    fun commandBuilderHandshakeFramesMatchCaptures() {
        val builder = RedmiCommandBuilder(sequence = 0u)
        assertArrayEquals(
            hex(Fixture.PHONE_AUTH_CHALLENGE),
            builder.phoneAuthChallenge(hex(Fixture.CHALLENGE_FROM_PHONE)),
        )
        assertArrayEquals(
            hex(Fixture.PHONE_AUTH_CONFIRM),
            builder.phoneAuthConfirm(),
        )
        assertEquals(2.toUByte(), builder.sequence)

        // Response frames echo earbuds' sequence without advancing phone sequence.
        assertArrayEquals(
            hex(Fixture.PHONE_AUTH_ANSWER),
            builder.phoneAuthAnswer(sequence = 0x5d, answer = hex(Fixture.ANSWER_FROM_PHONE)),
        )
        assertArrayEquals(
            hex(Fixture.PHONE_AUTH_CONFIRM_REPLY),
            builder.phoneAuthConfirmReply(sequence = 0x5e),
        )
        assertEquals(2.toUByte(), builder.sequence)
    }

    @Test
    fun commandBuilderEncodesQueriesAndControls() {
        val infoBuilder = RedmiCommandBuilder(sequence = 0x02u)
        assertArrayEquals(hex(Fixture.DEVICE_INFO_REQUEST), infoBuilder.requestDeviceInfo())

        val ancBuilder = RedmiCommandBuilder(sequence = 0x0Au)
        assertArrayEquals(hex(Fixture.ANC_OFF), ancBuilder.setNoiseMode(RedmiAmbientSoundMode.OFF))
        assertArrayEquals(hex(Fixture.ANC_ON), ancBuilder.setNoiseMode(RedmiAmbientSoundMode.NOISE_CANCELLING))
        ancBuilder.nextSequence() // 0x0C
        assertArrayEquals(
            hex(Fixture.ANC_TRANSPARENCY),
            ancBuilder.setNoiseMode(RedmiAmbientSoundMode.TRANSPARENCY),
        )

        val gestureBuilder = RedmiCommandBuilder(sequence = 0x11u)
        assertArrayEquals(
            hex(Fixture.SET_CONFIG_REQUEST),
            gestureBuilder.setGesture(
                tap = RedmiTapType.SINGLE,
                position = RedmiEarbudPosition.LEFT,
                action = RedmiGestureAction.PREVIOUS_TRACK.rawValue,
            ),
        )

        val seqBuilder = RedmiCommandBuilder(sequence = 0u)
        assertArrayEquals(hex("fedcbac409000500ffffffffef"), seqBuilder.requestRunInfo())
        assertArrayEquals(hex("fedcbac4f200060104000b0100ef"), seqBuilder.setAncStrength(RedmiNoiseCancellingStrength.BALANCED))
        assertArrayEquals(hex("fedcbac4f200060204000b0101ef"), seqBuilder.setAncStrength(RedmiNoiseCancellingStrength.LIGHT))
        assertArrayEquals(hex("fedcbac4f200060304000b0102ef"), seqBuilder.setAncStrength(RedmiNoiseCancellingStrength.DEEP))
        assertArrayEquals(hex("fedcbac4f200060404000b0200ef"), seqBuilder.setTransparencyStrength(RedmiTransparencyStrength.REGULAR))
        assertArrayEquals(hex("fedcbac4f200060504000b0201ef"), seqBuilder.setTransparencyStrength(RedmiTransparencyStrength.VOICE))
        assertArrayEquals(hex("fedcbac4f200060604000b0202ef"), seqBuilder.setTransparencyStrength(RedmiTransparencyStrength.AMBIENT))
        assertArrayEquals(hex("fedcbac4f200050703000705ef"), seqBuilder.setEqualizerPreset(RedmiEqualizerPreset.BASS))
        assertArrayEquals(hex("fedcbac408000408020600ef"), seqBuilder.setWearingDetection(true))
        assertArrayEquals(hex("fedcbac408000409020601ef"), seqBuilder.setWearingDetection(false))
        assertArrayEquals(hex("fedcbac4f200050a03000301ef"), seqBuilder.setBoolean(RedmiBooleanSetting.AUTO_ANSWER, true))
        assertArrayEquals(hex("fedcbac4f200050b03001d03ef"), seqBuilder.setSpatialAudio(RedmiSpatialAudioMode.SPATIAL))
        assertArrayEquals(
            hex("fedcbac4f200060c04000aff07ef"),
            seqBuilder.setAmbientSoundCycle(RedmiEarbudPosition.RIGHT, RedmiAmbientSoundCycle.ALL),
        )
        assertEquals(10, seqBuilder.requestConfig().size)
    }

    @Test
    fun commandBuilderSequenceWrapsAt255() {
        val builder = RedmiCommandBuilder(sequence = 255u)
        assertEquals(0xFF.toByte(), builder.nextSequence())
        assertEquals(0.toUByte(), builder.sequence)
        assertEquals(0x00.toByte(), builder.nextSequence())
        assertEquals(1.toUByte(), builder.sequence)
    }

    @Test
    fun findEarbudsStopAndStartSequence() {
        val stopBuilder = RedmiCommandBuilder(sequence = 1u)
        assertArrayEquals(
            hex("fedcbac4f20006010400090003ef"),
            stopBuilder.stopFindEarbuds(),
        )

        val startBuilder = RedmiCommandBuilder(sequence = 1u)
        val leftFrames = startBuilder.startFindEarbuds(RedmiFindTarget.LEFT)
        assertEquals(2, leftFrames.size)
        assertArrayEquals(hex("fedcbac4f20006010400090003ef"), leftFrames[0])
        assertArrayEquals(hex("fedcbac4f20006020400090101ef"), leftFrames[1])

        val rightFrames = startBuilder.startFindEarbuds(RedmiFindTarget.RIGHT)
        assertArrayEquals(hex("fedcbac4f20006040400090102ef"), rightFrames.last())

        val bothFrames = startBuilder.encode(RedmiCommand.StartFindEarbuds(RedmiFindTarget.BOTH))
        assertArrayEquals(
            hex("fedcbac4f20006050400090003ef") + hex("fedcbac4f20006060400090103ef"),
            bothFrames,
        )
    }

    // --- Equalizer ---

    @Test
    fun equalizerBandFrequenciesAndGainCoding() {
        assertEquals(
            listOf(62, 125, 250, 500, 1000, 2016, 4000, 8000, 12000, 16000),
            RedmiEqualizerCurve.BAND_FREQUENCIES,
        )
        assertEquals(0x00.toByte(), RedmiEqualizerCurve.levelCode(0))
        assertEquals(0x01.toByte(), RedmiEqualizerCurve.levelCode(1))
        assertEquals(0x06.toByte(), RedmiEqualizerCurve.levelCode(6))
        assertEquals(0x81.toByte(), RedmiEqualizerCurve.levelCode(-1))
        assertEquals(0x86.toByte(), RedmiEqualizerCurve.levelCode(-6))

        // Clamping
        assertEquals(0x06.toByte(), RedmiEqualizerCurve.levelCode(9))
        assertEquals(0x86.toByte(), RedmiEqualizerCurve.levelCode(-9))

        // Decoding
        assertEquals(-3, RedmiEqualizerCurve.gainForCode(0x83.toByte()))
        assertEquals(4, RedmiEqualizerCurve.gainForCode(0x04))
        assertEquals(0, RedmiEqualizerCurve.gainForCode(0x00))
        assertEquals(0, RedmiEqualizerCurve.gainForCode(0x80.toByte()))
        assertNull(RedmiEqualizerCurve.gainForCode(0x40))
        assertNull(RedmiEqualizerCurve.gainForCode(0x87.toByte()))
    }

    @Test
    fun equalizerCurveValidationAndPayloadLayout() {
        assertNull(RedmiEqualizerCurve(listOf(0, 1)))
        assertNotNull(RedmiEqualizerCurve(List(10) { 0 }))
        assertEquals(
            listOf(6, -6, 0, 0, 0, 0, 0, 0, 0, 0),
            RedmiEqualizerCurve(listOf(9, -9, 0, 0, 0, 0, 0, 0, 0, 0))?.gains,
        )

        val curve = RedmiEqualizerCurve(listOf(-6, -3, 0, 1, 6, 0, 0, 0, 0, -1))!!
        val expectedPayload = hex(
            "24 00 37 05 01 01 0a" +
                "003e 86" + "007d 83" + "00fa 00" + "01f4 01" + "03e8 06" +
                "07e0 00" + "0fa0 00" + "1f40 00" + "2ee0 00" + "3e80 81",
        )
        assertArrayEquals(expectedPayload, curve.encodePayload())

        val builder = RedmiCommandBuilder(sequence = 0x20u)
        val expectedFrame = hex(
            "fedcbac4f2 0026 20" +
                "24 00 37 05 01 01 0a" +
                "003e00 007d00 00fa00 01f400 03e800 07e000 0fa000 1f4000 2ee000 3e8000" +
                "ef",
        )
        assertArrayEquals(expectedFrame, builder.setCustomEqualizer(RedmiEqualizerCurve.FLAT))
    }

    @Test
    fun equalizerCurveParsedFromConfigAtOffset12Stride3() {
        val header = mutableListOf<Byte>(0x24, 0x00, 0x37, 0x05, 0x00, 0x01, 0x00, 0x00, 0x00, 0x0a)
        RedmiEqualizerCurve.BASS_BOOST_GAINS.forEachIndexed { index, gain ->
            val f = RedmiEqualizerCurve.BAND_FREQUENCIES[index]
            header.add(((f ushr 8) and 0xFF).toByte())
            header.add((f and 0xFF).toByte())
            header.add(RedmiEqualizerCurve.levelCode(gain))
        }
        header[0] = (header.size - 1).toByte()
        val updates = RedmiConfigUpdate.parse(header.toByteArray(), isNotification = false)
        assertEquals(1, updates.size)
        val eqUpdate = updates[0] as RedmiConfigUpdate.EqualizerCurve
        assertEquals(10, eqUpdate.levels.size)
        val decodedCurve = RedmiEqualizerCurve.fromLevelCodes(eqUpdate.levels)
        assertEquals(RedmiEqualizerCurve(RedmiEqualizerCurve.BASS_BOOST_GAINS), decodedCurve)
    }

    @Test
    fun customEqualizerPresetsAreValidAndDistinct() {
        val presets = RedmiCustomEqualizerPreset.entries
        assertEquals(presets.size, presets.map { it.curve.gains }.toSet().size)
        for (preset in presets) {
            assertEquals(10, preset.curve.gains.size)
            assertTrue(preset.curve.gains.all { it in -6..6 })
            assertEquals(preset, RedmiCustomEqualizerPreset.matching(preset.curve))
        }
        assertNull(RedmiCustomEqualizerPreset.matching(RedmiEqualizerCurve.FLAT))
        assertTrue(RedmiCustomEqualizerPreset.ASMR.suggestsNoiseCancelling)
        assertFalse(RedmiCustomEqualizerPreset.BASS_BOOST.suggestsNoiseCancelling)
        assertTrue(RedmiCustomEqualizerPreset.NIGHT.curve.gains.maxOf { abs(it) } <= 4)
    }

    // --- TLV & Payload Parsers ---

    @Test
    fun batteryLevelDecoding() {
        assertEquals(RedmiBatteryLevel(percent = 94, isCharging = true), RedmiBatteryLevel.fromRaw(0xDE.toByte()))
        assertEquals(RedmiBatteryLevel(percent = 79, isCharging = false), RedmiBatteryLevel.fromRaw(0x4F))
        assertNull(RedmiBatteryLevel.fromRaw(0xFF.toByte()))
    }

    @Test
    fun deviceInfoParsingAndEdgeCases() {
        val info = RedmiDeviceInfo.parse(decodePayload(Fixture.DEVICE_INFO_RESPONSE))
        assertEquals("REDMI Buds 8", info.name)
        assertEquals("5.2.0.2", info.firmware)
        assertEquals("5.2.0.2", info.secondaryFirmware)
        assertEquals("VID: 0x2717, PID: 0x50F3", info.hardware)
        assertEquals(RedmiBatteryLevel(percent = 94, isCharging = true), info.battery.left)
        assertEquals(RedmiBatteryLevel(percent = 94, isCharging = true), info.battery.right)
        assertEquals(RedmiBatteryLevel(percent = 79, isCharging = false), info.battery.case)

        val nameBytes = " REDMI Buds 8 Pro".toByteArray(Charsets.UTF_8)
        val padded = byteArrayOf((nameBytes.size + 3).toByte(), 0x00) + nameBytes + byteArrayOf(0x00, 0x00)
        assertEquals("REDMI Buds 8 Pro", RedmiDeviceInfo.parse(padded).name)
        assertNull(RedmiDeviceInfo.parse(byteArrayOf(0x03, 0x00, 0x00, 0x00)).name)

        // Truncated/empty payloads do not crash.
        RedmiDeviceInfo.parse(decodePayload(Fixture.DEVICE_INFO_RESPONSE).copyOf(20))
        RedmiDeviceInfo.parse(ByteArray(0))
        RedmiDeviceInfo.parse(byteArrayOf(0x05))
    }

    @Test
    fun statusUpdatesParsing() {
        assertEquals(
            listOf(
                RedmiStatusUpdate.Battery(
                    RedmiBatteryStatus(
                        left = RedmiBatteryLevel(94, true),
                        right = RedmiBatteryLevel(94, true),
                        case = RedmiBatteryLevel(79, false),
                    ),
                ),
            ),
            RedmiStatusUpdate.parse(decodePayload(Fixture.STATUS_NOTIFY_1)),
        )
        assertEquals(
            listOf(
                RedmiStatusUpdate.Battery(
                    RedmiBatteryStatus(
                        left = RedmiBatteryLevel(95, false),
                        right = RedmiBatteryLevel(94, false),
                        case = null,
                    ),
                ),
            ),
            RedmiStatusUpdate.parse(decodePayload(Fixture.STATUS_NOTIFY_2)),
        )
        assertEquals(
            listOf(
                RedmiStatusUpdate.Battery(
                    RedmiBatteryStatus(
                        left = RedmiBatteryLevel(94, false),
                        right = RedmiBatteryLevel(93, false),
                        case = null,
                    ),
                ),
            ),
            RedmiStatusUpdate.parse(decodePayload(Fixture.STATUS_NOTIFY_3)),
        )

        assertEquals(
            listOf(RedmiStatusUpdate.NoiseMode(RedmiAmbientSoundMode.OFF)),
            RedmiStatusUpdate.parse(decodePayload(Fixture.ANC_NOTIFY)),
        )
        assertEquals(
            listOf(RedmiStatusUpdate.NoiseMode(RedmiAmbientSoundMode.NOISE_CANCELLING)),
            RedmiStatusUpdate.parse(hex("020401")),
        )
        assertEquals(
            listOf(RedmiStatusUpdate.NoiseMode(RedmiAmbientSoundMode.TRANSPARENCY)),
            RedmiStatusUpdate.parse(hex("020402")),
        )
        assertEquals(
            listOf(RedmiStatusUpdate.Unknown(index = 0x7A, data = byteArrayOf(1, 2))),
            RedmiStatusUpdate.parse(hex("03 7a 01 02")),
        )
    }

    @Test
    fun runInfoParsing() {
        val info = RedmiRunInfo.parse(hex("02 09 01 02 0a 00"))
        assertEquals(RedmiAmbientSoundMode.NOISE_CANCELLING, info.noiseMode)
        assertEquals(true, info.wearingDetectionEnabled)
        assertEquals(false, RedmiRunInfo.parse(hex("02 0a 01")).wearingDetectionEnabled)
    }

    @Test
    fun configUpdatesParsing() {
        assertEquals(
            listOf(RedmiConfigUpdate.NoiseModeChanged(mode = RedmiAmbientSoundMode.OFF, strength = 0)),
            RedmiConfigUpdate.parse(decodePayload(Fixture.CONFIG_NOTIFY), isNotification = true),
        )
        assertEquals(
            listOf(RedmiConfigUpdate.NoiseModeChanged(mode = RedmiAmbientSoundMode.NOISE_CANCELLING, strength = 2)),
            RedmiConfigUpdate.parse(hex("04 00 0b 01 02"), isNotification = true),
        )

        val getConfig = RedmiConfigUpdate.parse(decodePayload(Fixture.GET_CONFIG_RESPONSE), isNotification = false)
        assertEquals(2, getConfig.size)
        assertEquals(
            RedmiConfigUpdate.Gestures(
                listOf(
                    RedmiGestureAssignment(RedmiTapType.DOUBLE, 0x01, 0x01),
                    RedmiGestureAssignment(RedmiTapType.TRIPLE, 0x03, 0x03),
                    RedmiGestureAssignment(RedmiTapType.LONG, 0x06, 0x06),
                    RedmiGestureAssignment(RedmiTapType.SINGLE, 0x08, 0x08),
                ),
            ),
            getConfig[0],
        )
        assertEquals(
            RedmiConfigUpdate.AmbientSoundCycle(
                left = RedmiAmbientSoundCycle.NOISE_CANCELLING_TRANSPARENCY,
                right = RedmiAmbientSoundCycle.NOISE_CANCELLING_TRANSPARENCY,
            ),
            getConfig[1],
        )

        assertEquals(
            listOf(RedmiConfigUpdate.AutoAnswer(true)),
            RedmiConfigUpdate.parse(hex("03 00 03 01"), isNotification = false),
        )
        assertEquals(
            listOf(RedmiConfigUpdate.DoubleConnection(false)),
            RedmiConfigUpdate.parse(hex("03 00 04 00"), isNotification = false),
        )
        assertEquals(
            listOf(RedmiConfigUpdate.AdaptiveNoiseCancelling(true)),
            RedmiConfigUpdate.parse(hex("03 00 25 01"), isNotification = false),
        )
        assertEquals(
            listOf(RedmiConfigUpdate.AdaptiveSound(true)),
            RedmiConfigUpdate.parse(hex("03 00 29 01"), isNotification = false),
        )
        assertEquals(
            listOf(RedmiConfigUpdate.EqualizerPreset(RedmiEqualizerPreset.BASS)),
            RedmiConfigUpdate.parse(hex("03 00 07 05"), isNotification = false),
        )
        assertEquals(
            listOf(RedmiConfigUpdate.NoiseCancellingStrength(RedmiNoiseCancellingStrength.DEEP)),
            RedmiConfigUpdate.parse(hex("04 00 0b 01 02"), isNotification = false),
        )
        assertEquals(
            listOf(RedmiConfigUpdate.TransparencyStrength(RedmiTransparencyStrength.VOICE)),
            RedmiConfigUpdate.parse(hex("04 00 0b 02 01"), isNotification = false),
        )
        assertEquals(
            listOf(RedmiConfigUpdate.SpatialAudio(0x0A)),
            RedmiConfigUpdate.parse(hex("03 00 1d 0a"), isNotification = false),
        )
        assertEquals(
            listOf(RedmiConfigUpdate.Unknown(code = 0x1D, data = ByteArray(0))),
            RedmiConfigUpdate.parse(hex("02 00 1d"), isNotification = false),
        )
        assertEquals(
            listOf(RedmiConfigUpdate.Unknown(code = 0x7E, data = byteArrayOf(0x09))),
            RedmiConfigUpdate.parse(hex("03 00 7e 09"), isNotification = false),
        )

        val posUpdates = RedmiConfigUpdate.parse(hex("03 00 0c 0c"), isNotification = true)
        assertEquals(listOf(RedmiConfigUpdate.EarbudsPosition(RedmiEarbudsPositionFlags(0x0C))), posUpdates)
        val flags = RedmiEarbudsPositionFlags(0x0C)
        assertTrue(flags.leftInCase)
        assertTrue(flags.rightInCase)
        assertFalse(flags.leftWorn)
        assertFalse(flags.rightWorn)
        assertTrue(RedmiEarbudsPositionFlags(0x03).leftWorn)
        assertTrue(RedmiEarbudsPositionFlags(0x03).rightWorn)

        assertEquals(
            listOf(RedmiConfigUpdate.WearingDetection(true)),
            RedmiConfigUpdate.parse(hex("04 00 06 00 00"), isNotification = false),
        )
        assertEquals(
            listOf(RedmiConfigUpdate.WearingDetection(false)),
            RedmiConfigUpdate.parse(hex("04 00 06 01 01"), isNotification = false),
        )
    }

    // --- 10,000-Iteration Fixed-Seed Fuzz Test ---

    @Test
    fun fuzzDecoderAndAllParsersTenThousandIterationsWithFixedSeed() {
        val rng = Random(42)
        val capturedBytes = Fixture.ALL_CAPTURED_FRAMES.map { hex(it) }
        val streamingDecoder = RedmiStreamDecoder()

        repeat(10_000) { iteration ->
            val input: ByteArray = when (iteration % 4) {
                // Pure random bytes (0..256 bytes)
                0 -> rng.nextBytes(rng.nextInt(0, 257))
                // Truncated or mutated captured frame
                1 -> {
                    val base = capturedBytes[rng.nextInt(capturedBytes.size)].copyOf()
                    if (base.isNotEmpty() && rng.nextBoolean()) {
                        base[rng.nextInt(base.size)] = rng.nextInt(256).toByte()
                    }
                    val cut = rng.nextInt(0, base.size + 1)
                    base.copyOf(cut)
                }
                // Valid header with random length/body
                2 -> {
                    val bodyLen = rng.nextInt(0, 64)
                    RedmiMessage.HEADER + rng.nextBytes(bodyLen)
                }
                // Mixed garbage + valid frame + trailing garbage
                else -> {
                    val valid = capturedBytes[rng.nextInt(capturedBytes.size)]
                    rng.nextBytes(rng.nextInt(0, 16)) + valid + rng.nextBytes(rng.nextInt(0, 16))
                }
            }

            // Fresh stream decoder
            val freshDecoder = RedmiStreamDecoder()
            val freshMessages = freshDecoder.feed(input)
            for (msg in freshMessages) {
                val encoded = msg.encode()
                assertTrue(encoded.size >= 9)
                assertEquals(RedmiMessage.HEADER[0], encoded[0])
                assertEquals(RedmiMessage.HEADER[1], encoded[1])
                assertEquals(RedmiMessage.HEADER[2], encoded[2])
                assertEquals(RedmiMessage.TRAILER, encoded.last())
            }

            // Persistent streaming decoder (reset periodically to avoid unbounded partial tail interaction)
            if (iteration % 100 == 0) {
                streamingDecoder.reset()
            }
            streamingDecoder.feed(input)

            // Every TLV & payload parser must tolerate arbitrary/truncated bytes without crashing
            val tlv = parseTlv(input)
            assertTrue(tlv.size <= input.size / 2)
            RedmiDeviceInfo.parse(input)
            RedmiStatusUpdate.parse(input)
            RedmiRunInfo.parse(input)
            RedmiConfigUpdate.parse(input, isNotification = false)
            RedmiConfigUpdate.parse(input, isNotification = true)

            // Equalizer code decoders
            if (input.isNotEmpty()) {
                val gain = RedmiEqualizerCurve.gainForCode(input[0])
                if (gain != null) {
                    assertTrue(gain in RedmiEqualizerCurve.GAIN_RANGE)
                }
            }
            val curve = RedmiEqualizerCurve.fromLevelCodes(input)
            if (curve != null) {
                assertEquals(10, curve.gains.size)
                assertTrue(curve.gains.all { it in RedmiEqualizerCurve.GAIN_RANGE })
            }
        }
    }
}
