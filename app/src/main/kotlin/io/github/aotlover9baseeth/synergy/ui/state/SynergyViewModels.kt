package io.github.aotlover9baseeth.synergy.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.aotlover9baseeth.synergy.audio.EqBuiltInPresets
import io.github.aotlover9baseeth.synergy.audio.EqPreset
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceKind
import io.github.aotlover9baseeth.synergy.bluetooth.DiagnosticLevel
import io.github.aotlover9baseeth.synergy.bluetooth.DiagnosticLogEntry
import io.github.aotlover9baseeth.synergy.bluetooth.DiscoveredBluetoothDevice
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.data.AppSettingsState
import io.github.aotlover9baseeth.synergy.data.AppSettingsStore
import io.github.aotlover9baseeth.synergy.data.DemoDeviceRepository
import io.github.aotlover9baseeth.synergy.data.DemoHomeScenario
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyColorSource
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyThemeMode
import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * UI state for the Home screen across all 8 [DemoHomeScenario] modes.
 */
data class HomeUiState(
    val scenario: DemoHomeScenario = DemoHomeScenario.NORMAL,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val hasBluetoothPermission: Boolean = true,
    val isBluetoothEnabled: Boolean = true,
    val devices: List<ManagedDevice> = emptyList(),
    val activeDevice: ManagedDevice? = null,
    val pendingNoiseMode: NoiseMode? = null,
    val pendingDeviceId: String? = null,
    val errorMessage: String? = null,
    val demoModeEnabled: Boolean = true,
)

/**
 * State holder for the Home screen with optimistic noise-mode updates and automatic rollback.
 */
class HomeViewModel(
    private val repo: DemoDeviceRepository,
    private val settings: AppSettingsStore,
) : ViewModel() {

    private val optimisticNoiseModes = MutableStateFlow<Map<String, NoiseMode>>(emptyMap())
    private val pendingNoiseRequest = MutableStateFlow<Pair<String, NoiseMode>?>(null)
    private val isRefreshing = MutableStateFlow(false)
    private val explicitError = MutableStateFlow<String?>(null)

    private data class HomeInternalFlags(
        val optimisticModes: Map<String, NoiseMode>,
        val pending: Pair<String, NoiseMode>?,
        val refreshing: Boolean,
        val error: String?,
        val settingsState: AppSettingsState,
    )

    private val internalFlags = combine(
        optimisticNoiseModes,
        pendingNoiseRequest,
        isRefreshing,
        explicitError,
        settings.state,
    ) { optimistic, pending, refreshing, error, appSettings ->
        HomeInternalFlags(
            optimisticModes = optimistic,
            pending = pending,
            refreshing = refreshing,
            error = error,
            settingsState = appSettings,
        )
    }

    val uiState: StateFlow<HomeUiState> = combine(
        repo.homeScenario,
        repo.managedDevices,
        repo.activeDevice,
        internalFlags,
    ) { scenario, devices, active, flags ->
        buildHomeUiState(scenario, devices, active, flags)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = buildHomeUiState(
            scenario = repo.homeScenario.value,
            devices = repo.managedDevices.value,
            active = repo.activeDevice.value,
            flags = HomeInternalFlags(
                optimisticModes = emptyMap(),
                pending = null,
                refreshing = false,
                error = null,
                settingsState = settings.state.value,
            ),
        ),
    )

    fun setNoiseMode(mode: NoiseMode, deviceId: String? = null) {
        val targetDevice = if (deviceId != null) {
            uiState.value.devices.firstOrNull { it.id == deviceId }
        } else {
            uiState.value.activeDevice
        } ?: return

        explicitError.value = null
        optimisticNoiseModes.update { it + (targetDevice.id to mode) }
        pendingNoiseRequest.value = targetDevice.id to mode

        viewModelScope.launch {
            val result = repo.setNoiseMode(targetDevice.id, mode)
            optimisticNoiseModes.update { it - targetDevice.id }
            pendingNoiseRequest.update { current ->
                if (current?.first == targetDevice.id) null else current
            }
            if (result != CommandResult.Success) {
                explicitError.value = formatCommandFailure(
                    deviceName = targetDevice.name,
                    action = "change noise mode",
                    result = result,
                )
            }
        }
    }

    fun selectActiveDevice(deviceId: String) {
        viewModelScope.launch {
            val result = repo.selectActiveDevice(deviceId)
            if (result != CommandResult.Success) {
                explicitError.value = formatCommandFailure(null, "select device", result)
            }
        }
    }

    fun connectDevice(deviceId: String) {
        viewModelScope.launch {
            val result = repo.connect(deviceId)
            if (result != CommandResult.Success) {
                explicitError.value = formatCommandFailure(null, "connect device", result)
            }
        }
    }

    fun disconnectDevice(deviceId: String) {
        viewModelScope.launch {
            val result = repo.disconnect(deviceId)
            if (result != CommandResult.Success) {
                explicitError.value = formatCommandFailure(null, "disconnect device", result)
            }
        }
    }

    fun setDemoScenario(scenario: DemoHomeScenario) {
        explicitError.value = null
        repo.setHomeScenario(scenario)
    }

    fun refresh() {
        if (isRefreshing.value) return
        viewModelScope.launch {
            isRefreshing.value = true
            try {
                repo.refreshDevices()
            } finally {
                isRefreshing.value = false
            }
        }
    }

    fun dismissError() {
        explicitError.value = null
    }

    private fun buildHomeUiState(
        scenario: DemoHomeScenario,
        devices: List<ManagedDevice>,
        active: ManagedDevice?,
        flags: HomeInternalFlags,
    ): HomeUiState {
        val overlaidDevices = devices.map { device ->
            val pendingMode = flags.optimisticModes[device.id]
            if (pendingMode != null) device.copy(noiseMode = pendingMode) else device
        }
        val overlaidActive = active?.let { current ->
            val pendingMode = flags.optimisticModes[current.id]
            if (pendingMode != null) current.copy(noiseMode = pendingMode) else current
        }

        val scenarioError = if (scenario == DemoHomeScenario.ERROR) {
            "Demo Bluetooth service error: GATT session failed (simulated)."
        } else {
            null
        }

        return HomeUiState(
            scenario = scenario,
            isLoading = scenario == DemoHomeScenario.LOADING,
            isRefreshing = flags.refreshing,
            hasBluetoothPermission = scenario != DemoHomeScenario.NO_PERMISSION,
            isBluetoothEnabled = scenario != DemoHomeScenario.BLUETOOTH_OFF,
            devices = overlaidDevices,
            activeDevice = overlaidActive,
            pendingNoiseMode = flags.pending?.second,
            pendingDeviceId = flags.pending?.first,
            errorMessage = flags.error ?: scenarioError,
            demoModeEnabled = flags.settingsState.demoModeEnabled,
        )
    }
}

