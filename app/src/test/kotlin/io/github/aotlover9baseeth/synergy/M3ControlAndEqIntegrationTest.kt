package io.github.aotlover9baseeth.synergy

import io.github.aotlover9baseeth.synergy.audio.AudioEffectAdapterFactory
import io.github.aotlover9baseeth.synergy.audio.AudioEffectSessionAdapter
import io.github.aotlover9baseeth.synergy.audio.PhoneEqBackendKind
import io.github.aotlover9baseeth.synergy.audio.PhoneEqEngine
import io.github.aotlover9baseeth.synergy.audio.PhoneEqParameters
import io.github.aotlover9baseeth.synergy.bluetooth.BatteryStatus
import io.github.aotlover9baseeth.synergy.bluetooth.BluetoothTransportType
import io.github.aotlover9baseeth.synergy.bluetooth.ByteStreamTransport
import io.github.aotlover9baseeth.synergy.bluetooth.ConnectionProfile
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceCommand
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceFacts
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceKind
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceRepository
import io.github.aotlover9baseeth.synergy.bluetooth.DiagnosticLevel
import io.github.aotlover9baseeth.synergy.bluetooth.DiagnosticLogEntry
import io.github.aotlover9baseeth.synergy.bluetooth.DiscoveredBluetoothDevice
import io.github.aotlover9baseeth.synergy.bluetooth.GalaxyBuds2Driver
import io.github.aotlover9baseeth.synergy.bluetooth.MacRedactor
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.bluetooth.ProtocolLogSink
import io.github.aotlover9baseeth.synergy.bluetooth.RedmiBuds6Driver
import io.github.aotlover9baseeth.synergy.bluetooth.UuidDirectory
import io.github.aotlover9baseeth.synergy.data.AppSettingsState
import io.github.aotlover9baseeth.synergy.data.AppSettingsStore
import io.github.aotlover9baseeth.synergy.data.DemoDeviceRepository
import io.github.aotlover9baseeth.synergy.data.HybridDeviceRepository
import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import io.github.aotlover9baseeth.synergy.protocol.galaxy.GalaxyBuds2Codec
import io.github.aotlover9baseeth.synergy.protocol.galaxy.GalaxySppFrame
import io.github.aotlover9baseeth.synergy.protocol.galaxy.GalaxySppMsgType
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiAuth
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiFrame
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiMessage
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiMessageType
import io.github.aotlover9baseeth.synergy.protocol.redmi.RedmiOpcode
import io.github.aotlover9baseeth.synergy.ui.state.DeviceDetailViewModel
import io.github.aotlover9baseeth.synergy.ui.state.EqEngineTarget
import io.github.aotlover9baseeth.synergy.ui.state.EqualizerViewModel
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class M3ControlAndEqIntegrationTest {

    @Test
    fun phoneEqEngine_receivesBandPreampBypassBassBoostVirtualizerAndSessionZeroFromViewModel() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            Dispatchers.setMain(dispatcher)
            val repoScope = CoroutineScope(SupervisorJob() + dispatcher)
            try {
                val createdAdapters = linkedMapOf<Int, RecordingAudioEffectAdapter>()
                val factory = AudioEffectAdapterFactory { sessionId ->
                    val adapter = RecordingAudioEffectAdapter(sessionId)
                    createdAdapters[sessionId] = adapter
                    Result.success(adapter)
                }
                val engine = PhoneEqEngine(context = null, adapterFactory = factory).apply { start() }
                engine.onAudioSessionOpened(42, "com.example.music")

                val settingsStore = AppSettingsStore(AppSettingsState(demoModeEnabled = false))
                val liveRepo = RecordingLiveDeviceRepository()
                val hybrid = HybridDeviceRepository(
                    demoRepository = DemoDeviceRepository(),
                    liveRepository = liveRepo,
                    settingsStore = settingsStore,
                    scope = repoScope,
                )
                val vm = EqualizerViewModel(
                    deviceId = LIVE_BUDS_ID,
                    repo = hybrid,
                    preferencesStore = null,
                    phoneEqEngine = engine,
                )
                advanceUntilIdle()

                vm.setBandGain(0, 6.0f)
                vm.setManualPreampDb(-3.5f)
                vm.setBassBoostPercent(45f)
                vm.setVirtualizerPercent(60f)
                vm.toggleBypass()
                advanceUntilIdle()

                val session42 = createdAdapters[42]
                assertNotNull(session42)
                val lastParams = session42!!.history.last()
                assertEquals(6.0f, lastParams.gainsDb[0], 0.001f)
                assertEquals(-3.5f, lastParams.preampDb, 0.001f)
                assertEquals(45f, lastParams.bassBoostPercent, 0.001f)
                assertEquals(60f, lastParams.virtualizerPercent, 0.001f)
                assertTrue(lastParams.bypassed)
                assertTrue(vm.uiState.value.bassBoostSupported)
                assertTrue(vm.uiState.value.virtualizerSupported)
                assertTrue(vm.uiState.value.phoneBackendStatus.contains("DYNAMICS_PROCESSING"))

                // Closing real session and enabling session 0 fallback attaches session 0 cleanly
                engine.onAudioSessionClosed(42)
                vm.setAllowSessionZeroFallback(true)
                advanceUntilIdle()

                assertNotNull(createdAdapters[0])
                assertTrue(vm.uiState.value.allowSessionZeroFallback)
                assertEquals(
                    45f,
                    createdAdapters[0]!!.history.last().bassBoostPercent,
                    0.001f,
                )

                vm.setAllowSessionZeroFallback(false)
                engine.close()
            } finally {
                repoScope.cancel()
                Dispatchers.resetMain()
            }
        }

    @Test
    fun equalizerViewModel_liveMode_dispatchesDeviceEqToHybridAndLiveRepo() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repoScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val settingsStore = AppSettingsStore(AppSettingsState(demoModeEnabled = false))
            val liveRepo = RecordingLiveDeviceRepository()
            val hybrid = HybridDeviceRepository(
                demoRepository = DemoDeviceRepository(),
                liveRepository = liveRepo,
                settingsStore = settingsStore,
                scope = repoScope,
            )
            val vm = EqualizerViewModel(
                deviceId = LIVE_BUDS_ID,
                repo = hybrid,
            )
            advanceUntilIdle()

            vm.selectTarget(EqEngineTarget.DEVICE)
            vm.selectPreset("builtin_bass_boost")
            vm.setBandGain(2, 4.0f)
            advanceUntilIdle()

            val sentDeviceEqCommands = liveRepo.recordedCommands
                .filterIsInstance<DeviceCommand.SetDeviceEq>()
            assertTrue(sentDeviceEqCommands.size >= 2)
            assertEquals("builtin_bass_boost", sentDeviceEqCommands[0].presetId)
            assertTrue(sentDeviceEqCommands[0].enabled)
            val lastCustom = sentDeviceEqCommands.last()
            assertEquals(null, lastCustom.presetId)
            assertEquals(4.0f, lastCustom.gainsDb[2], 0.001f)
            assertTrue(lastCustom.enabled)
        } finally {
            repoScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun deviceDetailViewModel_liveMode_dispatchesStopFindWearingDetectionAndRetryConnect() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repoScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val settingsStore = AppSettingsStore(AppSettingsState(demoModeEnabled = false))
            val liveRepo = RecordingLiveDeviceRepository()
            val hybrid = HybridDeviceRepository(
                demoRepository = DemoDeviceRepository(),
                liveRepository = liveRepo,
                settingsStore = settingsStore,
                scope = repoScope,
            )
            val vm = DeviceDetailViewModel(
                deviceId = LIVE_BUDS_ID,
                repo = hybrid,
            )
            advanceUntilIdle()

            vm.stopFindDevice()
            vm.setWearingDetection(false)
            vm.retryVendorSession()
            advanceUntilIdle()

            assertTrue(
                liveRepo.recordedCommands.any { it == DeviceCommand.SetFindDevice(active = false) },
            )
            assertTrue(
                liveRepo.recordedCommands.any { it == DeviceCommand.SetWearingDetection(enabled = false) },
            )
            assertEquals(1, liveRepo.connectCallCount)
        } finally {
            repoScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun endToEnd_galaxyAndRedmiDriverSessions_produceRedactedHexDiagnosticLogs() = runTest {
        val logs = mutableListOf<DiagnosticLogEntry>()
        val sink = ProtocolLogSink { level, tag, message, deviceId ->
            logs.add(
                DiagnosticLogEntry(
                    timestampEpochMs = 1L,
                    level = level,
                    tag = tag,
                    message = message,
                    deviceId = deviceId,
                ),
            )
        }

        // 1) Galaxy Buds2 session with in-memory stream transport
        val galaxyTransport = ScriptedStreamTransport(UuidDirectory.SAMSUNG_GALAXY_BUDS2_SPP_UUID)
        val galaxyDriver = GalaxyBuds2Driver(
            logSink = sink,
            dispatcher = UnconfinedTestDispatcherIfAvailable(testScheduler),
        )
        val galaxyFacts = DeviceFacts(
            id = "buds2-test",
            name = "Galaxy Buds2",
            kind = DeviceKind.EARBUDS,
            serviceUuids = setOf(UuidDirectory.SAMSUNG_GALAXY_BUDS2_SPP_UUID),
        )
        val galaxySession = galaxyDriver.open(galaxyFacts, galaxyTransport)

        val extPayload = ByteArray(37).apply {
            this[0] = 10
            this[2] = 90
            this[3] = 85
            this[6] = 0x12
            this[7] = 60
            this[9] = 1
            this[10] = 0x80.toByte()
            this[12] = 1 // ANC
            this[23] = 2
            this[24] = 1
            this[36] = 0x01 // case charging
        }
        galaxyTransport.pushIncoming(
            GalaxySppFrame.encode(GalaxyBuds2Codec.MsgId.EXTENDED_STATUS_UPDATED, extPayload),
        )
        val noiseAck = GalaxySppFrame.encode(
            GalaxyBuds2Codec.MsgId.UNIVERSAL_ACK,
            byteArrayOf(GalaxyBuds2Codec.MsgId.NOISE_CONTROLS, 0x01),
            type = GalaxySppMsgType.RESPONSE,
        )
        galaxyTransport.onWrite = { frame ->
            val decoded = GalaxySppFrame.decode(frame)
            if (decoded?.id == GalaxyBuds2Codec.MsgId.NOISE_CONTROLS) {
                galaxyTransport.pushIncoming(noiseAck)
            }
        }
        assertEquals(CommandResult.Success, galaxySession.send(DeviceCommand.SetNoiseMode(NoiseMode.NOISE_CANCELLING)))
        assertEquals(NoiseMode.NOISE_CANCELLING, galaxySession.state.value.noiseMode)
        assertEquals(90, galaxySession.state.value.battery.leftPercent)
        galaxySession.close()

        // 2) Redmi Buds 6 handshake check via RedmiBuds6Driver
        val redmiTransport = ScriptedStreamTransport(UuidDirectory.XIAOMI_MIWEAR_UUID)
        val zeroChallenge = ByteArray(16) { 0 }
        val redmiDriver = RedmiBuds6Driver(
            logSink = sink,
            dispatcher = StandardTestDispatcher(testScheduler),
            randomChallenge = { zeroChallenge },
        )
        val redmiSession = redmiDriver.open(
            DeviceFacts(
                id = "redmi6-test",
                name = "Redmi Buds 6",
                kind = DeviceKind.EARBUDS,
                serviceUuids = setOf(UuidDirectory.XIAOMI_MIWEAR_UUID),
            ),
            redmiTransport,
        )
        redmiTransport.pushIncoming(
            RedmiFrame.encode(
                type = RedmiMessageType.Response,
                opcode = RedmiOpcode.AuthChallenge,
                sequence = 0,
                payload = byteArrayOf(0x01, 0x02),
                status = 0x00,
            ),
        )
        redmiTransport.pushIncoming(
            RedmiMessage(
                type = RedmiMessageType.EarbudsRequest,
                opcode = RedmiOpcode.AuthChallenge,
                sequence = 1,
                payload = byteArrayOf(0x01) + zeroChallenge,
            ).encode(),
        )
        redmiTransport.pushIncoming(
            RedmiMessage(
                type = RedmiMessageType.EarbudsRequest,
                opcode = RedmiOpcode.AuthConfirm,
                sequence = 2,
                payload = byteArrayOf(0x01),
            ).encode(),
        )
        advanceUntilIdle()
        redmiSession.close()

        assertTrue(logs.isNotEmpty())
        assertTrue(logs.any { it.tag == "GalaxyBuds2" && it.message.contains("FD ") })
        assertTrue(logs.any { it.tag == "RedmiBuds6" && it.message.contains("FE DC BA") })
        assertFalse(logs.any { MacRedactor.redactLogs(it.message) != it.message })
    }

    private fun UnconfinedTestDispatcherIfAvailable(scheduler: TestCoroutineScheduler) =
        StandardTestDispatcher(scheduler)

    private class RecordingAudioEffectAdapter(
        override val audioSessionId: Int,
    ) : AudioEffectSessionAdapter {
        override val backendKind: PhoneEqBackendKind = PhoneEqBackendKind.DYNAMICS_PROCESSING
        override val bassBoostSupported: Boolean = true
        override val virtualizerSupported: Boolean = true
        val history = mutableListOf<PhoneEqParameters>()

        override fun apply(parameters: PhoneEqParameters): Result<Unit> {
            history.add(parameters)
            return Result.success(Unit)
        }

        override fun close() = Unit
    }

    private class ScriptedStreamTransport(
        override val serviceUuid: String?,
    ) : ByteStreamTransport {
        private val incoming = Channel<ByteArray>(Channel.UNLIMITED)
        private var remainder = ByteArray(0)
        private var remainderOffset = 0
        @Volatile
        override var isOpen: Boolean = true
        var onWrite: ((ByteArray) -> Unit)? = null

        fun pushIncoming(bytes: ByteArray) {
            incoming.trySend(bytes)
        }

        override suspend fun write(bytes: ByteArray) {
            if (!isOpen) throw IOException("Closed")
            onWrite?.invoke(bytes)
        }

        override suspend fun read(buffer: ByteArray): Int {
            while (remainderOffset >= remainder.size) {
                val next = incoming.receiveCatching().getOrNull() ?: return -1
                if (next.isNotEmpty()) {
                    remainder = next
                    remainderOffset = 0
                }
            }
            val count = minOf(buffer.size, remainder.size - remainderOffset)
            remainder.copyInto(buffer, destinationOffset = 0, startIndex = remainderOffset, endIndex = remainderOffset + count)
            remainderOffset += count
            return count
        }

        override fun close() {
            isOpen = false
            incoming.close()
        }
    }

    private class RecordingLiveDeviceRepository : DeviceRepository {
        private val device = ManagedDevice(
            id = LIVE_BUDS_ID,
            name = "Redmi Buds 6 Live",
            kind = DeviceKind.EARBUDS,
            supportStatus = SupportStatus.BETA,
            driverId = "redmi-buds6",
            isConnected = true,
            connectionProfile = ConnectionProfile(
                transportType = BluetoothTransportType.DUAL,
                isA2dpConnected = true,
                isHfpConnected = true,
            ),
            battery = BatteryStatus(leftPercent = 85, rightPercent = 80, casePercent = 55),
            noiseMode = NoiseMode.OFF,
            capabilities = setOf(
                Capability.BATTERY_LEFT_RIGHT,
                Capability.BATTERY_CASE,
                Capability.NOISE_CONTROL,
                Capability.DEVICE_EQ_PRESETS,
                Capability.DEVICE_EQ_CUSTOM,
                Capability.WEAR_DETECTION,
                Capability.FIND_DEVICE,
            ),
        )

        private val _managedDevices = MutableStateFlow(listOf(device))
        override val managedDevices: StateFlow<List<ManagedDevice>> = _managedDevices.asStateFlow()

        private val _activeDevice = MutableStateFlow<ManagedDevice?>(device)
        override val activeDevice: StateFlow<ManagedDevice?> = _activeDevice.asStateFlow()

        override val discoveredDevices: StateFlow<List<DiscoveredBluetoothDevice>> =
            MutableStateFlow<List<DiscoveredBluetoothDevice>>(emptyList()).asStateFlow()

        override val diagnosticLogs: StateFlow<List<DiagnosticLogEntry>> =
            MutableStateFlow<List<DiagnosticLogEntry>>(emptyList()).asStateFlow()

        val recordedCommands = mutableListOf<DeviceCommand>()
        var connectCallCount: Int = 0

        override suspend fun refreshDevices() = Unit

        override suspend fun selectActiveDevice(deviceId: String): CommandResult = CommandResult.Success

        override suspend fun connect(deviceId: String): CommandResult {
            connectCallCount += 1
            return CommandResult.Success
        }

        override suspend fun disconnect(deviceId: String): CommandResult = CommandResult.Success

        override suspend fun setNoiseMode(deviceId: String, mode: NoiseMode): CommandResult =
            sendCommand(deviceId, DeviceCommand.SetNoiseMode(mode))

        override suspend fun setAncStrength(deviceId: String, level: Int): CommandResult =
            sendCommand(deviceId, DeviceCommand.SetAncStrength(level))

        override suspend fun setTransparencyStrength(deviceId: String, level: Int): CommandResult =
            sendCommand(deviceId, DeviceCommand.SetTransparencyStrength(level))

        override suspend fun setAmbientVolume(deviceId: String, level: Int): CommandResult =
            sendCommand(deviceId, DeviceCommand.SetAmbientVolume(level))

        override suspend fun setTouchLock(deviceId: String, locked: Boolean): CommandResult =
            sendCommand(deviceId, DeviceCommand.SetTouchLock(locked))

        override suspend fun triggerFindDevice(deviceId: String): CommandResult =
            sendCommand(deviceId, DeviceCommand.SetFindDevice(active = true))

        override suspend fun sendCommand(deviceId: String, command: DeviceCommand): CommandResult {
            recordedCommands.add(command)
            return CommandResult.Success
        }

        override fun clearDiagnosticLogs() = Unit
    }

    private companion object {
        const val LIVE_BUDS_ID = "live-redmi-6"
    }
}
