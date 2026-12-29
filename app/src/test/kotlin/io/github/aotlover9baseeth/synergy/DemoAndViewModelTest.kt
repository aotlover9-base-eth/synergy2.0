package io.github.aotlover9baseeth.synergy

import io.github.aotlover9baseeth.synergy.audio.EqBuiltInPresets
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceKind
import io.github.aotlover9baseeth.synergy.bluetooth.DiagnosticLevel
import io.github.aotlover9baseeth.synergy.data.AppSettingsStore
import io.github.aotlover9baseeth.synergy.data.DemoDeviceRepository
import io.github.aotlover9baseeth.synergy.data.DemoHomeScenario
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyColorSource
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyThemeMode
import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import io.github.aotlover9baseeth.synergy.ui.state.DeviceDetailViewModel
import io.github.aotlover9baseeth.synergy.ui.state.EqEngineTarget
import io.github.aotlover9baseeth.synergy.ui.state.EqualizerViewModel
import io.github.aotlover9baseeth.synergy.ui.state.HomeViewModel
import io.github.aotlover9baseeth.synergy.ui.state.ScanViewModel
import io.github.aotlover9baseeth.synergy.ui.state.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DemoAndViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun demoRepository_prePopulatesExpectedDevicesWithoutFakeData() = runTest(testDispatcher) {
        val repo = DemoDeviceRepository()
        val devices = repo.managedDevices.value

        assertEquals(6, devices.size)

        val redmi = devices.first { it.id == DemoDeviceRepository.REDMI_BUDS_6_ID }
        assertEquals("Redmi Buds 6", redmi.name)
        assertEquals(DeviceKind.EARBUDS, redmi.kind)
        assertEquals(SupportStatus.BETA, redmi.supportStatus)
        assertTrue(redmi.isConnected)
        assertEquals(82, redmi.battery.leftPercent)
        assertEquals(78, redmi.battery.rightPercent)
        assertEquals(54, redmi.battery.casePercent)
        assertEquals(true, redmi.battery.isChargingCase)
        assertEquals(NoiseMode.NOISE_CANCELLING, redmi.noiseMode)
        assertNull(redmi.connectionProfile.activeCodec)
        assertTrue(Capability.DEVICE_EQ_CUSTOM in redmi.capabilities)

        val speaker = devices.first { it.id == DemoDeviceRepository.SPEAKER_ID }
        assertEquals(DeviceKind.SPEAKER, speaker.kind)
        assertEquals(SupportStatus.PLANNED, speaker.supportStatus)
        assertEquals(60, speaker.battery.singlePercent)
        assertEquals(setOf(Capability.BATTERY_SINGLE), speaker.capabilities)

        val buds2 = devices.first { it.id == DemoDeviceRepository.GALAXY_BUDS2_ID }
        assertFalse(buds2.isConnected)
        assertFalse(buds2.battery.hasAnyReading)
        assertNull(buds2.noiseMode)

        val lowHeadphones = devices.first { it.id == DemoDeviceRepository.LOW_BATTERY_HEADPHONES_ID }
        assertEquals(12, lowHeadphones.battery.singlePercent)
        assertFalse(Capability.NOISE_CONTROL in lowHeadphones.capabilities)

        val failingResult = repo.setNoiseMode(DemoDeviceRepository.FAILING_NECKBAND_ID, NoiseMode.NOISE_CANCELLING)
        assertEquals(CommandResult.Timeout, failingResult)
        val rejectedResult = repo.setNoiseMode(DemoDeviceRepository.FAILING_NECKBAND_ID, NoiseMode.ADAPTIVE)
        assertTrue(rejectedResult is CommandResult.Rejected)
        assertTrue(repo.diagnosticLogs.value.any { it.level == DiagnosticLevel.ERROR })
    }

    @Test
    fun homeViewModel_optimisticallyUpdatesAndRollsBackOnFailingNeckband() = runTest(testDispatcher) {
        val repo = DemoDeviceRepository()
        val settings = AppSettingsStore()
        val vm = HomeViewModel(repo, settings)

        vm.selectActiveDevice(DemoDeviceRepository.FAILING_NECKBAND_ID)
        advanceUntilIdle()

        assertEquals(DemoDeviceRepository.FAILING_NECKBAND_ID, vm.uiState.value.activeDevice?.id)
        assertEquals(NoiseMode.OFF, vm.uiState.value.activeDevice?.noiseMode)

        // Trigger Timeout failure
        vm.setNoiseMode(NoiseMode.NOISE_CANCELLING)
        runCurrent()

        assertEquals(NoiseMode.NOISE_CANCELLING, vm.uiState.value.pendingNoiseMode)
        assertEquals(NoiseMode.NOISE_CANCELLING, vm.uiState.value.activeDevice?.noiseMode)

        advanceUntilIdle()

        assertNull(vm.uiState.value.pendingNoiseMode)
        assertEquals(NoiseMode.OFF, vm.uiState.value.activeDevice?.noiseMode)
        assertNotNull(vm.uiState.value.errorMessage)
        assertTrue(vm.uiState.value.errorMessage!!.contains("Timed out"))

        // Trigger Rejected failure
        vm.dismissError()
        vm.setNoiseMode(NoiseMode.ADAPTIVE)
        advanceUntilIdle()

        assertEquals(NoiseMode.OFF, vm.uiState.value.activeDevice?.noiseMode)
        assertTrue(vm.uiState.value.errorMessage!!.contains("Rejected"))
    }

    @Test
    fun homeViewModel_showsPendingShimmerStateDuringSlowDeviceLatency() = runTest(testDispatcher) {
        val repo = DemoDeviceRepository()
        val settings = AppSettingsStore()
        val vm = HomeViewModel(repo, settings)

        vm.selectActiveDevice(DemoDeviceRepository.SLOW_BUDS_ID)
        advanceUntilIdle()

        vm.setNoiseMode(NoiseMode.TRANSPARENCY)
        advanceTimeBy(450L)
        runCurrent()

        assertEquals(NoiseMode.TRANSPARENCY, vm.uiState.value.pendingNoiseMode)
        assertEquals(NoiseMode.TRANSPARENCY, vm.uiState.value.activeDevice?.noiseMode)

        advanceUntilIdle()

        assertNull(vm.uiState.value.pendingNoiseMode)
        assertEquals(NoiseMode.TRANSPARENCY, vm.uiState.value.activeDevice?.noiseMode)
        assertNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun homeViewModel_supportsAll8DemoHomeScenarios() = runTest(testDispatcher) {
        val repo = DemoDeviceRepository()
        val settings = AppSettingsStore()
        val vm = HomeViewModel(repo, settings)

        vm.setDemoScenario(DemoHomeScenario.LOADING)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isLoading)

        vm.setDemoScenario(DemoHomeScenario.NO_PERMISSION)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.hasBluetoothPermission)

        vm.setDemoScenario(DemoHomeScenario.BLUETOOTH_OFF)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isBluetoothEnabled)
        assertNull(vm.uiState.value.activeDevice)

        vm.setDemoScenario(DemoHomeScenario.NOTHING_PAIRED)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.devices.isEmpty())
        assertNull(vm.uiState.value.activeDevice)

        vm.setDemoScenario(DemoHomeScenario.NOTHING_CONNECTED)
        advanceUntilIdle()
        assertEquals(6, vm.uiState.value.devices.size)
        assertTrue(vm.uiState.value.devices.none { it.isConnected })
        assertNull(vm.uiState.value.activeDevice)

        vm.setDemoScenario(DemoHomeScenario.SINGLE_DEVICE)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.devices.size)
        assertEquals(DemoDeviceRepository.REDMI_BUDS_6_ID, vm.uiState.value.activeDevice?.id)

        vm.setDemoScenario(DemoHomeScenario.ERROR)
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.errorMessage)

        vm.setDemoScenario(DemoHomeScenario.NORMAL)
        advanceUntilIdle()
        assertEquals(6, vm.uiState.value.devices.size)
        assertTrue(vm.uiState.value.hasBluetoothPermission)
        assertTrue(vm.uiState.value.isBluetoothEnabled)
        assertFalse(vm.uiState.value.isLoading)
        assertNull(vm.uiState.value.errorMessage)
    }

    @Test
    fun deviceDetailViewModel_handlesAliasOverrideSafetyConfirmationAndRollback() = runTest(testDispatcher) {
        val repo = DemoDeviceRepository()
        val settings = AppSettingsStore()
        val detailVm = DeviceDetailViewModel(DemoDeviceRepository.REDMI_BUDS_6_ID, repo, settings)

        // Ear-safety confirmation when wearDetected == true
        detailVm.requestFindDevice()
        advanceUntilIdle()
        assertTrue(detailVm.uiState.value.showFindDeviceSafetyConfirmation)
        assertFalse(detailVm.uiState.value.isFindingDevice)

        detailVm.confirmFindDevice()
        advanceUntilIdle()
        assertFalse(detailVm.uiState.value.showFindDeviceSafetyConfirmation)
        assertTrue(detailVm.uiState.value.isFindingDevice)
        detailVm.stopFindDevice()
        advanceUntilIdle()
        assertFalse(detailVm.uiState.value.isFindingDevice)

        // Alias & kind override
        detailVm.renameLocalAlias("My Desk Buds")
        detailVm.setKindOverride(DeviceKind.HEADPHONES)
        detailVm.toggleMoreDetails()
        detailVm.toggleMacReveal()
        advanceUntilIdle()

        assertEquals("My Desk Buds", detailVm.uiState.value.device?.name)
        assertEquals("Redmi Buds 6", detailVm.uiState.value.originalName)
        assertEquals(DeviceKind.HEADPHONES, detailVm.uiState.value.device?.kind)
        assertTrue(detailVm.uiState.value.isMoreDetailsExpanded)
        assertTrue(detailVm.uiState.value.isMacRevealed)
        assertTrue(detailVm.uiState.value.maskedMacAddress.startsWith("XX:XX:XX:XX:"))

        // Rollback on Failing Neckband detail
        val failingDetailVm = DeviceDetailViewModel(DemoDeviceRepository.FAILING_NECKBAND_ID, repo, settings)
        failingDetailVm.setNoiseMode(NoiseMode.NOISE_CANCELLING)
        runCurrent()
        assertEquals(NoiseMode.NOISE_CANCELLING, failingDetailVm.uiState.value.pendingNoiseMode)
        advanceUntilIdle()
        assertNull(failingDetailVm.uiState.value.pendingNoiseMode)
        assertEquals(NoiseMode.OFF, failingDetailVm.uiState.value.device?.noiseMode)
        assertNotNull(failingDetailVm.uiState.value.errorMessage)
    }

    @Test
    fun equalizerViewModel_supportsCustomPresetCrudJsonRoundTripAndStackingWarning() = runTest(testDispatcher) {
        val repo = DemoDeviceRepository()
        val settings = AppSettingsStore()
        val eqVm = EqualizerViewModel(DemoDeviceRepository.REDMI_BUDS_6_ID, repo, settings)

        // Create, rename, duplicate, reorder, delete
        val created = eqVm.createCustomPreset(
            name = "Warm Studio",
            gainsDb = listOf(4f, 3f, 2f, 0f, 0f, -1f, -1f, 0f, 1f, 2f),
        )
        assertNotNull(created)
        advanceUntilIdle()
        assertEquals(-4f, eqVm.uiState.value.preampDb, 0.001f)

        assertTrue(eqVm.renameCustomPreset(created!!.id, "Warm Reference"))
        val duplicated = eqVm.duplicatePreset(created.id, "Warm Copy")
        assertNotNull(duplicated)
        advanceUntilIdle()

        assertEquals(listOf("Warm Reference", "Warm Copy"), eqVm.uiState.value.customPresets.map { it.name })
        eqVm.reorderCustomPresets(0, 1)
        advanceUntilIdle()
        assertEquals(listOf("Warm Copy", "Warm Reference"), eqVm.uiState.value.customPresets.map { it.name })

        // JSON export / delete / import round-trip
        val exportedJson = eqVm.exportCustomPresetsJson()
        assertTrue(eqVm.deleteCustomPreset(created.id))
        assertTrue(eqVm.deleteCustomPreset(duplicated!!.id))
        advanceUntilIdle()
        assertTrue(eqVm.uiState.value.customPresets.isEmpty())

        val importResult = eqVm.importPresetsJson(exportedJson)
        assertTrue(importResult.isSuccess)
        advanceUntilIdle()
        assertEquals(listOf("Warm Copy", "Warm Reference"), eqVm.uiState.value.customPresets.map { it.name })

        // Stacking warning when both device EQ and phone EQ are active
        eqVm.selectPreset(EqBuiltInPresets.all.first { it.name == "Bass Boost" }.id)
        advanceUntilIdle()
        assertTrue(eqVm.uiState.value.phoneEqActive)
        assertFalse(eqVm.uiState.value.stackingWarning)

        eqVm.selectTarget(EqEngineTarget.DEVICE)
        eqVm.selectPreset(EqBuiltInPresets.all.first { it.name == "Vocal" }.id)
        advanceUntilIdle()
        assertTrue(eqVm.uiState.value.deviceEqActive)
        assertTrue(eqVm.uiState.value.stackingWarning)

        // Bypass & Test audio toggle
        eqVm.toggleBypass()
        eqVm.toggleTestAudio()
        advanceUntilIdle()
        assertTrue(eqVm.uiState.value.isBypassed)
        assertTrue(eqVm.uiState.value.isTestAudioPlaying)
    }

    @Test
    fun scanViewModel_filtersAudioDevicesAnimatesBlipsAndTriggersConnectBurst() = runTest(testDispatcher) {
        val repo = DemoDeviceRepository()
        val scanVm = ScanViewModel(repo)

        // Default audioDevicesOnly = true hides DeviceKind.OTHER
        assertTrue(scanVm.uiState.value.audioDevicesOnly)
        assertTrue(scanVm.uiState.value.visibleDevices.none { it.kind == DeviceKind.OTHER })
        assertEquals(3, scanVm.uiState.value.visibleDevices.size)

        // Toggle off shows all 4 discovered devices including non-audio
        scanVm.toggleAudioDevicesOnly()
        advanceUntilIdle()
        assertFalse(scanVm.uiState.value.audioDevicesOnly)
        assertEquals(4, scanVm.uiState.value.visibleDevices.size)

        // Toggle back on and run radar scan
        scanVm.setAudioDevicesOnly(true)
        scanVm.startScan()
        advanceUntilIdle()
        assertFalse(scanVm.uiState.value.isScanning)
        assertEquals(3, scanVm.uiState.value.radarBlips.size)

        // Pair via simulated CompanionDeviceManager -> Connect Burst
        scanVm.pairWithCompanionDeviceManager("scan-synergy-buds")
        advanceUntilIdle()
        assertEquals("scan-synergy-buds", scanVm.uiState.value.connectBurstDevice?.id)

        scanVm.dismissConnectBurst()
        advanceUntilIdle()
        assertNull(scanVm.uiState.value.connectBurstDevice)
    }

    @Test
    fun settingsViewModel_updatesPreferencesAndFiltersRedactedDiagnostics() = runTest(testDispatcher) {
        val repo = DemoDeviceRepository()
        val settings = AppSettingsStore()
        val settingsVm = SettingsViewModel(repo, settings)

        settingsVm.setThemeMode(SynergyThemeMode.AMOLED)
        settingsVm.setColorSource(SynergyColorSource.SYNERGY_PALETTE)
        settingsVm.setReduceMotion(true)
        advanceUntilIdle()

        assertEquals(SynergyThemeMode.AMOLED, settingsVm.uiState.value.settings.themeMode)
        assertEquals(SynergyColorSource.SYNERGY_PALETTE, settingsVm.uiState.value.settings.colorSource)
        assertTrue(settingsVm.uiState.value.settings.reduceMotion)

        // Produce an ERROR log via Failing Neckband and filter by ERROR level
        repo.setNoiseMode(DemoDeviceRepository.FAILING_NECKBAND_ID, NoiseMode.NOISE_CANCELLING)
        settingsVm.setMinLevelFilter(DiagnosticLevel.ERROR)
        advanceUntilIdle()

        assertTrue(settingsVm.uiState.value.filteredLogs.isNotEmpty())
        assertTrue(settingsVm.uiState.value.filteredLogs.all { it.level == DiagnosticLevel.ERROR })

        val report = settingsVm.buildRedactedShareText()
        assertTrue(report.contains("Synergy Diagnostics Report (Redacted)"))
        assertTrue(report.contains("[ERROR]"))

        settingsVm.clearDiagnosticLogs()
        advanceUntilIdle()
        assertTrue(settingsVm.uiState.value.diagnosticLogs.isEmpty())
    }
}