/**
 * UI state for the Device Detail screen.
 */
data class DeviceDetailUiState(
    val device: ManagedDevice? = null,
    val originalName: String? = null,
    val localAlias: String = "",
    val kindOverride: DeviceKind? = null,
    val pendingNoiseMode: NoiseMode? = null,
    val isFindingDevice: Boolean = false,
    val showFindDeviceSafetyConfirmation: Boolean = false,
    val isMoreDetailsExpanded: Boolean = false,
    val isMacRevealed: Boolean = false,
    val maskedMacAddress: String = "",
    val errorMessage: String? = null,
    val hapticsEnabled: Boolean = true,
    val reduceMotion: Boolean = false,
)

/**
 * State holder for a single device's capabilities, local overrides, and Find Device safety flow.
 */
class DeviceDetailViewModel(
    private val deviceId: String,
    private val repo: DemoDeviceRepository,
    private val settings: AppSettingsStore,
) : ViewModel() {

    private data class DetailLocalFlags(
        val pendingNoiseMode: NoiseMode? = null,
        val isFindingDevice: Boolean = false,
        val showFindSafetyConfirmation: Boolean = false,
        val isMoreDetailsExpanded: Boolean = false,
        val isMacRevealed: Boolean = false,
        val errorMessage: String? = null,
    )

    private val localFlags = MutableStateFlow(DetailLocalFlags())

    val uiState: StateFlow<DeviceDetailUiState> = combine(
        repo.managedDevices,
        repo.localAliases,
        repo.kindOverrides,
        settings.state,
        localFlags,
    ) { devices, aliases, kindOverrides, appSettings, flags ->
        buildDetailState(devices, aliases, kindOverrides, appSettings, flags)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = buildDetailState(
            devices = repo.managedDevices.value,
            aliases = repo.localAliases.value,
            kindOverrides = repo.kindOverrides.value,
            appSettings = settings.state.value,
            flags = localFlags.value,
        ),
    )

    fun setNoiseMode(mode: NoiseMode) {
        val device = uiState.value.device ?: return
        localFlags.update { it.copy(pendingNoiseMode = mode, errorMessage = null) }

        viewModelScope.launch {
            val result = repo.setNoiseMode(deviceId, mode)
            localFlags.update {
                it.copy(
                    pendingNoiseMode = null,
                    errorMessage = if (result == CommandResult.Success) {
                        null
                    } else {
                        formatCommandFailure(device.name, "change noise mode", result)
                    },
                )
            }
        }
    }

    fun setAncStrength(level: Int) {
        dispatchControl("set ANC strength") { repo.setAncStrength(deviceId, level) }
    }

    fun setTransparencyStrength(level: Int) {
        dispatchControl("set transparency strength") { repo.setTransparencyStrength(deviceId, level) }
    }

    fun setAmbientVolume(level: Int) {
        dispatchControl("set ambient volume") { repo.setAmbientVolume(deviceId, level) }
    }

    fun setTouchLock(locked: Boolean) {
        dispatchControl("update touch lock") { repo.setTouchLock(deviceId, locked) }
    }

    fun requestFindDevice() {
        val device = uiState.value.device ?: return
        if (Capability.FIND_DEVICE !in device.capabilities) {
            localFlags.update { it.copy(errorMessage = "Find device is not supported on this device.") }
            return
        }
        if (device.wearDetected == true) {
            localFlags.update { it.copy(showFindDeviceSafetyConfirmation = true) }
        } else {
            startFindDeviceRing()
        }
    }

    fun confirmFindDevice() {
        localFlags.update { it.copy(showFindSafetyConfirmation = false) }
        startFindDeviceRing()
    }

    fun dismissFindDeviceConfirmation() {
        localFlags.update { it.copy(showFindSafetyConfirmation = false) }
    }

    fun stopFindDevice() {
        localFlags.update { it.copy(isFindingDevice = false) }
    }

    fun renameLocalAlias(alias: String) {
        repo.setLocalAlias(deviceId, alias)
    }

    fun setKindOverride(kind: DeviceKind?) {
        repo.setKindOverride(deviceId, kind)
    }

    fun toggleMoreDetails() {
        localFlags.update { it.copy(isMoreDetailsExpanded = !it.isMoreDetailsExpanded) }
    }

    fun toggleMacReveal() {
        localFlags.update { it.copy(isMacRevealed = !it.isMacRevealed) }
    }

    fun connect() {
        dispatchControl("connect device") { repo.connect(deviceId) }
    }

    fun disconnect() {
        dispatchControl("disconnect device") { repo.disconnect(deviceId) }
    }

    fun dismissError() {
        localFlags.update { it.copy(errorMessage = null) }
    }

    private fun startFindDeviceRing() {
        localFlags.update { it.copy(isFindingDevice = true, errorMessage = null) }
        viewModelScope.launch {
            val result = repo.triggerFindDevice(deviceId)
            if (result != CommandResult.Success) {
                localFlags.update {
                    it.copy(
                        isFindingDevice = false,
                        errorMessage = formatCommandFailure(uiState.value.device?.name, "ring device", result),
                    )
                }
            }
        }
    }

    private fun dispatchControl(action: String, block: suspend () -> CommandResult) {
        viewModelScope.launch {
            val result = block()
            if (result != CommandResult.Success) {
                localFlags.update {
                    it.copy(errorMessage = formatCommandFailure(uiState.value.device?.name, action, result))
                }
            }
        }
    }

    private fun buildDetailState(
        devices: List<ManagedDevice>,
        aliases: Map<String, String>,
        kindOverrides: Map<String, DeviceKind>,
        appSettings: AppSettingsState,
        flags: DetailLocalFlags,
    ): DeviceDetailUiState {
        val rawDevice = devices.firstOrNull { it.id == deviceId }
        val deviceWithPending = if (rawDevice != null && flags.pendingNoiseMode != null) {
            rawDevice.copy(noiseMode = flags.pendingNoiseMode)
        } else {
            rawDevice
        }
        return DeviceDetailUiState(
            device = deviceWithPending,
            originalName = repo.rawDeviceName(deviceId),
            localAlias = aliases[deviceId].orEmpty(),
            kindOverride = kindOverrides[deviceId],
            pendingNoiseMode = flags.pendingNoiseMode,
            isFindingDevice = flags.isFindingDevice,
            showFindDeviceSafetyConfirmation = flags.showFindSafetyConfirmation,
            isMoreDetailsExpanded = flags.isMoreDetailsExpanded,
            isMacRevealed = flags.isMacRevealed,
            maskedMacAddress = repo.maskedMacAddress(deviceId),
            errorMessage = flags.errorMessage,
            hapticsEnabled = appSettings.hapticsEnabled,
            reduceMotion = appSettings.reduceMotion,
        )
    }
}

