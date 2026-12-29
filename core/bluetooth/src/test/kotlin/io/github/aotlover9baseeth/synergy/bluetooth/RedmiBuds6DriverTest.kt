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
package io.github.aotlover9baseeth.synergy.bluetooth

import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiAmbientSoundMode
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiAuth
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiConfigCode
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiEqualizerCurve
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiEqualizerPreset
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiFrame
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiMessage
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiMessageType
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiOpcode
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiStreamDecoder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RedmiBuds6DriverTest {

    private class FakeByteStreamTransport(
        override val serviceUuid: String? = UuidDirectory.XIAOMI_MIWEAR_UUID,
        private val onWrite: (FakeByteStreamTransport, RedmiMessage, ByteArray) -> Unit = { _, _, _ -> },
    ) : ByteStreamTransport {
        override var isOpen: Boolean = true
            private set

        private val incoming = Channel<ByteArray>(Channel.UNLIMITED)
        private val txDecoder = RedmiStreamDecoder()
        private var remainder = ByteArray(0)

        val writtenFrames: MutableList<ByteArray> = mutableListOf()

        fun pushIncoming(bytes: ByteArray) {
            incoming.trySend(bytes)
        }

        override suspend fun write(bytes: ByteArray) {
            check(isOpen) { "Transport is closed" }
            val copy = bytes.copyOf()
            writtenFrames.add(copy)
            for (msg in txDecoder.feed(copy)) {
                onWrite(this, msg, copy)
            }
        }

        override suspend fun read(buffer: ByteArray): Int {
            while (remainder.isEmpty()) {
                val next = incoming.receiveCatching().getOrNull() ?: return -1
                if (next.isNotEmpty()) {
                    remainder = next
                }
            }
            val count = minOf(buffer.size, remainder.size)
            remainder.copyInto(buffer, destinationOffset = 0, startIndex = 0, endIndex = count)
            remainder = if (count < remainder.size) {
                remainder.copyOfRange(count, remainder.size)
            } else {
                ByteArray(0)
            }
            return count
        }

        override fun close() {
            isOpen = false
            incoming.close()
        }
    }

    private fun hex(string: String): ByteArray {
        val digits = string.filter { !it.isWhitespace() }
        require(digits.length % 2 == 0) { "Odd hex length: $string" }
        return ByteArray(digits.length / 2) { i ->
            digits.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun buildResponseFrame(
        opcode: RedmiOpcode,
        sequence: Byte,
        status: Byte = 0x00,
        payload: ByteArray = ByteArray(0),
    ): ByteArray {
        val length = payload.size + 2
        val out = ByteArray(payload.size + 10)
        out[0] = RedmiMessage.HEADER[0]
        out[1] = RedmiMessage.HEADER[1]
        out[2] = RedmiMessage.HEADER[2]
        out[3] = RedmiMessageType.Response.code
        out[4] = opcode.code
        out[5] = ((length ushr 8) and 0xFF).toByte()
        out[6] = (length and 0xFF).toByte()
        out[7] = status
        out[8] = sequence
        payload.copyInto(out, destinationOffset = 9)
        out[out.size - 1] = RedmiMessage.TRAILER
        return out
    }

    private fun encodeCurveGetConfigPayload(gains: List<Int>): ByteArray {
        val bytes = mutableListOf<Byte>(0x00, 0x00, 0x37, 0x05, 0x00, 0x01, 0x00, 0x00, 0x00, 0x0A)
        gains.forEachIndexed { index, gain ->
            val freq = RedmiEqualizerCurve.BAND_FREQUENCIES[index]
            bytes.add(((freq ushr 8) and 0xFF).toByte())
            bytes.add((freq and 0xFF).toByte())
            bytes.add(RedmiEqualizerCurve.levelCode(gain))
        }
        bytes[0] = (bytes.size - 1).toByte()
        return bytes.toByteArray()
    }

    private fun createHandshakedSession(
        testScheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
        logSink: ProtocolLogSink = ProtocolLogSink { _, _, _, _ -> },
        customOnWrite: (FakeByteStreamTransport, RedmiMessage, ByteArray) -> Unit = { _, _, _ -> },
    ): Pair<RedmiBuds6Session, FakeByteStreamTransport> {
        val phoneChallenge = hex("67c6697351ff4aec29cdbaabf2fbe346")
        val earbudsChallenge = ByteArray(16)
        val deviceFacts = DeviceFacts(
            id = "bt_redmi_buds_6_test",
            name = "Redmi Buds 6",
            kind = DeviceKind.EARBUDS,
            serviceUuids = setOf(UuidDirectory.XIAOMI_MIWEAR_UUID),
        )

        val transport = FakeByteStreamTransport { fake, msg, raw ->
            when {
                msg.type == RedmiMessageType.PhoneRequest && msg.opcode == RedmiOpcode.AuthChallenge -> {
                    val challenge = msg.payload.copyOfRange(1, 1 + RedmiAuth.BLOCK_SIZE)
                    val answer = RedmiAuth.computeResponse(challenge)
                    fake.pushIncoming(
                        buildResponseFrame(
                            opcode = RedmiOpcode.AuthChallenge,
                            sequence = msg.sequence,
                            payload = byteArrayOf(0x01) + answer,
                        ),
                    )
                }

                msg.type == RedmiMessageType.PhoneRequest && msg.opcode == RedmiOpcode.AuthConfirm -> {
                    fake.pushIncoming(
                        buildResponseFrame(
                            opcode = RedmiOpcode.AuthConfirm,
                            sequence = msg.sequence,
                            payload = byteArrayOf(0x01),
                        ),
                    )
                    fake.pushIncoming(
                        RedmiMessage(
                            type = RedmiMessageType.EarbudsRequest,
                            opcode = RedmiOpcode.AuthChallenge,
                            sequence = 0x5D,
                            payload = byteArrayOf(0x01) + earbudsChallenge,
                        ).encode(),
                    )
                }

                msg.type == RedmiMessageType.Response && msg.opcode == RedmiOpcode.AuthChallenge -> {
                    fake.pushIncoming(
                        RedmiMessage(
                            type = RedmiMessageType.EarbudsRequest,
                            opcode = RedmiOpcode.AuthConfirm,
                            sequence = 0x5E,
                            payload = byteArrayOf(0x01, 0x00),
                        ).encode(),
                    )
                }

                else -> customOnWrite(fake, msg, raw)
            }
        }

        val session = RedmiBuds6Session(
            deviceFacts = deviceFacts,
            transport = transport,
            logSink = logSink,
            dispatcher = StandardTestDispatcher(testScheduler),
            commandTimeoutMs = 2_000L,
            randomChallenge = { phoneChallenge },
            clockEpochMs = { 1_700_000_000_000L },
        )
        return session to transport
    }

    // --- Matching & UUID Ordering ---

    @Test
    fun driverMetadataMatchesSpecAndCandidateUuidOrder() {
        val driver = RedmiBuds6Driver()

        assertEquals("redmi-buds6", driver.id)
        assertEquals(SupportStatus.BETA, driver.status)
        assertEquals(
            listOf(
                UuidDirectory.XIAOMI_MIWEAR_UUID,
                UuidDirectory.XIAOMI_FD2D_UUID,
                UuidDirectory.SPP_UUID,
            ),
            RedmiBuds6Driver.CANDIDATE_SERVICE_UUIDS,
        )
    }

    @Test
    fun matchScoresExactFamilyAndNone() {
        val driver = RedmiBuds6Driver()

        assertEquals(
            MatchScore.EXACT,
            driver.match(DeviceFacts("id1", "Redmi Buds 6", DeviceKind.EARBUDS)),
        )
        assertEquals(
            MatchScore.EXACT,
            driver.match(DeviceFacts("id2", "Redmi Buds 6 Pro", DeviceKind.EARBUDS)),
        )
        assertEquals(
            MatchScore.EXACT,
            driver.match(DeviceFacts("id3", "redmi buds 6 play", DeviceKind.EARBUDS)),
        )
        assertEquals(
            MatchScore.FAMILY,
            driver.match(DeviceFacts("id4", "Redmi Buds 5", DeviceKind.EARBUDS)),
        )
        assertEquals(
            MatchScore.FAMILY,
            driver.match(DeviceFacts("id5", "Xiaomi Buds 5 Pro", DeviceKind.EARBUDS)),
        )
        assertEquals(
            MatchScore.FAMILY,
            driver.match(
                DeviceFacts(
                    "id6",
                    "Unknown Buds",
                    DeviceKind.EARBUDS,
                    setOf("DF21FE2C-2515-4FDB-8886-F12C4D67927C"),
                ),
            ),
        )
        assertEquals(
            MatchScore.FAMILY,
            driver.match(
                DeviceFacts(
                    "id7",
                    null,
                    DeviceKind.EARBUDS,
                    setOf("FD2D"),
                ),
            ),
        )
        assertEquals(
            MatchScore.NONE,
            driver.match(
                DeviceFacts(
                    "id8",
                    "Galaxy Buds2",
                    DeviceKind.EARBUDS,
                    setOf(UuidDirectory.SPP_UUID),
                ),
            ),
        )
    }

    @Test
    fun openWithNonByteStreamTransportReturnsClosedErrorSession() = runTest {
        val driver = RedmiBuds6Driver()
        var closedCalled = false
        val nonStreamTransport = object : Transport {
            override fun close() {
                closedCalled = true
            }
        }
        val session = driver.open(
            DeviceFacts("id1", "Redmi Buds 6", DeviceKind.EARBUDS),
            nonStreamTransport,
        )

        assertFalse(session.state.value.isConnected)
        assertNotNull(session.state.value.lastError)
        assertTrue(session.capabilities.value.isEmpty())
        assertEquals(CommandResult.NotConnected, session.send(DeviceCommand.SetNoiseMode(NoiseMode.OFF)))
        session.close()
        assertTrue(closedCalled)
    }

    // --- 4-Step SAFER+ Handshake & Initial Fetch ---

    @Test
    fun performsFourStepSaferPlusHandshakeAndPopulatesInitialState() = runTest {
        val deviceInfoPayload = hex(
            "0d005245444d49204275647320360501520252020407dede4f",
        )
        val eqCurvePayload = encodeCurveGetConfigPayload(RedmiEqualizerCurve.BASS_BOOST_GAINS)
        val loggedEntries = mutableListOf<DiagnosticLogEntry>()

        val (session, transport) = createHandshakedSession(
            testScheduler = testScheduler,
            logSink = ProtocolLogSink { level, tag, message, deviceId ->
                loggedEntries.add(DiagnosticLogEntry(0L, level, tag, message, deviceId))
            },
        ) { fake, msg, _ ->
            if (msg.type == RedmiMessageType.PhoneRequest) {
                when (msg.opcode) {
                    RedmiOpcode.GetDeviceInfo -> fake.pushIncoming(
                        buildResponseFrame(RedmiOpcode.GetDeviceInfo, msg.sequence, payload = deviceInfoPayload),
                    )
                    RedmiOpcode.GetDeviceRunInfo -> fake.pushIncoming(
                        buildResponseFrame(
                            RedmiOpcode.GetDeviceRunInfo,
                            msg.sequence,
                            payload = hex("02 09 01 02 0a 00"),
                        ),
                    )
                    RedmiOpcode.GetConfig -> when (msg.payload.getOrNull(1)) {
                        RedmiConfigCode.EQUALIZER_PRESET.rawValue -> fake.pushIncoming(
                            buildResponseFrame(RedmiOpcode.GetConfig, msg.sequence, payload = hex("03 00 07 05")),
                        )
                        RedmiConfigCode.EFFECT_STRENGTH.rawValue -> fake.pushIncoming(
                            buildResponseFrame(
                                RedmiOpcode.GetConfig,
                                msg.sequence,
                                payload = hex("04 00 0b 01 02 04 00 0b 02 01"),
                            ),
                        )
                        RedmiConfigCode.EAR_DETECTION.rawValue -> fake.pushIncoming(
                            buildResponseFrame(RedmiOpcode.GetConfig, msg.sequence, payload = hex("04 00 06 00 00")),
                        )
                        RedmiConfigCode.EQUALIZER_CURVE.rawValue -> fake.pushIncoming(
                            buildResponseFrame(RedmiOpcode.GetConfig, msg.sequence, payload = eqCurvePayload),
                        )
                    }
                    else -> Unit
                }
            }
        }

        try {
            advanceUntilIdle()

            // Verify 4-step handshake frames + 6 initial info/config requests were sent in order.
            val txDecoder = RedmiStreamDecoder()
            val txMessages = transport.writtenFrames.flatMap { txDecoder.feed(it) }
            assertEquals(10, txMessages.size)

            // 1. Phone AuthChallenge
            assertEquals(RedmiMessageType.PhoneRequest, txMessages[0].type)
            assertEquals(RedmiOpcode.AuthChallenge, txMessages[0].opcode)
            assertArrayEquals(
                byteArrayOf(0x01) + hex("67c6697351ff4aec29cdbaabf2fbe346"),
                txMessages[0].payload,
            )

            // 2. Phone AuthConfirm
            assertEquals(RedmiMessageType.PhoneRequest, txMessages[1].type)
            assertEquals(RedmiOpcode.AuthConfirm, txMessages[1].opcode)

            // 3. Phone AuthChallenge Response (SAFER+ answer to all-zero earbuds challenge)
            assertEquals(RedmiMessageType.Response, txMessages[2].type)
            assertEquals(RedmiOpcode.AuthChallenge, txMessages[2].opcode)
            assertEquals(0x5D.toByte(), txMessages[2].sequence)
            assertArrayEquals(
                byteArrayOf(0x01) + hex("bca5905bc849392e7bf9fdcdc570ef77"),
                txMessages[2].payload,
            )

            // 4. Phone AuthConfirm Reply
            assertEquals(RedmiMessageType.Response, txMessages[3].type)
            assertEquals(RedmiOpcode.AuthConfirm, txMessages[3].opcode)
            assertEquals(0x5E.toByte(), txMessages[3].sequence)
            assertArrayEquals(byteArrayOf(0x01), txMessages[3].payload)

            // 5-10. Initial requests: DeviceInfo, RunInfo, 4 ConfigCodes
            assertEquals(
                listOf(
                    RedmiOpcode.GetDeviceInfo,
                    RedmiOpcode.GetDeviceRunInfo,
                    RedmiOpcode.GetConfig,
                    RedmiOpcode.GetConfig,
                    RedmiOpcode.GetConfig,
                    RedmiOpcode.GetConfig,
                ),
                txMessages.drop(4).map { it.opcode },
            )

            val state = session.state.value
            assertTrue(state.isConnected)
            assertEquals("5.2.0.2", state.firmwareVersion)
            assertEquals(94, state.battery.leftPercent)
            assertEquals(true, state.battery.isChargingLeft)
            assertEquals(94, state.battery.rightPercent)
            assertEquals(true, state.battery.isChargingRight)
            assertEquals(79, state.battery.casePercent)
            assertEquals(false, state.battery.isChargingCase)
            assertEquals(NoiseMode.NOISE_CANCELLING, state.noiseMode)
            assertEquals(2, state.ancStrength)
            assertEquals(1, state.transparencyStrength)
            assertEquals(true, state.wearDetectionEnabled)
            assertEquals("builtin_bass_boost", state.deviceEqPresetId)
            assertEquals(RedmiEqualizerPreset.BASS.rawValue.toInt(), state.deviceEqPresetCode)
            assertEquals(true, state.deviceEqEnabled)
            assertEquals(
                RedmiEqualizerCurve.BASS_BOOST_GAINS.map { it.toFloat() },
                state.deviceEqCustomGainsDb,
            )

            val caps = session.capabilities.value
            assertEquals(
                setOf(
                    Capability.BATTERY_LEFT_RIGHT,
                    Capability.BATTERY_CASE,
                    Capability.CHARGING_STATE,
                    Capability.FIRMWARE_VERSION,
                    Capability.NOISE_CONTROL,
                    Capability.ANC_STRENGTH,
                    Capability.TRANSPARENCY_STRENGTH,
                    Capability.WEAR_DETECTION,
                    Capability.DEVICE_EQ_PRESETS,
                    Capability.DEVICE_EQ_CUSTOM,
                    Capability.FIND_DEVICE,
                ),
                caps,
            )
            assertTrue(loggedEntries.any { it.level == DiagnosticLevel.DEBUG && it.tag == "RedmiBuds6" })
        } finally {
            session.close()
        }
    }

    @Test
    fun batteryCaseCapabilityOmittedWhenCaseReadingIsUnavailable() = runTest {
        val (session, _) = createHandshakedSession(testScheduler) { fake, msg, _ ->
            if (msg.type == RedmiMessageType.PhoneRequest && msg.opcode == RedmiOpcode.GetDeviceInfo) {
                // Battery TLV: L=95% not charging, R=94% not charging, Case=0xFF (unknown)
                fake.pushIncoming(
                    buildResponseFrame(RedmiOpcode.GetDeviceInfo, msg.sequence, payload = hex("04 07 5f 5e ff")),
                )
            }
        }

        try {
            advanceUntilIdle()

            assertEquals(95, session.state.value.battery.leftPercent)
            assertEquals(94, session.state.value.battery.rightPercent)
            assertNull(session.state.value.battery.casePercent)
            assertTrue(Capability.BATTERY_LEFT_RIGHT in session.capabilities.value)
            assertTrue(Capability.CHARGING_STATE in session.capabilities.value)
            assertFalse(Capability.BATTERY_CASE in session.capabilities.value)
        } finally {
            session.close()
        }
    }

    // --- Auto-ACK on Unsolicited Earbuds Notifications ---

    @Test
    fun autoAcksStatusReportAndConfigNotificationBeforeUpdatingState() = runTest {
        val (session, transport) = createHandshakedSession(testScheduler)
        try {
            advanceUntilIdle()
            val baselineTxCount = transport.writtenFrames.size

            // Push C7 0E (StatusReport: battery 95%, 94%, FF + noise mode TRANSPARENCY)
            transport.pushIncoming(
                RedmiMessage(
                    type = RedmiMessageType.EarbudsNotify,
                    opcode = RedmiOpcode.ReportStatus,
                    sequence = 0x60,
                    payload = hex("04 00 5f 5e ff 02 04 02"),
                ).encode(),
            )
            advanceUntilIdle()

            assertEquals(baselineTxCount + 1, transport.writtenFrames.size)
            assertArrayEquals(
                RedmiFrame.acknowledge(RedmiOpcode.ReportStatus, 0x60),
                transport.writtenFrames[baselineTxCount],
            )
            assertEquals(95, session.state.value.battery.leftPercent)
            assertEquals(94, session.state.value.battery.rightPercent)
            assertNull(session.state.value.battery.casePercent)
            assertEquals(NoiseMode.TRANSPARENCY, session.state.value.noiseMode)

            // Push C7 F4 (NotifyConfig: ANC DEEP + EarbudsPosition leftWorn=true)
            transport.pushIncoming(
                RedmiMessage(
                    type = RedmiMessageType.EarbudsNotify,
                    opcode = RedmiOpcode.NotifyConfig,
                    sequence = 0x71,
                    payload = hex("04 00 0b 01 02 03 00 0c 01"),
                ).encode(),
            )
            advanceUntilIdle()

            assertEquals(baselineTxCount + 2, transport.writtenFrames.size)
            assertArrayEquals(
                RedmiFrame.acknowledge(RedmiOpcode.NotifyConfig, 0x71),
                transport.writtenFrames[baselineTxCount + 1],
            )
            assertEquals(NoiseMode.NOISE_CANCELLING, session.state.value.noiseMode)
            assertEquals(2, session.state.value.ancStrength)
            assertEquals(true, session.state.value.wearDetected)
        } finally {
            session.close()
        }
    }

    // --- Custom 10-Band EQ & Standard Commands ---

    @Test
    fun customTenBandEqWritesCurvePayloadAndSelectsCustomPreset() = runTest {
        val sentSetConfigPayloads = mutableListOf<ByteArray>()
        val (session, _) = createHandshakedSession(testScheduler) { fake, msg, _ ->
            if (msg.type == RedmiMessageType.PhoneRequest && msg.opcode == RedmiOpcode.SetConfig) {
                sentSetConfigPayloads.add(msg.payload)
                fake.pushIncoming(buildResponseFrame(RedmiOpcode.SetConfig, msg.sequence))
            }
        }

        try {
            advanceUntilIdle()
            val gains = listOf(2f, 1f, 0f, -1f, -2f, 0f, 3f, 4f, 2f, -3f)
            val result = session.send(
                DeviceCommand.SetDeviceEq(
                    presetId = null,
                    gainsDb = gains,
                    enabled = true,
                ),
            )

            assertEquals(CommandResult.Success, result)
            assertEquals(2, sentSetConfigPayloads.size)

            val expectedCurve = RedmiEqualizerCurve.fromGains(gains.map { it.toInt() })!!
            assertArrayEquals(expectedCurve.encodePayload(), sentSetConfigPayloads[0])
            assertEquals(RedmiConfigCode.EQUALIZER_CURVE.rawValue, sentSetConfigPayloads[0][2])
            assertArrayEquals(
                byteArrayOf(0x03, 0x00, RedmiConfigCode.EQUALIZER_PRESET.rawValue, RedmiEqualizerPreset.CUSTOM.rawValue),
                sentSetConfigPayloads[1],
            )

            assertEquals("custom", session.state.value.deviceEqPresetId)
            assertEquals(0x0A, session.state.value.deviceEqPresetCode)
            assertEquals(gains, session.state.value.deviceEqCustomGainsDb)
            assertEquals(true, session.state.value.deviceEqEnabled)
            assertTrue(Capability.DEVICE_EQ_CUSTOM in session.capabilities.value)
        } finally {
            session.close()
        }
    }

    @Test
    fun standardCommandsMapToExpectedWireFrames() = runTest {
        val sentMessages = mutableListOf<RedmiMessage>()
        val (session, _) = createHandshakedSession(testScheduler) { fake, msg, _ ->
            if (msg.type == RedmiMessageType.PhoneRequest &&
                (msg.opcode == RedmiOpcode.Anc || msg.opcode == RedmiOpcode.SetConfig)
            ) {
                sentMessages.add(msg)
                fake.pushIncoming(buildResponseFrame(msg.opcode, msg.sequence))
            }
        }

        try {
            advanceUntilIdle()

            assertEquals(CommandResult.Success, session.send(DeviceCommand.SetNoiseMode(NoiseMode.NOISE_CANCELLING)))
            assertEquals(CommandResult.Success, session.send(DeviceCommand.SetAncStrength(2)))
            assertEquals(CommandResult.Success, session.send(DeviceCommand.SetTransparencyStrength(1)))
            assertEquals(CommandResult.Success, session.send(DeviceCommand.SetWearingDetection(true)))
            assertEquals(CommandResult.Success, session.send(DeviceCommand.SetFindDevice(true)))
            assertEquals(CommandResult.Success, session.send(DeviceCommand.SetFindDevice(false)))
            assertEquals(
                CommandResult.Success,
                session.send(DeviceCommand.SetDeviceEq("builtin_vocal", emptyList(), enabled = true)),
            )
            assertEquals(
                CommandResult.Success,
                session.send(DeviceCommand.SetDeviceEq("builtin_flat", emptyList(), enabled = false)),
            )

            assertEquals(9, sentMessages.size)
            assertArrayEquals(byteArrayOf(0x02, 0x04, RedmiAmbientSoundMode.NOISE_CANCELLING.rawValue), sentMessages[0].payload)
            assertArrayEquals(byteArrayOf(0x04, 0x00, 0x0B, 0x01, 0x02), sentMessages[1].payload)
            assertArrayEquals(byteArrayOf(0x04, 0x00, 0x0B, 0x02, 0x01), sentMessages[2].payload)
            assertArrayEquals(byteArrayOf(0x02, 0x06, 0x00), sentMessages[3].payload)
            // FindDevice(true) sends stop-both then start-both
            assertArrayEquals(byteArrayOf(0x04, 0x00, 0x09, 0x00, 0x03), sentMessages[4].payload)
            assertArrayEquals(byteArrayOf(0x04, 0x00, 0x09, 0x01, 0x03), sentMessages[5].payload)
            // FindDevice(false) sends stop-both
            assertArrayEquals(byteArrayOf(0x04, 0x00, 0x09, 0x00, 0x03), sentMessages[6].payload)
            assertArrayEquals(byteArrayOf(0x03, 0x00, 0x07, RedmiEqualizerPreset.VOICE.rawValue), sentMessages[7].payload)
            assertArrayEquals(byteArrayOf(0x03, 0x00, 0x07, RedmiEqualizerPreset.STANDARD.rawValue), sentMessages[8].payload)
        } finally {
            session.close()
        }
    }

    // --- Rejection, Retry & Timeout ---

    @Test
    fun nonZeroStatusReturnsRejectedWithoutRetry() = runTest {
        var commandWrites = 0
        val (session, _) = createHandshakedSession(testScheduler) { fake, msg, _ ->
            if (msg.type == RedmiMessageType.PhoneRequest && msg.opcode == RedmiOpcode.Anc) {
                commandWrites++
                fake.pushIncoming(buildResponseFrame(RedmiOpcode.Anc, msg.sequence, status = 0x01))
            }
        }

        try {
            advanceUntilIdle()
            val result = session.send(DeviceCommand.SetNoiseMode(NoiseMode.OFF))
            assertTrue(result is CommandResult.Rejected)
            assertEquals(1, commandWrites)
            assertNull(session.state.value.noiseMode)
        } finally {
            session.close()
        }
    }

    @Test
    fun timeoutRetriesOnceAndReturnsTimeoutWhenUnanswered() = runTest {
        var ancStrengthWrites = 0
        val (session, _) = createHandshakedSession(testScheduler) { _, msg, _ ->
            if (msg.type == RedmiMessageType.PhoneRequest && msg.opcode == RedmiOpcode.SetConfig) {
                ancStrengthWrites++
                // Intentionally never reply to trigger timeout + 1 retry.
            }
        }

        try {
            advanceUntilIdle()
            val result = session.send(DeviceCommand.SetAncStrength(1))
            assertEquals(CommandResult.Timeout, result)
            assertEquals(2, ancStrengthWrites)
        } finally {
            session.close()
        }
    }

    @Test
    fun timeoutOnFirstAttemptSucceedsOnRetry() = runTest {
        var attempts = 0
        val (session, _) = createHandshakedSession(testScheduler) { fake, msg, _ ->
            if (msg.type == RedmiMessageType.PhoneRequest && msg.opcode == RedmiOpcode.SetConfig) {
                attempts++
                if (attempts == 2) {
                    fake.pushIncoming(buildResponseFrame(RedmiOpcode.SetConfig, msg.sequence, status = 0x00))
                }
            }
        }

        try {
            advanceUntilIdle()
            val result = session.send(DeviceCommand.SetAncStrength(2))
            assertEquals(CommandResult.Success, result)
            assertEquals(2, attempts)
            assertEquals(2, session.state.value.ancStrength)
        } finally {
            session.close()
        }
    }

    // --- Unsupported Commands ---

    @Test
    fun unsupportedCommandsReturnUnsupportedWithoutWritingToTransport() = runTest {
        val (session, transport) = createHandshakedSession(testScheduler)
        try {
            advanceUntilIdle()
            val baselineWrites = transport.writtenFrames.size

            assertTrue(session.send(DeviceCommand.SetNoiseMode(NoiseMode.ADAPTIVE)) is CommandResult.Unsupported)
            assertTrue(session.send(DeviceCommand.SetAmbientVolume(5)) is CommandResult.Unsupported)
            assertTrue(session.send(DeviceCommand.SetTouchLock(true)) is CommandResult.Unsupported)
            assertTrue(session.send(DeviceCommand.SetAncStrength(3)) is CommandResult.Unsupported)
            assertTrue(session.send(DeviceCommand.SetTransparencyStrength(3)) is CommandResult.Unsupported)

            assertEquals(baselineWrites, transport.writtenFrames.size)
        } finally {
            session.close()
        }
    }
}
