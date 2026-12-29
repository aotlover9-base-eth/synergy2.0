package io.github.aotlover9baseeth.synergy

import io.github.aotlover9baseeth.synergy.audio.AudioEffectAdapterFactory
import io.github.aotlover9baseeth.synergy.audio.AudioEffectSessionAdapter
import io.github.aotlover9baseeth.synergy.audio.EqBuiltInPresets
import io.github.aotlover9baseeth.synergy.audio.EqPreset
import io.github.aotlover9baseeth.synergy.audio.PhoneEqBackendKind
import io.github.aotlover9baseeth.synergy.audio.PhoneEqEngine
import io.github.aotlover9baseeth.synergy.audio.PhoneEqParameters
import io.github.aotlover9baseeth.synergy.bluetooth.BatteryStatus
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceKind
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import io.github.aotlover9baseeth.synergy.service.SynergyConnectionService
import io.github.aotlover9baseeth.synergy.system.AutoEqCoordinator
import io.github.aotlover9baseeth.synergy.system.AutoEqPreferencesInput
import io.github.aotlover9baseeth.synergy.system.ConnectPopupEdgeDetector
import io.github.aotlover9baseeth.synergy.system.DeviceSummaryFormatter
import io.github.aotlover9baseeth.synergy.system.NoiseModeCycleHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class M4SystemExtrasTest {

    @Test
    fun noiseModeCycleHelper_cyclesSupportedModesAndRejectsUnsupportedOrDisconnected() {
        val supported = ManagedDevice(
            id = "buds-1",
            name = "Redmi Buds 6",
            kind = DeviceKind.EARBUDS,
            supportStatus = SupportStatus.BETA,
            isConnected = true,
            noiseMode = NoiseMode.OFF,
            capabilities = setOf(Capability.NOISE_CONTROL),
        )
        assertEquals(NoiseMode.NOISE_CANCELLING, NoiseModeCycleHelper.nextMode(supported))
        assertEquals(
            NoiseMode.TRANSPARENCY,
            NoiseModeCycleHelper.nextMode(supported.copy(noiseMode = NoiseMode.NOISE_CANCELLING)),
        )
        assertEquals(
            NoiseMode.OFF,
            NoiseModeCycleHelper.nextMode(supported.copy(noiseMode = NoiseMode.TRANSPARENCY)),
        )
        assertEquals(
            NoiseMode.OFF,
            NoiseModeCycleHelper.nextMode(supported.copy(noiseMode = NoiseMode.ADAPTIVE)),
        )
        assertNull(NoiseModeCycleHelper.nextMode(supported.copy(isConnected = false)))
        assertNull(NoiseModeCycleHelper.nextMode(supported.copy(capabilities = emptySet())))
        assertNull(NoiseModeCycleHelper.nextMode(null))
    }

    @Test
    fun deviceSummaryFormatter_formatsHonestBatteryAndModeWithoutFakingData() {
        val buds = ManagedDevice(
            id = "buds-1",
            name = "Galaxy Buds2",
            kind = DeviceKind.EARBUDS,
            supportStatus = SupportStatus.BETA,
            isConnected = true,
            battery = BatteryStatus(
                leftPercent = 85,
                rightPercent = 80,
                casePercent = 60,
                isChargingCase = true,
            ),
            noiseMode = NoiseMode.NOISE_CANCELLING,
        )
        assertEquals("L 85% · R 80% · Case 60%+", DeviceSummaryFormatter.formatBatterySummary(buds))
        assertEquals("Noise cancelling", DeviceSummaryFormatter.formatNoiseMode(buds.noiseMode))

        val unknownBattery = buds.copy(battery = BatteryStatus(), noiseMode = null)
        assertEquals("Battery not available", DeviceSummaryFormatter.formatBatterySummary(unknownBattery))
        assertEquals("Not available", DeviceSummaryFormatter.formatNoiseMode(unknownBattery.noiseMode))
    }

    @Test
    fun connectPopupEdgeDetector_skipsInitialSeedAndFiresOnlyOnNewConnectionEdge() {
        val detector = ConnectPopupEdgeDetector()
        val speaker = ManagedDevice(
            id = "spk-1",
            name = "Living Room Speaker",
            kind = DeviceKind.SPEAKER,
            supportStatus = SupportStatus.PLANNED,
            isConnected = true,
        )
        val budsDisconnected = ManagedDevice(
            id = "buds-2",
            name = "Galaxy Buds2",
            kind = DeviceKind.EARBUDS,
            supportStatus = SupportStatus.BETA,
            isConnected = false,
        )

        // Initial hydration does not fire pop-up
        assertNull(detector.onDevicesUpdated(listOf(speaker, budsDisconnected)))
        // Steady state still null
        assertNull(detector.onDevicesUpdated(listOf(speaker, budsDisconnected)))
        // Newly connected edge fires once
        val connectedBuds = budsDisconnected.copy(isConnected = true)
        assertEquals("buds-2", detector.onDevicesUpdated(listOf(speaker, connectedBuds))?.id)
        // Staying connected does not re-fire
        assertNull(detector.onDevicesUpdated(listOf(speaker, connectedBuds)))
    }

    @Test
    fun autoEqCoordinator_appliesSavedPresetOnConnectAndRespectsDisabledFlag() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val coordinatorScope = CoroutineScope(SupervisorJob() + dispatcher)
        val recordedParams = mutableListOf<PhoneEqParameters>()
        val diagnosticNotes = mutableListOf<Pair<String, String>>()

        val engine = PhoneEqEngine(
            context = null,
            adapterFactory = AudioEffectAdapterFactory { sessionId ->
                Result.success(
                    object : AudioEffectSessionAdapter {
                        override val audioSessionId: Int = sessionId
                        override val backendKind: PhoneEqBackendKind = PhoneEqBackendKind.DYNAMICS_PROCESSING
                        override val bassBoostSupported: Boolean = false
                        override val virtualizerSupported: Boolean = false
                        override fun apply(parameters: PhoneEqParameters): Result<Unit> {
                            recordedParams.add(parameters)
                            return Result.success(Unit)
                        }
                        override fun close() = Unit
                    },
                )
            },
        ).apply {
            start()
            onAudioSessionOpened(99, "com.example.player")
        }
        recordedParams.clear()

        val devicesFlow = MutableStateFlow(emptyList<ManagedDevice>())
        val customPreset = EqPreset(
            id = "custom_walk_1",
            name = "Walk Profile",
            gainsDb = listOf(4f, 3f, 2f, 0f, -1f, 0f, 1f, 2f, 2f, 1f),
            isBuiltIn = false,
        )
        val prefsFlow = MutableStateFlow(
            AutoEqPreferencesInput(
                autoApplyEq = true,
                customPresets = listOf(customPreset),
                perDevicePresetIds = mapOf("buds-auto" to "custom_walk_1"),
            ),
        )

        val coordinator = AutoEqCoordinator(
            managedDevicesFlow = devicesFlow,
            preferencesFlow = prefsFlow,
            phoneEqEngine = engine,
            onDiagnosticNote = { id, msg -> diagnosticNotes.add(id to msg) },
            scope = coordinatorScope,
        )

        try {
            coordinator.start()
            advanceUntilIdle()

            // Connect device with saved profile -> auto-applies custom preset & auto-headroom
            val device = ManagedDevice(
                id = "buds-auto",
                name = "Redmi Buds 6",
                kind = DeviceKind.EARBUDS,
                supportStatus = SupportStatus.BETA,
                isConnected = true,
                capabilities = setOf(Capability.DEVICE_EQ_PRESETS),
            )
            devicesFlow.value = listOf(device)
            advanceUntilIdle()

            assertTrue(recordedParams.isNotEmpty())
            val applied = recordedParams.last()
            assertEquals(customPreset.gainsDb, applied.gainsDb)
            assertEquals(EqBuiltInPresets.computeAutoHeadroomDb(customPreset.gainsDb), applied.preampDb, 0.001f)
            assertEquals(1, diagnosticNotes.size)
            assertTrue(diagnosticNotes.first().second.contains("onboard EQ"))

            // Turning autoApplyEq off stops subsequent auto-applications
            recordedParams.clear()
            prefsFlow.value = prefsFlow.value.copy(
                autoApplyEq = false,
                perDevicePresetIds = mapOf("spk-2" to "builtin_rock"),
            )
            devicesFlow.value = listOf(
                device,
                ManagedDevice(
                    id = "spk-2",
                    name = "Desk Speaker",
                    kind = DeviceKind.SPEAKER,
                    supportStatus = SupportStatus.PLANNED,
                    isConnected = true,
                ),
            )
            advanceUntilIdle()
            assertTrue(recordedParams.isEmpty())
        } finally {
            coordinator.stop()
            engine.close()
            coordinatorScope.cancel()
        }
    }

    @Test
    fun resolveSupportedConnectedDevice_selectsOnlyNoiseControlCapableConnectedDevices() {
        val genericSpeaker = ManagedDevice(
            id = "spk-1",
            name = "Speaker",
            kind = DeviceKind.SPEAKER,
            supportStatus = SupportStatus.PLANNED,
            isConnected = true,
            capabilities = setOf(Capability.BATTERY_SINGLE),
        )
        val disconnectedBuds = ManagedDevice(
            id = "buds-1",
            name = "Galaxy Buds2",
            kind = DeviceKind.EARBUDS,
            supportStatus = SupportStatus.BETA,
            isConnected = false,
            capabilities = setOf(Capability.NOISE_CONTROL),
        )
        val connectedBuds = disconnectedBuds.copy(isConnected = true)

        assertNull(SynergyConnectionService.resolveSupportedConnectedDevice(listOf(genericSpeaker, disconnectedBuds)))
        assertNotNull(SynergyConnectionService.resolveSupportedConnectedDevice(listOf(genericSpeaker, connectedBuds)))
    }
}