/**
 * Target equalizer engine selected in the Equalizer screen.
 */
enum class EqEngineTarget {
    DEVICE,
    PHONE,
}

/**
 * UI state for the 10-band Equalizer screen, including preset management and stacking detection.
 */
data class EqualizerUiState(
    val deviceId: String,
    val deviceName: String? = null,
    val supportsDeviceEqPresets: Boolean = false,
    val supportsDeviceEqCustom: Boolean = false,
    val selectedTarget: EqEngineTarget = EqEngineTarget.PHONE,
    val bandsHz: List<Int> = EqBuiltInPresets.bandsHz,
    val gainsDb: List<Float> = List(EqBuiltInPresets.bandsHz.size) { 0f },
    val autoHeadroomEnabled: Boolean = true,
    val preampDb: Float = 0f,
    val isBypassed: Boolean = false,
    val deviceEqActive: Boolean = false,
    val phoneEqActive: Boolean = false,
    val stackingWarning: Boolean = false,
    val builtInPresets: List<EqPreset> = EqBuiltInPresets.all,
    val customPresets: List<EqPreset> = emptyList(),
    val selectedPresetId: String? = "builtin_flat",
    val isTestAudioPlaying: Boolean = false,
    val autoApplyEq: Boolean = false,
    val lastExportedJson: String? = null,
    val errorMessage: String? = null,
)

