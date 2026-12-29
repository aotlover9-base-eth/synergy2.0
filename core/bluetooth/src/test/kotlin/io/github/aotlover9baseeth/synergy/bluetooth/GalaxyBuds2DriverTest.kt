package io.github.aotlover9baseeth.synergy.bluetooth

import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import io.github.aotlover9baseeth.synergy.protocol.galaxy.Buds2Placement
import io.github.aotlover9baseeth.synergy.protocol.galaxy.GalaxyBuds2Codec
import io.github.aotlover9baseeth.synergy.protocol.galaxy.GalaxySppFrame
import io.github.aotlover9baseeth.synergy.protocol.galaxy.GalaxySppMsgType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GalaxyBuds2DriverTest {

    @Test
    fun driverMetadataAndMatching_identifyBuds2AndRejectPro() {
        val driver = GalaxyBuds2Driver()
        assertEquals("galaxy-buds2", driver.id)
        assertEquals(SupportStatus.BETA, driver.status)
        assertEquals(
            listOf(UuidDirectory.SAMSUNG_GALAXY_BUDS2_SPP_UUID, UuidDirectory.SPP_UUID),
            GalaxyBuds2Driver.CANDIDATE_SERVICE_UUIDS,
        )

        assertEquals(
            MatchScore.EXACT,
            driver.match(DeviceFacts("d1", "Galaxy Buds2", DeviceKind.EARBUDS)),
        )
        assertEquals(
            MatchScore.EXACT,
            driver.match(DeviceFacts("d2", "SM-R177", DeviceKind.EARBUDS)),
        )
        assertEquals(
            MatchScore.EXACT,
            driver.match(DeviceFacts("d3", "Buds2", DeviceKind.EARBUDS)),
        )
        assertEquals(
            MatchScore.EXACT,
            driver.match(
                DeviceFacts(
                    id = "d4",
                    name = "My Buds2",
                    kind = DeviceKind.EARBUDS,
                    serviceUuids = setOf(UuidDirectory.SAMSUNG_GALAXY_BUDS2_SPP_UUID),
                ),
            ),
        )
        assertEquals(
            MatchScore.NONE,
            driver.match(
                DeviceFacts(
                    id = "d5",
                    name = "Galaxy Buds2 Pro",
                    kind = DeviceKind.EARBUDS,
                    serviceUuids = setOf(UuidDirectory.SAMSUNG_GALAXY_BUDS2_SPP_UUID),
                ),
            ),
        )
        assertEquals(
            MatchScore.NONE,
            driver.match(DeviceFacts("d6", "Redmi Buds 6", DeviceKind.EARBUDS)),
        )
        assertEquals(
            MatchScore.NONE,
            driver.match(
                DeviceFacts(
                    id = "d7",
                    name = null,
                    kind = DeviceKind.EARBUDS,
                    serviceUuids = setOf(UuidDirectory.SAMSUNG_GALAXY_BUDS2_SPP_UUID),
                ),
            ),
        )
    }

    @Test
    fun openWithNonByteStreamTransport_returnsClosedFailedSession() = runTest {
        val driver = GalaxyBuds2Driver(dispatcher = StandardTestDispatcher(testScheduler))
        var closed = false
        val unsupportedTransport = object : Transport {
            override fun close() {
                closed = true
            }
        }

        val session = driver.open(
            DeviceFacts("d1", "Galaxy Buds2", DeviceKind.EARBUDS),
            unsupportedTransport,
        )

        assertFalse(session.state.value.isConnected)
        assertTrue(session.state.value.lastError?.isNotBlank() == true)
        assertTrue(session.capabilities.value.isEmpty())
        assertEquals(CommandResult.NotConnected, session.send(DeviceCommand.SetNoiseMode(NoiseMode.OFF)))
        assertTrue(closed)
    }

    @Test
    fun openSendsManagerInfoAndParsesSplitExtendedStatusAndFirmwareVersion() = runTest {
        val logs = mutableListOf<DiagnosticLogEntry>()
        val transport = FakeByteStreamTransport()
        val driver = GalaxyBuds2Driver(
            logSink = ProtocolLogSink { level, tag, message, deviceId ->
                logs.add(DiagnosticLogEntry(0L, level, tag, message, deviceId))
            },
            dispatcher = StandardTestDispatcher(testScheduler),
            androidSdkInt = 34,
            clockEpochMs = { 1_700_000_123_000L },
        )

        val session = driver.open(
            DeviceFacts("bt_abc", "Galaxy Buds2", DeviceKind.EARBUDS),
            transport,
        )

        assertEquals(1, transport.writtenFrames.size)
        assertArrayEquals(GalaxyBuds2Codec.managerInfo(34), transport.writtenFrames.first())

        val extendedFrame = GalaxySppFrame.encode(
            id = GalaxyBuds2Codec.MsgId.EXTENDED_STATUS_UPDATED,
            payload = buildExtendedStatusPayload(
                revision = 10,
                batteryLeft = 87,
                batteryRight = 0xFF, // disconnected bud -> null
                placementLeft = Buds2Placement.WEARING,
                placementRight = Buds2Placement.DISCONNECTED,
                batteryCase = 62,
                eqMode = 3, // Dynamic -> builtin_rock
                touchpadLocked = true,
                noiseModeWire = 1, // NOISE_CANCELLING
                ambientVolume = 2,
                chargingBits = (1 shl 4) or (1 shl 0), // left + case charging
            ),
            type = GalaxySppMsgType.RESPONSE,
        )
        val fwFrame = GalaxySppFrame.encode(
            id = GalaxyBuds2Codec.MsgId.FOTA_SW_VERSION,
            payload = "R177XXU0AXA1\u0000".toByteArray(Charsets.US_ASCII),
            type = GalaxySppMsgType.RESPONSE,
        )

        // Split the extended status frame across two chunks and merge the second chunk with firmware frame.
        val splitPoint = 11
        transport.incoming.send(extendedFrame.copyOfRange(0, splitPoint))
        runCurrent()
        transport.incoming.send(
            extendedFrame.copyOfRange(splitPoint, extendedFrame.size) + fwFrame,
        )
        runCurrent()

        val state = session.state.value
        assertTrue(state.isConnected)
        assertEquals(87, state.battery.leftPercent)
        assertNull(state.battery.rightPercent)
        assertEquals(62, state.battery.casePercent)
        assertEquals(true, state.battery.isChargingLeft)
        assertEquals(false, state.battery.isChargingRight)
        assertEquals(true, state.battery.isChargingCase)
        assertEquals(1_700_000_123_000L, state.battery.updatedAtEpochMs)
        assertEquals(true, state.wearDetected)
        assertEquals(NoiseMode.NOISE_CANCELLING, state.noiseMode)
        assertEquals(2, state.ambientVolume)
        assertEquals(2, state.transparencyStrength)
        assertEquals(true, state.touchLocked)
        assertEquals("builtin_rock", state.deviceEqPresetId)
        assertEquals(3, state.deviceEqPresetCode)
        assertEquals(true, state.deviceEqEnabled)
        assertEquals("R177XXU0AXA1", state.firmwareVersion)

        val caps = session.capabilities.value
        assertTrue(Capability.BATTERY_LEFT_RIGHT in caps)
        assertTrue(Capability.BATTERY_CASE in caps)
        assertTrue(Capability.CHARGING_STATE in caps)
        assertTrue(Capability.NOISE_CONTROL in caps)
        assertTrue(Capability.AMBIENT_VOLUME in caps)
        assertTrue(Capability.TRANSPARENCY_STRENGTH in caps)
        assertTrue(Capability.DEVICE_EQ_PRESETS in caps)
        assertTrue(Capability.WEAR_DETECTION in caps)
        assertTrue(Capability.TOUCH_LOCK in caps)
        assertTrue(Capability.FIND_DEVICE in caps)
        assertTrue(Capability.FIRMWARE_VERSION in caps)
        assertFalse(Capability.ANC_STRENGTH in caps)
        assertFalse(Capability.DEVICE_EQ_CUSTOM in caps)

        assertTrue(logs.any { it.level == DiagnosticLevel.DEBUG && it.tag == "GalaxyBuds2" && it.message.startsWith("TX ") })
        assertTrue(logs.any { it.level == DiagnosticLevel.DEBUG && it.tag == "GalaxyBuds2" && it.message.startsWith("RX ") })

        session.close()
    }

    @Test
    fun statusUpdateAndUnsolicitedNotifications_updateBatteryWearNoiseAndAmbient() = runTest {
        val transport = FakeByteStreamTransport()
        val driver = GalaxyBuds2Driver(
            dispatcher = StandardTestDispatcher(testScheduler),
            clockEpochMs = { 5_000L },
        )
        val session = driver.open(DeviceFacts("bt_1", "Galaxy Buds2", DeviceKind.EARBUDS), transport)

        val statusFrame = GalaxySppFrame.encode(
            id = GalaxyBuds2Codec.MsgId.STATUS_UPDATED,
            payload = byteArrayOf(
                10, // revision
                105, // invalid >100 -> null
                45, // right battery
                1, // coupled
                0, // main connection
                ((Buds2Placement.DISCONNECTED.code shl 4) or Buds2Placement.DISCONNECTED.code).toByte(),
                90, // case battery
                0x00, // charging byte
            ),
            type = GalaxySppMsgType.RESPONSE,
        )
        val noiseFrame = GalaxySppFrame.encode(
            id = GalaxyBuds2Codec.MsgId.NOISE_CONTROLS_UPDATE,
            payload = byteArrayOf(0x02), // TRANSPARENCY
            type = GalaxySppMsgType.RESPONSE,
        )
        val ambientFrame = GalaxySppFrame.encode(
            id = GalaxyBuds2Codec.MsgId.AMBIENT_VOLUME,
            payload = byteArrayOf(0x01),
            type = GalaxySppMsgType.RESPONSE,
        )

        transport.incoming.send(statusFrame + noiseFrame + ambientFrame)
        runCurrent()

        val state = session.state.value
        assertNull(state.battery.leftPercent)
        assertEquals(45, state.battery.rightPercent)
        assertEquals(90, state.battery.casePercent)
        assertNull(state.wearDetected)
        assertEquals(NoiseMode.TRANSPARENCY, state.noiseMode)
        assertEquals(1, state.ambientVolume)
        assertEquals(1, state.transparencyStrength)

        session.close()
    }

    @Test
    fun supportedCommandsSendExactFramesAndUpdateStateOnUniversalAck() = runTest {
        val transport = FakeByteStreamTransport()
        val driver = GalaxyBuds2Driver(dispatcher = StandardTestDispatcher(testScheduler))
        val session = driver.open(DeviceFacts("bt_1", "Galaxy Buds2", DeviceKind.EARBUDS), transport)
        runCurrent()

        // 1. SetNoiseMode
        val noiseDeferred = async { session.send(DeviceCommand.SetNoiseMode(NoiseMode.TRANSPARENCY)) }
        runCurrent()
        assertArrayEquals(GalaxyBuds2Codec.setNoiseMode(NoiseMode.TRANSPARENCY), transport.writtenFrames.last())
        transport.incoming.send(ackFrame(GalaxyBuds2Codec.MsgId.NOISE_CONTROLS, 0x02))
        assertEquals(CommandResult.Success, noiseDeferred.await())
        assertEquals(NoiseMode.TRANSPARENCY, session.state.value.noiseMode)

        // 2. SetAmbientVolume
        val ambientDeferred = async { session.send(DeviceCommand.SetAmbientVolume(2)) }
        runCurrent()
        assertArrayEquals(GalaxyBuds2Codec.setAmbientVolume(2), transport.writtenFrames.last())
        transport.incoming.send(ackFrame(GalaxyBuds2Codec.MsgId.AMBIENT_VOLUME, 0x02))
        assertEquals(CommandResult.Success, ambientDeferred.await())
        assertEquals(2, session.state.value.ambientVolume)
        assertEquals(2, session.state.value.transparencyStrength)

        // 3. SetDeviceEq
        val eqDeferred = async {
            session.send(
                DeviceCommand.SetDeviceEq(
                    presetId = "builtin_bass_boost",
                    gainsDb = emptyList(),
                    enabled = true,
                ),
            )
        }
        runCurrent()
        assertArrayEquals(GalaxyBuds2Codec.setEqualizerPreset(1), transport.writtenFrames.last())
        transport.incoming.send(ackFrame(GalaxyBuds2Codec.MsgId.EQUALIZER, 0x01))
        assertEquals(CommandResult.Success, eqDeferred.await())
        assertEquals("builtin_bass_boost", session.state.value.deviceEqPresetId)
        assertEquals(1, session.state.value.deviceEqPresetCode)
        assertTrue(session.state.value.deviceEqEnabled)

        // 4. SetTouchLock
        val lockDeferred = async { session.send(DeviceCommand.SetTouchLock(true)) }
        runCurrent()
        assertArrayEquals(GalaxyBuds2Codec.lockTouchpad(locked = true), transport.writtenFrames.last())
        transport.incoming.send(ackFrame(GalaxyBuds2Codec.MsgId.LOCK_TOUCHPAD, 0x00))
        assertEquals(CommandResult.Success, lockDeferred.await())
        assertEquals(true, session.state.value.touchLocked)

        // 5. SetFindDevice (no UNIVERSAL_ACK expected)
        assertEquals(CommandResult.Success, session.send(DeviceCommand.SetFindDevice(true)))
        assertArrayEquals(GalaxyBuds2Codec.startFindMyEarbuds(), transport.writtenFrames.last())
        assertTrue(session.state.value.isFindDeviceActive)

        assertEquals(CommandResult.Success, session.send(DeviceCommand.SetFindDevice(false)))
        assertArrayEquals(GalaxyBuds2Codec.stopFindMyEarbuds(), transport.writtenFrames.last())
        assertFalse(session.state.value.isFindDeviceActive)

        session.close()
    }

    @Test
    fun timeoutTriggersSingleRetryThenReturnsTimeout() = runTest {
        val transport = FakeByteStreamTransport()
        val driver = GalaxyBuds2Driver(
            dispatcher = StandardTestDispatcher(testScheduler),
            commandTimeoutMs = 1_500L,
        )
        val session = driver.open(DeviceFacts("bt_1", "Galaxy Buds2", DeviceKind.EARBUDS), transport)
        runCurrent()

        val initialWriteCount = transport.writtenFrames.size
        val sendDeferred = async { session.send(DeviceCommand.SetNoiseMode(NoiseMode.NOISE_CANCELLING)) }
        runCurrent()
        assertEquals(initialWriteCount + 1, transport.writtenFrames.size)

        // First timeout triggers retry.
        advanceTimeBy(1_500L)
        runCurrent()
        assertEquals(initialWriteCount + 2, transport.writtenFrames.size)
        assertArrayEquals(
            GalaxyBuds2Codec.setNoiseMode(NoiseMode.NOISE_CANCELLING),
            transport.writtenFrames[initialWriteCount],
        )
        assertArrayEquals(
            GalaxyBuds2Codec.setNoiseMode(NoiseMode.NOISE_CANCELLING),
            transport.writtenFrames[initialWriteCount + 1],
        )

        // Second timeout completes with CommandResult.Timeout and leaves noiseMode unchanged.
        advanceTimeBy(1_500L)
        runCurrent()
        assertEquals(CommandResult.Timeout, sendDeferred.await())
        assertNull(session.state.value.noiseMode)

        session.close()
    }

    @Test
    fun unsupportedCommandsReturnUnsupportedWithoutWritingFrames() = runTest {
        val transport = FakeByteStreamTransport()
        val driver = GalaxyBuds2Driver(dispatcher = StandardTestDispatcher(testScheduler))
        val session = driver.open(DeviceFacts("bt_1", "Galaxy Buds2", DeviceKind.EARBUDS), transport)
        runCurrent()

        val writesAfterOpen = transport.writtenFrames.size

        assertTrue(
            session.send(DeviceCommand.SetNoiseMode(NoiseMode.ADAPTIVE)) is CommandResult.Unsupported,
        )
        assertTrue(
            session.send(DeviceCommand.SetAncStrength(2)) is CommandResult.Unsupported,
        )
        assertTrue(
            session.send(
                DeviceCommand.SetDeviceEq(
                    presetId = null,
                    gainsDb = listOf(1.0f, -1.0f, 0.0f),
                    enabled = true,
                ),
            ) is CommandResult.Unsupported,
        )
        assertTrue(
            session.send(
                DeviceCommand.SetDeviceEq(
                    presetId = "custom_profile",
                    gainsDb = emptyList(),
                    enabled = true,
                ),
            ) is CommandResult.Unsupported,
        )
        assertTrue(
            session.send(DeviceCommand.SetWearingDetection(false)) is CommandResult.Unsupported,
        )

        assertEquals(writesAfterOpen, transport.writtenFrames.size)
        session.close()
    }

    private fun ackFrame(ackedMsgId: Byte, valueByte: Int): ByteArray =
        GalaxySppFrame.encode(
            id = GalaxyBuds2Codec.MsgId.UNIVERSAL_ACK,
            payload = byteArrayOf(ackedMsgId, valueByte.toByte()),
            type = GalaxySppMsgType.RESPONSE,
        )

    private fun buildExtendedStatusPayload(
        revision: Int,
        batteryLeft: Int,
        batteryRight: Int,
        placementLeft: Buds2Placement,
        placementRight: Buds2Placement,
        batteryCase: Int,
        eqMode: Int,
        touchpadLocked: Boolean,
        noiseModeWire: Int,
        ambientVolume: Int,
        nrLevel: Int = 0,
        chargingBits: Int = 0,
    ): ByteArray {
        val payload = ByteArray(37)
        payload[0] = revision.toByte()
        payload[2] = batteryLeft.toByte()
        payload[3] = batteryRight.toByte()
        payload[6] = ((placementLeft.code shl 4) or (placementRight.code and 0x0F)).toByte()
        payload[7] = batteryCase.toByte()
        payload[9] = eqMode.toByte()
        payload[10] = (if (touchpadLocked) 0x00 else 0x80).toByte()
        payload[12] = noiseModeWire.toByte()
        payload[23] = ambientVolume.toByte()
        payload[24] = nrLevel.toByte()
        payload[36] = chargingBits.toByte()
        return payload
    }

    private class FakeByteStreamTransport(
        override val serviceUuid: String? = UuidDirectory.SAMSUNG_GALAXY_BUDS2_SPP_UUID,
    ) : ByteStreamTransport {
        val incoming = Channel<ByteArray>(Channel.UNLIMITED)
        val writtenFrames = mutableListOf<ByteArray>()
        private var open = true

        override val isOpen: Boolean
            get() = open

        override suspend fun write(bytes: ByteArray) {
            check(open) { "Transport is closed" }
            writtenFrames.add(bytes.copyOf())
        }

        override suspend fun read(buffer: ByteArray): Int {
            val chunk = incoming.receiveCatching().getOrNull() ?: return -1
            val count = minOf(buffer.size, chunk.size)
            chunk.copyInto(buffer, destinationOffset = 0, startIndex = 0, endIndex = count)
            return count
        }

        override fun close() {
            open = false
            incoming.close()
        }
    }
}
