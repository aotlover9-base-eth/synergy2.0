package io.github.aotlover9baseeth.synergy

import io.github.aotlover9baseeth.synergy.audio.EqBuiltInPresets
import io.github.aotlover9baseeth.synergy.audio.EqPreset
import io.github.aotlover9baseeth.synergy.bluetooth.BatteryStatus
import io.github.aotlover9baseeth.synergy.bluetooth.BluetoothTransportType
import io.github.aotlover9baseeth.synergy.bluetooth.ConnectionProfile
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceCommand
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceKind
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceRepository
import io.github.aotlover9baseeth.synergy.bluetooth.DiagnosticLevel
import io.github.aotlover9baseeth.synergy.bluetooth.DiagnosticLogEntry
import io.github.aotlover9baseeth.synergy.bluetooth.DiscoveredBluetoothDevice
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.bluetooth.PairingLaunchResult
import io.github.aotlover9baseeth.synergy.data.AppSettingsState
import io.github.aotlover9baseeth.synergy.data.AppSettingsStore
import io.github.aotlover9baseeth.synergy.data.DemoDeviceRepository
import io.github.aotlover9baseeth.synergy.data.DemoHomeScenario
import io.github.aotlover9baseeth.synergy.data.HybridDeviceRepository
import io.github.aotlover9baseeth.synergy.data.SynergyPreferencesStore
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyColorSource
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyThemeMode
import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SynergyPersistenceAndHybridTest {

    @get:Rule
    val tempFolder: TemporaryFolder = TemporaryFolder()

    @Test
    fun preferencesStore_defaultsToLiveModeAndEmptyOverrides() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val prefsFile = File(tempFolder.root, "defaults.preferences_pb")
        val storeScope = CoroutineScope(SupervisorJob() + dispatcher)

        val store = SynergyPreferencesStore.createForTesting(
            produceFile = { prefsFile },
            scope = storeScope,
        )
        val snapshot = store.readPersistedSnapshot()

        assertFalse(snapshot.settings.demoModeEnabled)
        assertFalse(snapshot.onboardingCompleted)
        assertEquals(SynergyThemeMode.SYSTEM, snapshot.settings.themeMode)
        assertEquals(SynergyColorSource.DYNAMIC, snapshot.settings.colorSource)
        assertTrue(snapshot.settings.hapticsEnabled)
        assertFalse(snapshot.settings.reduceMotion)
        assertTrue(snapshot.settings.connectPopupEnabled)
        assertFalse(snapshot.settings.ongoingNotificationEnabled)
        assertFalse(snapshot.settings.autoApplyEq)
        assertFalse(snapshot.settings.micVisualizerOptIn)
        assertTrue(snapshot.localAliases.isEmpty())
        assertTrue(snapshot.kindOverrides.isEmpty())
        assertTrue(snapshot.customEqPresets.isEmpty())
        assertTrue(snapshot.perDevicePresetIds.isEmpty())

        storeScope.coroutineContext.job.cancelAndJoin()
    }

    @Test
    fun preferencesStore_roundTripsSettingsAliasesKindsEqPresetsAndPerDeviceIds() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val prefsFile = File(tempFolder.root, "roundtrip.preferences_pb")

        val customPresets = listOf(
            EqPreset(
                id = "custom_commute_1",
                name = "Commute Warmth",
                gainsDb = listOf(3f, 2f, 1f, 0f, -1f, 0f, 1f, 2f, 1f, 0f),
                isBuiltIn = false,
            ),
            EqPreset(
                id = "custom_voice_2",
                name = "Clear Voice",
                gainsDb = listOf(-2f, -1f, 0f, 2f, 4f, 4f, 2f, 1f, 0f, -1f),
                isBuiltIn = false,
            ),
        )
        val updatedSettings = AppSettingsState(
            themeMode = SynergyThemeMode.AMOLED,
            colorSource = SynergyColorSource.SYNERGY_PALETTE,
            hapticsEnabled = false,
            reduceMotion = true,
            connectPopupEnabled = false,
            ongoingNotificationEnabled = true,
            autoApplyEq = true,
            demoModeEnabled = true,
            micVisualizerOptIn = true,
        )

        val scope1 = CoroutineScope(SupervisorJob() + dispatcher)
        val store1 = SynergyPreferencesStore.createForTesting(
            produceFile = { prefsFile },
            scope = scope1,
        )
        store1.saveSettings(updatedSettings)
        store1.saveOnboardingCompleted(true)
        store1.saveLocalAlias("bt-live-1", "Gym Buds")
        store1.saveLocalAlias("bt-live-2", "Desk Cans")
        store1.saveKindOverride("bt-live-1", DeviceKind.EARBUDS)
        store1.saveKindOverride("bt-live-2", DeviceKind.HEADPHONES)
        store1.saveCustomEqPresets(customPresets)
        store1.saveDevicePresetId("bt-live-1", "custom_commute_1")
        store1.saveDevicePresetId("bt-live-2", "builtin_vocal")
        advanceUntilIdle()
        scope1.coroutineContext.job.cancelAndJoin()

        val scope2 = CoroutineScope(SupervisorJob() + dispatcher)
        val store2 = SynergyPreferencesStore.createForTesting(
            produceFile = { prefsFile },
            scope = scope2,
        )
        val reloaded = store2.readPersistedSnapshot()

        assertEquals(updatedSettings, reloaded.settings)
        assertTrue(reloaded.onboardingCompleted)
        assertEquals(
            mapOf("bt-live-1" to "Gym Buds", "bt-live-2" to "Desk Cans"),
            reloaded.localAliases,
        )
        assertEquals(
            mapOf(
                "bt-live-1" to DeviceKind.EARBUDS,
                "bt-live-2" to DeviceKind.HEADPHONES,
            ),
            reloaded.kindOverrides,
        )
        assertEquals(customPresets, reloaded.customEqPresets)
        assertEquals(
            mapOf("bt-live-1" to "custom_commute_1", "bt-live-2" to "builtin_vocal"),
            reloaded.perDevicePresetIds,
        )

        // Verify clearing individual entries and resetting settings defaults
        store2.saveLocalAlias("bt-live-2", "   ")
        store2.saveKindOverride("bt-live-2", null)
        store2.saveDevicePresetId("bt-live-2", null)
        store2.resetDefaultsAndWait()
        advanceUntilIdle()
        scope2.coroutineContext.job.cancelAndJoin()

        val scope3 = CoroutineScope(SupervisorJob() + dispatcher)
        val store3 = SynergyPreferencesStore.createForTesting(
            produceFile = { prefsFile },
            scope = scope3,
        )
        val afterCleanup = store3.readPersistedSnapshot()

        assertEquals(SynergyPreferencesStore.DEFAULT_PERSISTED_SETTINGS, afterCleanup.settings)
        assertTrue(afterCleanup.onboardingCompleted)
        assertEquals(mapOf("bt-live-1" to "Gym Buds"), afterCleanup.localAliases)
        assertEquals(mapOf("bt-live-1" to DeviceKind.EARBUDS), afterCleanup.kindOverrides)
        assertEquals(mapOf("bt-live-1" to "custom_commute_1"), afterCleanup.perDevicePresetIds)
        assertEquals(customPresets, afterCleanup.customEqPresets)

        scope3.coroutineContext.job.cancelAndJoin()
    }

    @Test
    fun preferencesStore_asyncSettersUpdateStateImmediatelyAndPersist() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val prefsFile = File(tempFolder.root, "async_setters.preferences_pb")

        val scope1 = CoroutineScope(SupervisorJob() + dispatcher)
        val store1 = SynergyPreferencesStore.createForTesting(
            produceFile = { prefsFile },
            scope = scope1,
        )

        store1.setThemeMode(SynergyThemeMode.DARK)
        store1.setDemoModeEnabled(true)
        store1.setOnboardingCompleted(true)
        store1.setLocalAlias("dev-99", "Studio")
        store1.setKindOverride("dev-99", DeviceKind.SPEAKER)
        store1.setDevicePresetId("dev-99", EqBuiltInPresets.all.first().id)

        // In-memory state updates synchronously before DataStore flushes
        assertEquals(SynergyThemeMode.DARK, store1.state.value.themeMode)
        assertTrue(store1.state.value.demoModeEnabled)
        assertTrue(store1.onboardingCompleted.value)
        assertEquals(mapOf("dev-99" to "Studio"), store1.localAliases.value)
        assertEquals(mapOf("dev-99" to DeviceKind.SPEAKER), store1.kindOverrides.value)

        advanceUntilIdle()
        scope1.coroutineContext.job.cancelAndJoin()

        val scope2 = CoroutineScope(SupervisorJob() + dispatcher)
        val store2 = SynergyPreferencesStore.createForTesting(
            produceFile = { prefsFile },
            scope = scope2,
        )
        val reloaded = store2.readPersistedSnapshot()

        assertEquals(SynergyThemeMode.DARK, reloaded.settings.themeMode)
        assertTrue(reloaded.settings.demoModeEnabled)
        assertTrue(reloaded.onboardingCompleted)
        assertEquals(mapOf("dev-99" to "Studio"), reloaded.localAliases)
        assertEquals(mapOf("dev-99" to DeviceKind.SPEAKER), reloaded.kindOverrides)
        assertEquals(
            mapOf("dev-99" to EqBuiltInPresets.all.first().id),
            reloaded.perDevicePresetIds,
        )

        scope2.coroutineContext.job.cancelAndJoin()
    }

    @Test
    fun hybridRepository_switchesBetweenLiveAndDemoAndDelegatesCommands() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val settingsStore = AppSettingsStore(AppSettingsState(demoModeEnabled = false))
        val demoRepo = DemoDeviceRepository()
        val liveRepo = FakeLiveDeviceRepository()
        val repoScope = CoroutineScope(SupervisorJob() + dispatcher)

        val hybrid = HybridDeviceRepository(
            demoRepository = demoRepo,
            liveRepository = liveRepo,
            settingsStore = settingsStore,
            scope = repoScope,
        )
        advanceUntilIdle()

        // Initially in Live Mode (demoModeEnabled = false)
        assertEquals(1, hybrid.managedDevices.value.size)
        assertEquals("live-buds-1", hybrid.activeDevice.value?.id)
        assertEquals("Live Pixel Buds", hybrid.activeDevice.value?.name)
        assertEquals(DemoHomeScenario.NORMAL, hybrid.homeScenario.value)
        assertEquals(1, hybrid.discoveredDevices.value.size)
        assertEquals("live-scan-1", hybrid.discoveredDevices.value.first().id)

        // Commands in Live Mode route to liveRepo
        assertEquals(CommandResult.Success, hybrid.setNoiseMode("live-buds-1", NoiseMode.TRANSPARENCY))
        assertEquals(NoiseMode.TRANSPARENCY, liveRepo.lastNoiseMode)
        hybrid.refreshDevices()
        assertEquals(1, liveRepo.refreshCount)
        assertEquals(CommandResult.Success, hybrid.sendCommand("live-buds-1", DeviceCommand.SetNoiseMode(NoiseMode.OFF)))
        assertEquals(NoiseMode.OFF, liveRepo.lastNoiseMode)

        // Apply live alias & kind override without touching rawDeviceName
        hybrid.setLocalAlias("live-buds-1", "Travel Buds")
        hybrid.setKindOverride("live-buds-1", DeviceKind.HEADPHONES)
        advanceUntilIdle()

        assertEquals("Travel Buds", hybrid.activeDevice.value?.name)
        assertEquals(DeviceKind.HEADPHONES, hybrid.activeDevice.value?.kind)
        assertEquals("Live Pixel Buds", hybrid.rawDeviceName("live-buds-1"))
        assertTrue(hybrid.maskedMacAddress("live-buds-1").startsWith("XX:XX:XX:XX:"))

        // Switch to Demo Mode
        settingsStore.setDemoModeEnabled(true)
        advanceUntilIdle()

        assertEquals(6, hybrid.managedDevices.value.size)
        assertEquals(DemoDeviceRepository.REDMI_BUDS_6_ID, hybrid.activeDevice.value?.id)

        assertEquals(CommandResult.Success, hybrid.setNoiseMode(DemoDeviceRepository.REDMI_BUDS_6_ID, NoiseMode.OFF))
        assertEquals(NoiseMode.OFF, demoRepo.activeDevice.value?.noiseMode)

        hybrid.setHomeScenario(DemoHomeScenario.SINGLE_DEVICE)
        advanceUntilIdle()
        assertEquals(DemoHomeScenario.SINGLE_DEVICE, hybrid.homeScenario.value)
        assertEquals(1, hybrid.managedDevices.value.size)

        // Switch back to Live Mode — live alias & kind override remain intact
        settingsStore.setDemoModeEnabled(false)
        advanceUntilIdle()

        assertEquals(1, hybrid.managedDevices.value.size)
        assertEquals("Travel Buds", hybrid.activeDevice.value?.name)
        assertEquals(DeviceKind.HEADPHONES, hybrid.activeDevice.value?.kind)
        assertEquals(DemoHomeScenario.NORMAL, hybrid.homeScenario.value)

        hybrid.clearDiagnosticLogs()
        advanceUntilIdle()
        assertTrue(hybrid.diagnosticLogs.value.isEmpty())
        assertTrue(demoRepo.diagnosticLogs.value.isNotEmpty())

        repoScope.coroutineContext.job.cancelAndJoin()
    }

    @Test
    fun hybridRepository_persistsLiveOverridesViaPreferencesStore() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val prefsFile = File(tempFolder.root, "hybrid_prefs.preferences_pb")
        val prefsScope = CoroutineScope(SupervisorJob() + dispatcher)
        val preferencesStore = SynergyPreferencesStore.createForTesting(
            produceFile = { prefsFile },
            scope = prefsScope,
        )
        val demoRepo = DemoDeviceRepository()
        val liveRepo = FakeLiveDeviceRepository()
        val hybridScope = CoroutineScope(SupervisorJob() + dispatcher)

        val hybrid = HybridDeviceRepository(
            demoRepository = demoRepo,
            liveRepository = liveRepo,
            preferencesStore = preferencesStore,
            scope = hybridScope,
        )
        advanceUntilIdle()

        hybrid.setLocalAlias("live-buds-1", "Persisted Buds")
        hybrid.setKindOverride("live-buds-1", DeviceKind.NECKBAND)
        advanceUntilIdle()

        assertEquals("Persisted Buds", hybrid.activeDevice.value?.name)
        assertEquals(DeviceKind.NECKBAND, hybrid.activeDevice.value?.kind)

        hybridScope.coroutineContext.job.cancelAndJoin()
        prefsScope.coroutineContext.job.cancelAndJoin()

        val verifyScope = CoroutineScope(SupervisorJob() + dispatcher)
        val reopenedStore = SynergyPreferencesStore.createForTesting(
            produceFile = { prefsFile },
            scope = verifyScope,
        )
        val persisted = reopenedStore.readPersistedSnapshot()

        assertEquals(mapOf("live-buds-1" to "Persisted Buds"), persisted.localAliases)
        assertEquals(mapOf("live-buds-1" to DeviceKind.NECKBAND), persisted.kindOverrides)

        verifyScope.coroutineContext.job.cancelAndJoin()
    }

    @Test
    fun hybridRepository_scanAndCompanionPassthroughsAreSafeInJvmTests() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val settingsStore = AppSettingsStore(AppSettingsState(demoModeEnabled = false))
        val demoRepo = DemoDeviceRepository()
        val liveRepo = FakeLiveDeviceRepository()
        val repoScope = CoroutineScope(SupervisorJob() + dispatcher)

        val hybrid = HybridDeviceRepository(
            demoRepository = demoRepo,
            liveRepository = liveRepo,
            settingsStore = settingsStore,
            scope = repoScope,
        )
        advanceUntilIdle()

        // Default fallback flows when liveRepository is not LiveBluetoothRepository
        assertTrue(hybrid.liveHasConnectPermission.value)
        assertTrue(hybrid.liveIsBluetoothEnabled.value)

        // Live Mode passthroughs complete safely without crashing when liveRepository is a fake
        hybrid.startScan(audioOnly = true)
        hybrid.startScan(audioOnly = false)
        hybrid.stopScan()
        assertEquals(
            PairingLaunchResult.Unsupported,
            hybrid.requestCompanionAssociation(audioOnly = true),
        )
        hybrid.onCompanionAssociationCompleted()
        assertTrue(hybrid.maskedMacAddress("live-buds-1").startsWith("XX:XX:XX:XX:"))

        // Demo Mode passthroughs also complete safely and return Unsupported for CDM
        settingsStore.setDemoModeEnabled(true)
        advanceUntilIdle()

        hybrid.startScan(audioOnly = true)
        hybrid.stopScan()
        assertEquals(
            PairingLaunchResult.Unsupported,
            hybrid.requestCompanionAssociation(audioOnly = false),
        )
        hybrid.onCompanionAssociationCompleted()
        assertEquals(
            demoRepo.maskedMacAddress(DemoDeviceRepository.REDMI_BUDS_6_ID),
            hybrid.maskedMacAddress(DemoDeviceRepository.REDMI_BUDS_6_ID),
        )

        repoScope.coroutineContext.job.cancelAndJoin()
    }

    private class FakeLiveDeviceRepository : DeviceRepository {
        private val initialDevice = ManagedDevice(
            id = "live-buds-1",
            name = "Live Pixel Buds",
            kind = DeviceKind.EARBUDS,
            supportStatus = SupportStatus.PLANNED,
            driverId = "generic-bt",
            isConnected = true,
            connectionProfile = ConnectionProfile(
                transportType = BluetoothTransportType.DUAL,
                isA2dpConnected = true,
                isHfpConnected = true,
            ),
            battery = BatteryStatus(singlePercent = 85),
            noiseMode = NoiseMode.NOISE_CANCELLING,
            capabilities = setOf(Capability.BATTERY_SINGLE, Capability.NOISE_CONTROL),
        )

        private val _managedDevices = MutableStateFlow(listOf(initialDevice))
        override val managedDevices: StateFlow<List<ManagedDevice>> = _managedDevices.asStateFlow()

        private val _activeDevice = MutableStateFlow<ManagedDevice?>(initialDevice)
        override val activeDevice: StateFlow<ManagedDevice?> = _activeDevice.asStateFlow()

        private val _discoveredDevices = MutableStateFlow(
            listOf(
                DiscoveredBluetoothDevice(
                    id = "live-scan-1",
                    name = "Live Speaker",
                    kind = DeviceKind.SPEAKER,
                    transportType = BluetoothTransportType.CLASSIC,
                    isBonded = false,
                    isConnected = false,
                    rssiDbm = -55,
                ),
            ),
        )
        override val discoveredDevices: StateFlow<List<DiscoveredBluetoothDevice>> =
            _discoveredDevices.asStateFlow()

        private val _diagnosticLogs = MutableStateFlow(
            listOf(
                DiagnosticLogEntry(
                    timestampEpochMs = 1_760_000_000_000L,
                    level = DiagnosticLevel.INFO,
                    tag = "LiveBt",
                    message = "Live inventory ready.",
                ),
            ),
        )
        override val diagnosticLogs: StateFlow<List<DiagnosticLogEntry>> =
            _diagnosticLogs.asStateFlow()

        var refreshCount: Int = 0
            private set
        var lastNoiseMode: NoiseMode? = null
            private set

        override suspend fun refreshDevices() {
            refreshCount += 1
        }

        override suspend fun selectActiveDevice(deviceId: String): CommandResult {
            val found = _managedDevices.value.firstOrNull { it.id == deviceId }
                ?: return CommandResult.Unsupported("Unknown device")
            _activeDevice.value = found
            return CommandResult.Success
        }

        override suspend fun connect(deviceId: String): CommandResult = CommandResult.Success

        override suspend fun disconnect(deviceId: String): CommandResult = CommandResult.Success

        override suspend fun setNoiseMode(deviceId: String, mode: NoiseMode): CommandResult {
            lastNoiseMode = mode
            _managedDevices.value = _managedDevices.value.map {
                if (it.id == deviceId) it.copy(noiseMode = mode) else it
            }
            _activeDevice.value = _managedDevices.value.firstOrNull { it.id == _activeDevice.value?.id }
            return CommandResult.Success
        }

        override suspend fun setAncStrength(deviceId: String, level: Int): CommandResult =
            CommandResult.Unsupported("Not supported")

        override suspend fun setTransparencyStrength(deviceId: String, level: Int): CommandResult =
            CommandResult.Unsupported("Not supported")

        override suspend fun setAmbientVolume(deviceId: String, level: Int): CommandResult =
            CommandResult.Unsupported("Not supported")

        override suspend fun setTouchLock(deviceId: String, locked: Boolean): CommandResult =
            CommandResult.Unsupported("Not supported")

        override suspend fun triggerFindDevice(deviceId: String): CommandResult =
            CommandResult.Unsupported("Not supported")

        override suspend fun sendCommand(deviceId: String, command: DeviceCommand): CommandResult =
            when (command) {
                is DeviceCommand.SetNoiseMode -> setNoiseMode(deviceId, command.mode)
                is DeviceCommand.SetAncStrength -> setAncStrength(deviceId, command.level)
                is DeviceCommand.SetTransparencyStrength -> setTransparencyStrength(deviceId, command.level)
                is DeviceCommand.SetAmbientVolume -> setAmbientVolume(deviceId, command.level)
                is DeviceCommand.SetTouchLock -> setTouchLock(deviceId, command.locked)
                is DeviceCommand.SetFindDevice -> if (command.active) triggerFindDevice(deviceId) else CommandResult.Success
                is DeviceCommand.SetWearingDetection -> CommandResult.Unsupported("Not supported")
                is DeviceCommand.SetDeviceEq -> CommandResult.Unsupported("Not supported")
            }

        override fun clearDiagnosticLogs() {
            _diagnosticLogs.value = emptyList()
        }
    }
}