/**
 * State holder for Device/Phone EQ targets, custom preset CRUD, JSON round-trip, and stacking warnings.
 */
class EqualizerViewModel(
    private val deviceId: String,
    private val repo: DemoDeviceRepository,
    private val settings: AppSettingsStore,
) : ViewModel() {

    private data class EqInternalState(
        val selectedTarget: EqEngineTarget = EqEngineTarget.PHONE,
        val phoneGainsDb: List<Float> = List(EqBuiltInPresets.bandsHz.size) { 0f },
        val phonePresetId: String? = "builtin_flat",
        val phoneEqActive: Boolean = false,
        val deviceGainsDb: List<Float> = List(EqBuiltInPresets.bandsHz.size) { 0f },
        val devicePresetId: String? = "builtin_flat",
        val deviceEqActive: Boolean = false,
        val autoHeadroomEnabled: Boolean = true,
        val isBypassed: Boolean = false,
        val customPresets: List<EqPreset> = emptyList(),
        val isTestAudioPlaying: Boolean = false,
        val lastExportedJson: String? = null,
        val errorMessage: String? = null,
        val nextCustomCounter: Int = 1,
    )

    private val internal = MutableStateFlow(
        repo.deviceEqState.value[deviceId]?.let { existing ->
            EqInternalState(
                deviceGainsDb = existing.gainsDb,
                devicePresetId = existing.selectedPresetId,
                deviceEqActive = existing.isEnabled,
            )
        } ?: EqInternalState(),
    )

    val uiState: StateFlow<EqualizerUiState> = combine(
        repo.managedDevices,
        settings.state,
        internal,
    ) { devices, appSettings, state ->
        buildEqUiState(devices, appSettings, state)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = buildEqUiState(
            devices = repo.managedDevices.value,
            appSettings = settings.state.value,
            state = internal.value,
        ),
    )

    fun selectTarget(target: EqEngineTarget) {
        val current = uiState.value
        if (target == EqEngineTarget.DEVICE &&
            !current.supportsDeviceEqPresets &&
            !current.supportsDeviceEqCustom
        ) {
            internal.update {
                it.copy(errorMessage = "Device-resident EQ is not supported on this device.")
            }
            return
        }
        internal.update { it.copy(selectedTarget = target, errorMessage = null) }
    }

    fun setPhoneEqActive(active: Boolean) {
        internal.update { it.copy(phoneEqActive = active, errorMessage = null) }
    }

    fun setDeviceEqActive(active: Boolean) {
        val current = uiState.value
        if (active && !current.supportsDeviceEqPresets && !current.supportsDeviceEqCustom) {
            internal.update {
                it.copy(errorMessage = "Device-resident EQ is not supported on this device.")
            }
            return
        }
        internal.update { it.copy(deviceEqActive = active, errorMessage = null) }
        val state = internal.value
        if (current.supportsDeviceEqPresets || current.supportsDeviceEqCustom) {
            pushDeviceEqToRepo(
                presetId = state.devicePresetId,
                gainsDb = state.deviceGainsDb,
                enabled = active,
            )
        }
    }

    fun setBandGain(bandIndex: Int, gainDb: Float) {
        if (bandIndex !in EqBuiltInPresets.bandsHz.indices) return
        val clamped = gainDb.coerceIn(EqBuiltInPresets.MIN_GAIN_DB, EqBuiltInPresets.MAX_GAIN_DB)
        val current = uiState.value

        if (current.selectedTarget == EqEngineTarget.DEVICE && !current.supportsDeviceEqCustom) {
            internal.update {
                it.copy(errorMessage = "This device supports built-in EQ presets only.")
            }
            return
        }

        internal.update { state ->
            when (state.selectedTarget) {
                EqEngineTarget.PHONE -> {
                    val updated = state.phoneGainsDb.toMutableList().apply { this[bandIndex] = clamped }
                    state.copy(
                        phoneGainsDb = updated,
                        phonePresetId = null,
                        phoneEqActive = true,
                        errorMessage = null,
                    )
                }

                EqEngineTarget.DEVICE -> {
                    val updated = state.deviceGainsDb.toMutableList().apply { this[bandIndex] = clamped }
                    state.copy(
                        deviceGainsDb = updated,
                        devicePresetId = null,
                        deviceEqActive = true,
                        errorMessage = null,
                    )
                }
            }
        }

        if (internal.value.selectedTarget == EqEngineTarget.DEVICE) {
            val state = internal.value
            pushDeviceEqToRepo(
                presetId = null,
                gainsDb = state.deviceGainsDb,
                enabled = state.deviceEqActive,
            )
        }
    }

    fun selectPreset(presetId: String) {
        val preset = (EqBuiltInPresets.all + internal.value.customPresets)
            .firstOrNull { it.id == presetId }
            ?: run {
                internal.update { it.copy(errorMessage = "Preset not found: $presetId") }
                return
            }

        val isNonFlat = preset.id != "builtin_flat"
        internal.update { state ->
            when (state.selectedTarget) {
                EqEngineTarget.PHONE -> state.copy(
                    phoneGainsDb = preset.gainsDb,
                    phonePresetId = preset.id,
                    phoneEqActive = isNonFlat,
                    errorMessage = null,
                )

                EqEngineTarget.DEVICE -> state.copy(
                    deviceGainsDb = preset.gainsDb,
                    devicePresetId = preset.id,
                    deviceEqActive = isNonFlat,
                    errorMessage = null,
                )
            }
        }

        if (internal.value.selectedTarget == EqEngineTarget.DEVICE) {
            val targetPresetId = if (preset.isBuiltIn || uiState.value.supportsDeviceEqCustom) {
                preset.id
            } else {
                null
            }
            pushDeviceEqToRepo(
                presetId = targetPresetId,
                gainsDb = preset.gainsDb,
                enabled = isNonFlat,
            )
        }
    }

    fun setAutoHeadroomEnabled(enabled: Boolean) {
        internal.update { it.copy(autoHeadroomEnabled = enabled) }
    }

    fun toggleBypass() {
        internal.update { it.copy(isBypassed = !it.isBypassed) }
    }

    fun setBypassed(bypassed: Boolean) {
        internal.update { it.copy(isBypassed = bypassed) }
    }

    fun toggleTestAudio() {
        internal.update { it.copy(isTestAudioPlaying = !it.isTestAudioPlaying) }
    }

    fun createCustomPreset(
        name: String,
        gainsDb: List<Float> = uiState.value.gainsDb,
    ): EqPreset? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            internal.update { it.copy(errorMessage = "Preset name cannot be empty.") }
            return null
        }
        val normalizedGains = normalizeBandList(gainsDb)
        val counter = internal.value.nextCustomCounter
        val id = generateUniquePresetId(trimmed, counter, internal.value.customPresets)
        val created = EqPreset(
            id = id,
            name = trimmed,
            gainsDb = normalizedGains,
            isBuiltIn = false,
        )
        internal.update { state ->
            when (state.selectedTarget) {
                EqEngineTarget.PHONE -> state.copy(
                    customPresets = state.customPresets + created,
                    phoneGainsDb = normalizedGains,
                    phonePresetId = created.id,
                    nextCustomCounter = state.nextCustomCounter + 1,
                    errorMessage = null,
                )

                EqEngineTarget.DEVICE -> state.copy(
                    customPresets = state.customPresets + created,
                    deviceGainsDb = normalizedGains,
                    devicePresetId = created.id,
                    nextCustomCounter = state.nextCustomCounter + 1,
                    errorMessage = null,
                )
            }
        }
        return created
    }

    fun renameCustomPreset(presetId: String, newName: String): Boolean {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            internal.update { it.copy(errorMessage = "Preset name cannot be empty.") }
            return false
        }
        val exists = internal.value.customPresets.any { it.id == presetId && !it.isBuiltIn }
        if (!exists) {
            internal.update { it.copy(errorMessage = "Only custom presets can be renamed.") }
            return false
        }
        internal.update { state ->
            state.copy(
                customPresets = state.customPresets.map { preset ->
                    if (preset.id == presetId) preset.copy(name = trimmed) else preset
                },
                errorMessage = null,
            )
        }
        return true
    }

    fun duplicatePreset(presetId: String, newName: String? = null): EqPreset? {
        val source = (EqBuiltInPresets.all + internal.value.customPresets)
            .firstOrNull { it.id == presetId }
            ?: run {
                internal.update { it.copy(errorMessage = "Preset not found: $presetId") }
                return null
            }

        val resolvedName = newName?.trim()?.takeIf { it.isNotEmpty() } ?: "${source.name} Copy"
        val counter = internal.value.nextCustomCounter
        val id = generateUniquePresetId(resolvedName, counter, internal.value.customPresets)
        val duplicate = source.copy(
            id = id,
            name = resolvedName,
            isBuiltIn = false,
        )
        internal.update { state ->
            state.copy(
                customPresets = state.customPresets + duplicate,
                nextCustomCounter = state.nextCustomCounter + 1,
                errorMessage = null,
            )
        }
        return duplicate
    }

    fun deleteCustomPreset(presetId: String): Boolean {
        val target = internal.value.customPresets.firstOrNull { it.id == presetId && !it.isBuiltIn }
            ?: return false
        internal.update { state ->
            state.copy(
                customPresets = state.customPresets.filterNot { it.id == target.id },
                phonePresetId = if (state.phonePresetId == target.id) null else state.phonePresetId,
                devicePresetId = if (state.devicePresetId == target.id) null else state.devicePresetId,
                errorMessage = null,
            )
        }
        return true
    }

    fun reorderCustomPresets(fromIndex: Int, toIndex: Int) {
        internal.update { state ->
            val list = state.customPresets.toMutableList()
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) {
                return@update state
            }
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            state.copy(customPresets = list)
        }
    }

    fun exportCustomPresetsJson(): String {
        val exported = EqBuiltInPresets.exportPresetsJson(internal.value.customPresets)
        internal.update { it.copy(lastExportedJson = exported, errorMessage = null) }
        return exported
    }

    fun importPresetsJson(rawJson: String): Result<List<EqPreset>> {
        val result = EqBuiltInPresets.importPresetsJson(rawJson)
        return result.map { imported ->
            val existingIds = internal.value.customPresets.mapTo(mutableSetOf()) { it.id }
            val builtInIds = EqBuiltInPresets.all.mapTo(mutableSetOf()) { it.id }
            var counter = internal.value.nextCustomCounter

            val normalized = imported.map { preset ->
                val candidateId = if (preset.id.isNotBlank() &&
                    preset.id !in existingIds &&
                    preset.id !in builtInIds
                ) {
                    preset.id
                } else {
                    val generated = generateUniquePresetId(preset.name, counter, emptyList(), existingIds + builtInIds)
                    counter += 1
                    generated
                }
                existingIds += candidateId
                preset.copy(id = candidateId, isBuiltIn = false)
            }

            internal.update { state ->
                state.copy(
                    customPresets = state.customPresets + normalized,
                    nextCustomCounter = counter,
                    errorMessage = null,
                )
            }
            normalized
        }.onFailure { error ->
            internal.update {
                it.copy(errorMessage = error.message ?: "Invalid equalizer presets JSON.")
            }
        }
    }

    fun dismissError() {
        internal.update { it.copy(errorMessage = null) }
    }

    private fun pushDeviceEqToRepo(
        presetId: String?,
        gainsDb: List<Float>,
        enabled: Boolean,
    ) {
        viewModelScope.launch {
            val result = repo.setDeviceEq(
                deviceId = deviceId,
                presetId = presetId,
                gainsDb = gainsDb,
                enabled = enabled,
            )
            if (result != CommandResult.Success) {
                internal.update {
                    it.copy(errorMessage = formatCommandFailure(uiState.value.deviceName, "apply device EQ", result))
                }
            }
        }
    }

    private fun buildEqUiState(
        devices: List<ManagedDevice>,
        appSettings: AppSettingsState,
        state: EqInternalState,
    ): EqualizerUiState {
        val device = devices.firstOrNull { it.id == deviceId }
        val supportsPresets = device?.let { Capability.DEVICE_EQ_PRESETS in it.capabilities } ?: false
        val supportsCustom = device?.let { Capability.DEVICE_EQ_CUSTOM in it.capabilities } ?: false
        val effectiveDeviceActive = state.deviceEqActive
        val activeGains = when (state.selectedTarget) {
            EqEngineTarget.PHONE -> state.phoneGainsDb
            EqEngineTarget.DEVICE -> state.deviceGainsDb
        }
        val activePresetId = when (state.selectedTarget) {
            EqEngineTarget.PHONE -> state.phonePresetId
            EqEngineTarget.DEVICE -> state.devicePresetId
        }
        val preamp = if (state.autoHeadroomEnabled) {
            EqBuiltInPresets.computeAutoHeadroomDb(activeGains)
        } else {
            0f
        }

        return EqualizerUiState(
            deviceId = deviceId,
            deviceName = device?.name,
            supportsDeviceEqPresets = supportsPresets,
            supportsDeviceEqCustom = supportsCustom,
            selectedTarget = state.selectedTarget,
            bandsHz = EqBuiltInPresets.bandsHz,
            gainsDb = activeGains,
            autoHeadroomEnabled = state.autoHeadroomEnabled,
            preampDb = preamp,
            isBypassed = state.isBypassed,
            deviceEqActive = effectiveDeviceActive,
            phoneEqActive = state.phoneEqActive,
            stackingWarning = effectiveDeviceActive && state.phoneEqActive,
            builtInPresets = EqBuiltInPresets.all,
            customPresets = state.customPresets,
            selectedPresetId = activePresetId,
            isTestAudioPlaying = state.isTestAudioPlaying,
            autoApplyEq = appSettings.autoApplyEq,
            lastExportedJson = state.lastExportedJson,
            errorMessage = state.errorMessage,
        )
    }

    private fun normalizeBandList(gainsDb: List<Float>): List<Float> {
        val targetSize = EqBuiltInPresets.bandsHz.size
        return List(targetSize) { index ->
            val raw = gainsDb.getOrElse(index) { 0f }
            if (raw.isFinite()) {
                raw.coerceIn(EqBuiltInPresets.MIN_GAIN_DB, EqBuiltInPresets.MAX_GAIN_DB)
            } else {
                0f
            }
        }
    }

    private fun generateUniquePresetId(
        name: String,
        counter: Int,
        existingCustom: List<EqPreset>,
        extraTakenIds: Set<String> = emptySet(),
    ): String {
        val slug = name.lowercase(Locale.ROOT)
            .replace(NON_ALNUM_REGEX, "_")
            .trim('_')
            .ifEmpty { "preset" }
        val taken = existingCustom.mapTo(mutableSetOf()) { it.id } + extraTakenIds
        var index = counter
        var candidate = "custom_${slug}_$index"
        while (candidate in taken) {
            index += 1
            candidate = "custom_${slug}_$index"
        }
        return candidate
    }

    private companion object {
        val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
    }
}

/**
 * Single radar dot positioned on the Scan screen's animated radar canvas.
 */
data class ScanRadarBlip(
    val device: DiscoveredBluetoothDevice,
    val angleDegrees: Float,
    val distanceFraction: Float,
    val discoveredOrder: Int,
)

/**
 * UI state for the Scan & Pair screen.
 */
data class ScanUiState(
    val isScanning: Boolean = false,
    val audioDevicesOnly: Boolean = true,
    val allDiscovered: List<DiscoveredBluetoothDevice> = emptyList(),
    val visibleDevices: List<DiscoveredBluetoothDevice> = emptyList(),
    val radarBlips: List<ScanRadarBlip> = emptyList(),
    val pairingDeviceId: String? = null,
    val connectBurstDevice: ManagedDevice? = null,
    val errorMessage: String? = null,
)

/**
 * State holder for simulated Bluetooth scanning, audio-only filtering, and CDM Connect Burst.
 */
class ScanViewModel(
    private val repo: DemoDeviceRepository,
) : ViewModel() {

    private data class ScanInternalState(
        val isScanning: Boolean = false,
        val audioDevicesOnly: Boolean = true,
        val discoveredBlips: List<ScanRadarBlip> = emptyList(),
        val pairingDeviceId: String? = null,
        val connectBurstDevice: ManagedDevice? = null,
        val errorMessage: String? = null,
    )

    private val internal = MutableStateFlow(ScanInternalState())
    private var scanJob: Job? = null

    val uiState: StateFlow<ScanUiState> = combine(
        repo.discoveredDevices,
        internal,
    ) { discovered, state ->
        buildScanUiState(discovered, state)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = buildScanUiState(repo.discoveredDevices.value, internal.value),
    )

    fun startScan() {
        scanJob?.cancel()
        internal.update {
            it.copy(
                isScanning = true,
                discoveredBlips = emptyList(),
                errorMessage = null,
            )
        }

        scanJob = viewModelScope.launch {
            val candidates = repo.discoveredDevices.value
            candidates.forEachIndexed { index, device ->
                delay(SCAN_BLIP_DELAY_MS)
                val angle = ((index * 95) + 30) % 360
                val rssi = device.rssiDbm ?: -65
                val distance = ((-rssi - 35f) / 55f).coerceIn(0.22f, 0.9f)
                val blip = ScanRadarBlip(
                    device = device,
                    angleDegrees = angle.toFloat(),
                    distanceFraction = distance,
                    discoveredOrder = index + 1,
                )
                internal.update { state ->
                    state.copy(discoveredBlips = state.discoveredBlips + blip)
                }
            }
            internal.update { it.copy(isScanning = false) }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        internal.update { it.copy(isScanning = false) }
    }

    fun setAudioDevicesOnly(audioOnly: Boolean) {
        internal.update { it.copy(audioDevicesOnly = audioOnly) }
    }

    fun toggleAudioDevicesOnly() {
        internal.update { it.copy(audioDevicesOnly = !it.audioDevicesOnly) }
    }

    fun pairWithCompanionDeviceManager(deviceId: String) {
        internal.update { it.copy(pairingDeviceId = deviceId, errorMessage = null) }
        viewModelScope.launch {
            val result = repo.pairDiscoveredDevice(deviceId)
            result.onSuccess { pairedDevice ->
                internal.update {
                    it.copy(
                        pairingDeviceId = null,
                        connectBurstDevice = pairedDevice,
                    )
                }
            }.onFailure { error ->
                internal.update {
                    it.copy(
                        pairingDeviceId = null,
                        errorMessage = error.message ?: "Failed to pair device.",
                    )
                }
            }
        }
    }

    fun dismissConnectBurst() {
        internal.update { it.copy(connectBurstDevice = null) }
    }

    fun dismissError() {
        internal.update { it.copy(errorMessage = null) }
    }

    private fun buildScanUiState(
        discovered: List<DiscoveredBluetoothDevice>,
        state: ScanInternalState,
    ): ScanUiState {
        val visible = if (state.audioDevicesOnly) {
            discovered.filter(::isAudioDevice)
        } else {
            discovered
        }
        val visibleBlips = if (state.audioDevicesOnly) {
            state.discoveredBlips.filter { isAudioDevice(it.device) }
        } else {
            state.discoveredBlips
        }
        return ScanUiState(
            isScanning = state.isScanning,
            audioDevicesOnly = state.audioDevicesOnly,
            allDiscovered = discovered,
            visibleDevices = visible,
            radarBlips = visibleBlips,
            pairingDeviceId = state.pairingDeviceId,
            connectBurstDevice = state.connectBurstDevice,
            errorMessage = state.errorMessage,
        )
    }

    private fun isAudioDevice(device: DiscoveredBluetoothDevice): Boolean =
        device.kind != DeviceKind.OTHER

    companion object {
        const val SCAN_BLIP_DELAY_MS: Long = 200L
    }
}

/**
 * UI state for the Settings & Diagnostics screen.
 */
data class SettingsUiState(
    val settings: AppSettingsState = AppSettingsState(),
    val diagnosticLogs: List<DiagnosticLogEntry> = emptyList(),
    val filteredLogs: List<DiagnosticLogEntry> = emptyList(),
    val selectedMinLevel: DiagnosticLevel = DiagnosticLevel.DEBUG,
    val tagFilter: String = "",
)

/**
 * State holder for theme/feature preferences and redacted diagnostic log inspection.
 */
class SettingsViewModel(
    private val repo: DemoDeviceRepository,
    private val settingsStore: AppSettingsStore,
) : ViewModel() {

    private val minLevel = MutableStateFlow(DiagnosticLevel.DEBUG)
    private val tagQuery = MutableStateFlow("")

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsStore.state,
        repo.diagnosticLogs,
        minLevel,
        tagQuery,
    ) { appSettings, logs, level, query ->
        buildSettingsUiState(appSettings, logs, level, query)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = buildSettingsUiState(
            appSettings = settingsStore.state.value,
            logs = repo.diagnosticLogs.value,
            level = minLevel.value,
            query = tagQuery.value,
        ),
    )

    fun setThemeMode(mode: SynergyThemeMode) = settingsStore.setThemeMode(mode)

    fun setColorSource(source: SynergyColorSource) = settingsStore.setColorSource(source)

    fun setHapticsEnabled(enabled: Boolean) = settingsStore.setHapticsEnabled(enabled)

    fun setReduceMotion(enabled: Boolean) = settingsStore.setReduceMotion(enabled)

    fun setConnectPopupEnabled(enabled: Boolean) = settingsStore.setConnectPopupEnabled(enabled)

    fun setOngoingNotificationEnabled(enabled: Boolean) =
        settingsStore.setOngoingNotificationEnabled(enabled)

    fun setAutoApplyEq(enabled: Boolean) = settingsStore.setAutoApplyEq(enabled)

    fun setDemoModeEnabled(enabled: Boolean) = settingsStore.setDemoModeEnabled(enabled)

    fun setMicVisualizerOptIn(optIn: Boolean) = settingsStore.setMicVisualizerOptIn(optIn)

    fun resetDefaults() = settingsStore.resetDefaults()

    fun setMinLevelFilter(level: DiagnosticLevel) {
        minLevel.value = level
    }

    fun setTagFilter(query: String) {
        tagQuery.value = query
    }

    fun clearDiagnosticLogs() {
        repo.clearDiagnosticLogs()
    }

    fun buildRedactedShareText(): String {
        val current = uiState.value
        val header = buildString {
            appendLine("Synergy Diagnostics Report (Redacted)")
            appendLine("DemoMode=${current.settings.demoModeEnabled} | Entries=${current.filteredLogs.size}")
            appendLine("---")
        }
        val body = current.filteredLogs.joinToString(separator = "\n") { entry ->
            val sanitizedMessage = entry.message.replace(MAC_REGEX, "[REDACTED_MAC]")
            val devicePart = entry.deviceId?.let { " [$it]" } ?: ""
            "[${entry.timestampEpochMs}] [${entry.level.name}] [${entry.tag}]$devicePart $sanitizedMessage"
        }
        return if (body.isEmpty()) "$header(no matching diagnostic entries)" else "$header$body"
    }

    private fun buildSettingsUiState(
        appSettings: AppSettingsState,
        logs: List<DiagnosticLogEntry>,
        level: DiagnosticLevel,
        query: String,
    ): SettingsUiState {
        val normalizedQuery = query.trim()
        val filtered = logs.filter { entry ->
            val passesLevel = entry.level.ordinal >= level.ordinal
            val passesQuery = normalizedQuery.isEmpty() ||
                entry.tag.contains(normalizedQuery, ignoreCase = true) ||
                entry.message.contains(normalizedQuery, ignoreCase = true)
            passesLevel && passesQuery
        }
        return SettingsUiState(
            settings = appSettings,
            diagnosticLogs = logs,
            filteredLogs = filtered,
            selectedMinLevel = level,
            tagFilter = query,
        )
    }

    private companion object {
        val MAC_REGEX = Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")
    }
}

private fun formatCommandFailure(
    deviceName: String?,
    action: String,
    result: CommandResult,
): String {
    val label = deviceName ?: "device"
    return when (result) {
        CommandResult.Success -> ""
        CommandResult.Timeout -> "Timed out trying to $action on $label."
        CommandResult.NotConnected -> "$label is not connected."
        is CommandResult.Rejected -> "Rejected $action on $label: ${result.reason}"
        is CommandResult.Unsupported -> "Unsupported on $label: ${result.reason}"
    }
}
