package io.github.aotlover9baseeth.synergy.ui.state

import android.content.IntentSender
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.aotlover9baseeth.synergy.audio.EqBuiltInPresets
import io.github.aotlover9baseeth.synergy.audio.EqPreset
import io.github.aotlover9baseeth.synergy.audio.EqTestAudioPlayer
import io.github.aotlover9baseeth.synergy.audio.PhoneAudioFxCapabilities
import io.github.aotlover9baseeth.synergy.audio.PhoneEqEngine
import io.github.aotlover9baseeth.synergy.audio.PhoneEqParameters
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
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * UI state for the Home screen across Live Mode and all 8 [DemoHomeScenario] modes.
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
class HomeViewModel private constructor(
    private val repo: HybridDeviceRepository,
    private val settingsState: StateFlow<AppSettingsState>,
    private val ownedScope: CoroutineScope? = null,
) : ViewModel() {

    constructor(
        repo: HybridDeviceRepository,
        preferencesStore: SynergyPreferencesStore? = null,
    ) : this(
        repo = repo,
        settingsState = preferencesStore?.state
            ?: MutableStateFlow(AppSettingsState(demoModeEnabled = false)),
    )

    constructor(
        repo: DemoDeviceRepository,
        settings: AppSettingsStore,
    ) : this(
        repo = repo,
        settings = settings,
        ownedScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
    )

    private constructor(
        repo: DemoDeviceRepository,
        settings: AppSettingsStore,
        ownedScope: CoroutineScope,
    ) : this(
        repo = HybridDeviceRepository(
            demoRepository = repo,
            liveRepository = repo,
            settingsStore = settings,
            scope = ownedScope,
        ),
        settingsState = settings.state,
        ownedScope = ownedScope,
    )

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
        settingsState,
    ) { optimistic, pending, refreshing, error, appSettings ->
        HomeInternalFlags(
            optimisticModes = optimistic,
            pending = pending,
            refreshing = refreshing,
            error = error,
            settingsState = appSettings,
        )
    }

    private val liveBluetoothFlags = combine(
        repo.liveHasConnectPermission,
        repo.liveIsBluetoothEnabled,
    ) { hasPermission, btEnabled ->
        hasPermission to btEnabled
    }

    val uiState: StateFlow<HomeUiState> = combine(
        repo.homeScenario,
        repo.managedDevices,
        repo.activeDevice,
        internalFlags,
        liveBluetoothFlags,
    ) { scenario, devices, active, flags, (liveHasPermission, liveBtEnabled) ->
        buildHomeUiState(
            scenario = scenario,
            devices = devices,
            active = active,
            flags = flags,
            liveHasPermission = liveHasPermission,
            liveBluetoothEnabled = liveBtEnabled,
        )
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
                settingsState = settingsState.value,
            ),
            liveHasPermission = repo.liveHasConnectPermission.value,
            liveBluetoothEnabled = repo.liveIsBluetoothEnabled.value,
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

    override fun onCleared() {
        ownedScope?.cancel()
        super.onCleared()
    }

    private fun buildHomeUiState(
        scenario: DemoHomeScenario,
        devices: List<ManagedDevice>,
        active: ManagedDevice?,
        flags: HomeInternalFlags,
        liveHasPermission: Boolean,
        liveBluetoothEnabled: Boolean,
    ): HomeUiState {
        val overlaidDevices = devices.map { device ->
            val pendingMode = flags.optimisticModes[device.id]
            if (pendingMode != null) device.copy(noiseMode = pendingMode) else device
        }
        val overlaidActive = active?.let { current ->
            val pendingMode = flags.optimisticModes[current.id]
            if (pendingMode != null) current.copy(noiseMode = pendingMode) else current
        }

        val isDemo = flags.settingsState.demoModeEnabled
        val hasBluetoothPermission = if (isDemo) {
            scenario != DemoHomeScenario.NO_PERMISSION
        } else {
            liveHasPermission
        }
        val isBluetoothEnabled = if (isDemo) {
            scenario != DemoHomeScenario.BLUETOOTH_OFF
        } else {
            liveBluetoothEnabled
        }
        val isLoading = if (isDemo) {
            scenario == DemoHomeScenario.LOADING
        } else {
            false
        }
        val scenarioError = if (isDemo && scenario == DemoHomeScenario.ERROR) {
            "Demo Bluetooth service error: GATT session failed (simulated)."
        } else {
            null
        }

        return HomeUiState(
            scenario = scenario,
            isLoading = isLoading,
            isRefreshing = flags.refreshing,
            hasBluetoothPermission = hasBluetoothPermission,
            isBluetoothEnabled = isBluetoothEnabled,
            devices = overlaidDevices,
            activeDevice = overlaidActive,
            pendingNoiseMode = flags.pending?.second,
            pendingDeviceId = flags.pending?.first,
            errorMessage = flags.error ?: scenarioError,
            demoModeEnabled = isDemo,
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
class DeviceDetailViewModel private constructor(
    private val deviceId: String,
    private val repo: HybridDeviceRepository,
    private val settingsState: StateFlow<AppSettingsState>,
    private val ownedScope: CoroutineScope? = null,
) : ViewModel() {

    constructor(
        deviceId: String,
        repo: HybridDeviceRepository,
        preferencesStore: SynergyPreferencesStore? = null,
    ) : this(
        deviceId = deviceId,
        repo = repo,
        settingsState = preferencesStore?.state
            ?: MutableStateFlow(AppSettingsState(demoModeEnabled = false)),
    )

    constructor(
        deviceId: String,
        repo: DemoDeviceRepository,
        settings: AppSettingsStore,
    ) : this(
        deviceId = deviceId,
        repo = repo,
        settings = settings,
        ownedScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
    )

    private constructor(
        deviceId: String,
        repo: DemoDeviceRepository,
        settings: AppSettingsStore,
        ownedScope: CoroutineScope,
    ) : this(
        deviceId = deviceId,
        repo = HybridDeviceRepository(
            demoRepository = repo,
            liveRepository = repo,
            settingsStore = settings,
            scope = ownedScope,
        ),
        settingsState = settings.state,
        ownedScope = ownedScope,
    )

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
        settingsState,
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
            appSettings = settingsState.value,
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

    fun setWearingDetection(enabled: Boolean) {
        dispatchControl("update wear detection") { repo.setWearingDetection(deviceId, enabled) }
    }

    fun retryVendorSession() {
        localFlags.update { it.copy(errorMessage = null) }
        dispatchControl("reconnect device control channel") { repo.connect(deviceId) }
    }

    fun requestFindDevice() {
        val device = uiState.value.device ?: return
        if (Capability.FIND_DEVICE !in device.capabilities) {
            localFlags.update { it.copy(errorMessage = "Find device is not supported on this device.") }
            return
        }
        if (device.wearDetected == true) {
            localFlags.update { it.copy(showFindSafetyConfirmation = true) }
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
        localFlags.update { it.copy(isFindingDevice = false, errorMessage = null) }
        viewModelScope.launch {
            val result = repo.sendCommand(deviceId, DeviceCommand.SetFindDevice(active = false))
            if (result != CommandResult.Success && result !is CommandResult.Unsupported) {
                localFlags.update {
                    it.copy(errorMessage = formatCommandFailure(uiState.value.device?.name, "stop ringing", result))
                }
            }
        }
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

    override fun onCleared() {
        ownedScope?.cancel()
        super.onCleared()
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
    val phoneBackendStatus: String = "",
    val bassBoostPercent: Float = 0f,
    val virtualizerPercent: Float = 0f,
    val bassBoostSupported: Boolean = false,
    val virtualizerSupported: Boolean = false,
    val allowSessionZeroFallback: Boolean = false,
)

/**
 * State holder for Device/Phone EQ targets, custom preset CRUD, JSON round-trip, and stacking warnings.
 */
class EqualizerViewModel private constructor(
    private val deviceId: String,
    private val repo: HybridDeviceRepository,
    private val settingsState: StateFlow<AppSettingsState>,
    private val preferencesStore: SynergyPreferencesStore?,
    private val phoneEqEngine: PhoneEqEngine? = null,
    private val testAudioPlayer: EqTestAudioPlayer? = null,
    private val ownedScope: CoroutineScope? = null,
) : ViewModel() {

    constructor(
        deviceId: String,
        repo: HybridDeviceRepository,
        preferencesStore: SynergyPreferencesStore? = null,
        phoneEqEngine: PhoneEqEngine? = null,
        testAudioPlayer: EqTestAudioPlayer? = null,
    ) : this(
        deviceId = deviceId,
        repo = repo,
        settingsState = preferencesStore?.state
            ?: MutableStateFlow(AppSettingsState(demoModeEnabled = false)),
        preferencesStore = preferencesStore,
        phoneEqEngine = phoneEqEngine,
        testAudioPlayer = testAudioPlayer,
    )

    constructor(
        deviceId: String,
        repo: DemoDeviceRepository,
        settings: AppSettingsStore,
    ) : this(
        deviceId = deviceId,
        repo = repo,
        settings = settings,
        ownedScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
    )

    private constructor(
        deviceId: String,
        repo: DemoDeviceRepository,
        settings: AppSettingsStore,
        ownedScope: CoroutineScope,
    ) : this(
        deviceId = deviceId,
        repo = HybridDeviceRepository(
            demoRepository = repo,
            liveRepository = repo,
            settingsStore = settings,
            scope = ownedScope,
        ),
        settingsState = settings.state,
        preferencesStore = null,
        phoneEqEngine = null,
        testAudioPlayer = null,
        ownedScope = ownedScope,
    )

    private data class EqInternalState(
        val selectedTarget: EqEngineTarget = EqEngineTarget.PHONE,
        val phoneGainsDb: List<Float> = List(EqBuiltInPresets.bandsHz.size) { 0f },
        val phonePresetId: String? = BUILTIN_FLAT_ID,
        val phoneEqActive: Boolean = false,
        val deviceGainsDb: List<Float> = List(EqBuiltInPresets.bandsHz.size) { 0f },
        val devicePresetId: String? = BUILTIN_FLAT_ID,
        val deviceEqActive: Boolean = false,
        val autoHeadroomEnabled: Boolean = true,
        val manualPreampDb: Float = 0f,
        val isBypassed: Boolean = false,
        val bassBoostPercent: Float = 0f,
        val virtualizerPercent: Float = 0f,
        val allowSessionZeroFallback: Boolean = false,
        val customPresets: List<EqPreset> = emptyList(),
        val isTestAudioPlaying: Boolean = false,
        val lastExportedJson: String? = null,
        val errorMessage: String? = null,
        val nextCustomCounter: Int = 1,
    )

    private var hasUserModifiedPhonePreset = false
    private var hasUserModifiedDeviceEq = false

    private val internal = MutableStateFlow(createInitialEqState())

    init {
        val store = preferencesStore
        if (store != null) {
            viewModelScope.launch {
                store.customEqPresets.collect { persistedCustom ->
                    internal.update { state ->
                        val updated = state.copy(
                            customPresets = persistedCustom,
                            nextCustomCounter = maxOf(state.nextCustomCounter, persistedCustom.size + 1),
                        )
                        if (!hasUserModifiedPhonePreset) {
                            applyPersistedDevicePresetIfAvailable(
                                state = updated,
                                persistedPresetId = store.perDevicePresetIds.value[deviceId],
                            )
                        } else {
                            updated
                        }
                    }
                    syncPhoneEqEngine()
                }
            }

            viewModelScope.launch {
                store.perDevicePresetIds.collect { perDeviceMap ->
                    if (!hasUserModifiedPhonePreset) {
                        val persistedId = perDeviceMap[deviceId]
                        internal.update { state ->
                            applyPersistedDevicePresetIfAvailable(
                                state = state,
                                persistedPresetId = persistedId,
                            )
                        }
                        syncPhoneEqEngine()
                    }
                }
            }
        }

        viewModelScope.launch {
            repo.deviceEqState.collect { deviceEqMap ->
                val reported = deviceEqMap[deviceId] ?: return@collect
                if (!hasUserModifiedDeviceEq) {
                    internal.update { state ->
                        state.copy(
                            deviceGainsDb = normalizeBandList(reported.gainsDb),
                            devicePresetId = reported.selectedPresetId ?: state.devicePresetId,
                            deviceEqActive = reported.isEnabled,
                        )
                    }
                }
            }
        }

        syncPhoneEqEngine()
    }

    private val phoneCapsFlow: StateFlow<PhoneAudioFxCapabilities> =
        phoneEqEngine?.capabilities
            ?: MutableStateFlow(PhoneAudioFxCapabilities()).asStateFlow()

    val uiState: StateFlow<EqualizerUiState> = combine(
        repo.managedDevices,
        settingsState,
        internal,
        phoneCapsFlow,
    ) { devices, appSettings, state, phoneCaps ->
        buildEqUiState(devices, appSettings, state, phoneCaps)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = buildEqUiState(
            devices = repo.managedDevices.value,
            appSettings = settingsState.value,
            state = internal.value,
            phoneCaps = phoneCapsFlow.value,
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
        hasUserModifiedPhonePreset = true
        internal.update { it.copy(phoneEqActive = active, errorMessage = null) }
        syncPhoneEqEngine()
    }

    fun setDeviceEqActive(active: Boolean) {
        hasUserModifiedDeviceEq = true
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

        if (current.selectedTarget == EqEngineTarget.PHONE) {
            hasUserModifiedPhonePreset = true
        } else {
            hasUserModifiedDeviceEq = true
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

        if (internal.value.selectedTarget == EqEngineTarget.PHONE) {
            preferencesStore?.setDevicePresetId(deviceId, null)
            syncPhoneEqEngine()
        } else {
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

        val isNonFlat = preset.id != BUILTIN_FLAT_ID
        if (internal.value.selectedTarget == EqEngineTarget.PHONE) {
            hasUserModifiedPhonePreset = true
        } else {
            hasUserModifiedDeviceEq = true
        }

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

        if (internal.value.selectedTarget == EqEngineTarget.PHONE) {
            preferencesStore?.setDevicePresetId(deviceId, preset.id)
            syncPhoneEqEngine()
        } else {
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
        syncPhoneEqEngine()
    }

    fun setManualPreampDb(preampDb: Float) {
        val clamped = preampDb.coerceIn(EqBuiltInPresets.MIN_GAIN_DB, EqBuiltInPresets.MAX_GAIN_DB)
        internal.update {
            it.copy(
                autoHeadroomEnabled = false,
                manualPreampDb = clamped,
            )
        }
        syncPhoneEqEngine()
    }

    fun setBassBoostPercent(percent: Float) {
        val clamped = percent.coerceIn(0f, 100f)
        internal.update { it.copy(bassBoostPercent = clamped) }
        syncPhoneEqEngine()
    }

    fun setVirtualizerPercent(percent: Float) {
        val clamped = percent.coerceIn(0f, 100f)
        internal.update { it.copy(virtualizerPercent = clamped) }
        syncPhoneEqEngine()
    }

    fun setAllowSessionZeroFallback(enabled: Boolean) {
        internal.update { it.copy(allowSessionZeroFallback = enabled) }
        phoneEqEngine?.setAllowSessionZeroFallback(enabled)
    }

    fun toggleBypass() {
        internal.update { it.copy(isBypassed = !it.isBypassed) }
        syncPhoneEqEngine()
    }

    fun setBypassed(bypassed: Boolean) {
        internal.update { it.copy(isBypassed = bypassed) }
        syncPhoneEqEngine()
    }

    fun toggleTestAudio() {
        val turningOn = !internal.value.isTestAudioPlaying
        val player = testAudioPlayer
        if (player != null) {
            if (turningOn) {
                player.start()
                val sessionId = player.audioSessionId
                if (player.isPlaying && sessionId > 0) {
                    phoneEqEngine?.attachTestSession(sessionId)
                    syncPhoneEqEngine()
                }
                internal.update { it.copy(isTestAudioPlaying = player.isPlaying) }
            } else {
                val sessionId = player.audioSessionId
                if (sessionId > 0) {
                    phoneEqEngine?.detachTestSession(sessionId)
                }
                player.stop()
                internal.update { it.copy(isTestAudioPlaying = false) }
            }
        } else {
            internal.update { it.copy(isTestAudioPlaying = turningOn) }
        }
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
        if (internal.value.selectedTarget == EqEngineTarget.PHONE) {
            hasUserModifiedPhonePreset = true
        }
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
        preferencesStore?.setCustomEqPresets(internal.value.customPresets)
        if (internal.value.selectedTarget == EqEngineTarget.PHONE) {
            preferencesStore?.setDevicePresetId(deviceId, created.id)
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
        preferencesStore?.setCustomEqPresets(internal.value.customPresets)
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
        preferencesStore?.setCustomEqPresets(internal.value.customPresets)
        return duplicate
    }

    fun deleteCustomPreset(presetId: String): Boolean {
        val target = internal.value.customPresets.firstOrNull { it.id == presetId && !it.isBuiltIn }
            ?: return false
        val clearedPhonePreset = internal.value.phonePresetId == target.id
        if (clearedPhonePreset) {
            hasUserModifiedPhonePreset = true
        }
        internal.update { state ->
            state.copy(
                customPresets = state.customPresets.filterNot { it.id == target.id },
                phonePresetId = if (state.phonePresetId == target.id) null else state.phonePresetId,
                devicePresetId = if (state.devicePresetId == target.id) null else state.devicePresetId,
                errorMessage = null,
            )
        }
        preferencesStore?.setCustomEqPresets(internal.value.customPresets)
        if (clearedPhonePreset) {
            preferencesStore?.setDevicePresetId(deviceId, null)
        }
        return true
    }

    fun reorderCustomPresets(fromIndex: Int, toIndex: Int) {
        var reordered = false
        internal.update { state ->
            val list = state.customPresets.toMutableList()
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) {
                return@update state
            }
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            reordered = true
            state.copy(customPresets = list)
        }
        if (reordered) {
            preferencesStore?.setCustomEqPresets(internal.value.customPresets)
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
            preferencesStore?.setCustomEqPresets(internal.value.customPresets)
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

    override fun onCleared() {
        testAudioPlayer?.let { player ->
            val sessionId = player.audioSessionId
            if (sessionId > 0) {
                phoneEqEngine?.detachTestSession(sessionId)
            }
            player.stop()
        }
        ownedScope?.cancel()
        super.onCleared()
    }

    private fun syncPhoneEqEngine() {
        val engine = phoneEqEngine ?: return
        val state = internal.value
        val preampDb = if (state.autoHeadroomEnabled) {
            EqBuiltInPresets.computeAutoHeadroomDb(state.phoneGainsDb)
        } else {
            state.manualPreampDb
        }
        engine.updateParameters(
            PhoneEqParameters(
                gainsDb = state.phoneGainsDb,
                preampDb = preampDb,
                bypassed = state.isBypassed,
                bassBoostPercent = state.bassBoostPercent,
                virtualizerPercent = state.virtualizerPercent,
            ),
        )
    }

    private fun createInitialEqState(): EqInternalState {
        val persistedCustom = preferencesStore?.customEqPresets?.value.orEmpty()
        val persistedPresetId = preferencesStore?.perDevicePresetIds?.value?.get(deviceId)
        val existingDeviceEq = repo.deviceEqState.value[deviceId]
        val base = EqInternalState(
            deviceGainsDb = existingDeviceEq?.gainsDb ?: List(EqBuiltInPresets.bandsHz.size) { 0f },
            devicePresetId = existingDeviceEq?.selectedPresetId ?: BUILTIN_FLAT_ID,
            deviceEqActive = existingDeviceEq?.isEnabled ?: false,
            customPresets = persistedCustom,
            nextCustomCounter = persistedCustom.size + 1,
        )
        return applyPersistedDevicePresetIfAvailable(base, persistedPresetId)
    }

    private fun applyPersistedDevicePresetIfAvailable(
        state: EqInternalState,
        persistedPresetId: String?,
    ): EqInternalState {
        if (persistedPresetId.isNullOrBlank()) return state
        val preset = (EqBuiltInPresets.all + state.customPresets)
            .firstOrNull { it.id == persistedPresetId }
            ?: return state
        val isNonFlat = preset.id != BUILTIN_FLAT_ID
        return state.copy(
            phoneGainsDb = preset.gainsDb,
            phonePresetId = preset.id,
            phoneEqActive = isNonFlat,
        )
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
        phoneCaps: PhoneAudioFxCapabilities,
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
        val preamp = if (state.selectedTarget == EqEngineTarget.PHONE) {
            if (state.autoHeadroomEnabled) {
                EqBuiltInPresets.computeAutoHeadroomDb(activeGains)
            } else {
                state.manualPreampDb
            }
        } else {
            if (state.autoHeadroomEnabled) {
                EqBuiltInPresets.computeAutoHeadroomDb(activeGains)
            } else {
                0f
            }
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
            errorMessage = state.errorMessage ?: phoneCaps.lastError,
            phoneBackendStatus = phoneCaps.statusDetail,
            bassBoostPercent = state.bassBoostPercent,
            virtualizerPercent = state.virtualizerPercent,
            bassBoostSupported = phoneCaps.bassBoostSupported,
            virtualizerSupported = phoneCaps.virtualizerSupported,
            allowSessionZeroFallback = state.allowSessionZeroFallback,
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
        const val BUILTIN_FLAT_ID = "builtin_flat"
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
    val pendingAssociationIntentSender: IntentSender? = null,
    val connectBurstDevice: ManagedDevice? = null,
    val errorMessage: String? = null,
)

/**
 * State holder for Bluetooth scanning (Live LE scan or simulated Demo radar),
 * audio-only filtering, and [CompanionDeviceManager] Connect Burst pairing.
 */
class ScanViewModel private constructor(
    private val repo: HybridDeviceRepository,
    private val settingsState: StateFlow<AppSettingsState>,
    private val ownedScope: CoroutineScope? = null,
) : ViewModel() {

    constructor(
        repo: HybridDeviceRepository,
        preferencesStore: SynergyPreferencesStore? = null,
    ) : this(
        repo = repo,
        settingsState = preferencesStore?.state
            ?: MutableStateFlow(AppSettingsState(demoModeEnabled = false)),
    )

    constructor(
        repo: DemoDeviceRepository,
    ) : this(
        repo = repo,
        ownedScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
    )

    private constructor(
        repo: DemoDeviceRepository,
        ownedScope: CoroutineScope,
    ) : this(
        repo = HybridDeviceRepository(
            demoRepository = repo,
            liveRepository = repo,
            settingsStore = AppSettingsStore(AppSettingsState(demoModeEnabled = true)),
            scope = ownedScope,
        ),
        settingsState = MutableStateFlow(AppSettingsState(demoModeEnabled = true)),
        ownedScope = ownedScope,
    )

    private data class ScanInternalState(
        val isScanning: Boolean = false,
        val audioDevicesOnly: Boolean = true,
        val discoveredBlips: List<ScanRadarBlip> = emptyList(),
        val pairingDeviceId: String? = null,
        val pendingAssociationDeviceId: String? = null,
        val pendingAssociationIntentSender: IntentSender? = null,
        val connectBurstDevice: ManagedDevice? = null,
        val errorMessage: String? = null,
    )

    private val internal = MutableStateFlow(ScanInternalState())
    private var scanJob: Job? = null

    private val isDemoMode: Boolean
        get() = settingsState.value.demoModeEnabled

    val uiState: StateFlow<ScanUiState> = combine(
        repo.discoveredDevices,
        internal,
        settingsState,
        repo.liveIsScanning,
    ) { discovered, state, appSettings, liveScanning ->
        buildScanUiState(discovered, state, appSettings.demoModeEnabled, liveScanning)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = buildScanUiState(
            discovered = repo.discoveredDevices.value,
            state = internal.value,
            demoModeEnabled = isDemoMode,
            liveIsScanning = repo.liveIsScanning.value,
        ),
    )

    fun startScan() {
        scanJob?.cancel()
        val audioOnly = internal.value.audioDevicesOnly

        if (isDemoMode) {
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
                    val blip = createRadarBlip(index, device)
                    internal.update { state ->
                        state.copy(discoveredBlips = state.discoveredBlips + blip)
                    }
                }
                internal.update { it.copy(isScanning = false) }
            }
        } else {
            internal.update {
                it.copy(
                    errorMessage = null,
                )
            }
            scanJob = viewModelScope.launch {
                repo.startScan(audioOnly)
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        if (!isDemoMode) {
            repo.stopScan()
        }
        internal.update { it.copy(isScanning = false) }
    }

    fun setAudioDevicesOnly(audioOnly: Boolean) {
        val changed = internal.value.audioDevicesOnly != audioOnly
        internal.update { it.copy(audioDevicesOnly = audioOnly) }
        if (changed && !isDemoMode && internal.value.isScanning) {
            repo.stopScan()
            startScan()
        }
    }

    fun toggleAudioDevicesOnly() {
        setAudioDevicesOnly(!internal.value.audioDevicesOnly)
    }

    fun pairWithCompanionDeviceManager(deviceId: String) {
        internal.update {
            it.copy(
                pairingDeviceId = deviceId,
                pendingAssociationDeviceId = deviceId,
                pendingAssociationIntentSender = null,
                errorMessage = null,
            )
        }

        if (isDemoMode) {
            viewModelScope.launch {
                val result = repo.pairDiscoveredDevice(deviceId)
                result.onSuccess { pairedDevice ->
                    internal.update {
                        it.copy(
                            pairingDeviceId = null,
                            pendingAssociationDeviceId = null,
                            connectBurstDevice = pairedDevice,
                        )
                    }
                }.onFailure { error ->
                    internal.update {
                        it.copy(
                            pairingDeviceId = null,
                            pendingAssociationDeviceId = null,
                            errorMessage = error.message ?: "Failed to pair device.",
                        )
                    }
                }
            }
        } else {
            viewModelScope.launch {
                when (val result = repo.requestCompanionAssociation(internal.value.audioDevicesOnly)) {
                    is PairingLaunchResult.PendingUserConsent -> {
                        internal.update {
                            it.copy(
                                pendingAssociationIntentSender = result.intentSender,
                                errorMessage = null,
                            )
                        }
                    }

                    is PairingLaunchResult.Associated -> {
                        repo.onCompanionAssociationCompleted()
                        val burstDevice = resolveAssociatedManagedDevice(
                            requestedDeviceId = deviceId,
                            associatedDeviceId = result.deviceId,
                        )
                        internal.update {
                            it.copy(
                                pairingDeviceId = null,
                                pendingAssociationDeviceId = null,
                                pendingAssociationIntentSender = null,
                                connectBurstDevice = burstDevice,
                                errorMessage = null,
                            )
                        }
                    }

                    is PairingLaunchResult.Failed -> {
                        internal.update {
                            it.copy(
                                pairingDeviceId = null,
                                pendingAssociationDeviceId = null,
                                pendingAssociationIntentSender = null,
                                errorMessage = result.reason,
                            )
                        }
                    }

                    PairingLaunchResult.Unsupported -> {
                        internal.update {
                            it.copy(
                                pairingDeviceId = null,
                                pendingAssociationDeviceId = null,
                                pendingAssociationIntentSender = null,
                                errorMessage = "Companion Device pairing is unavailable on this device. Use system Bluetooth settings below.",
                            )
                        }
                    }
                }
            }
        }
    }

    fun consumePendingAssociationIntent() {
        internal.update { it.copy(pendingAssociationIntentSender = null) }
    }

    fun onCompanionPairingResult(success: Boolean) {
        val requestedId = internal.value.pendingAssociationDeviceId
        if (success) {
            repo.onCompanionAssociationCompleted()
            val burstDevice = resolveAssociatedManagedDevice(
                requestedDeviceId = requestedId,
                associatedDeviceId = null,
            )
            internal.update {
                it.copy(
                    pairingDeviceId = null,
                    pendingAssociationDeviceId = null,
                    pendingAssociationIntentSender = null,
                    connectBurstDevice = burstDevice,
                    errorMessage = null,
                )
            }
        } else {
            internal.update {
                it.copy(
                    pairingDeviceId = null,
                    pendingAssociationDeviceId = null,
                    pendingAssociationIntentSender = null,
                    errorMessage = "Device pairing was cancelled.",
                )
            }
        }
    }

    fun dismissConnectBurst() {
        internal.update { it.copy(connectBurstDevice = null) }
    }

    fun dismissError() {
        internal.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        scanJob?.cancel()
        if (!isDemoMode) {
            repo.stopScan()
        }
        ownedScope?.cancel()
        super.onCleared()
    }

    private fun resolveAssociatedManagedDevice(
        requestedDeviceId: String?,
        associatedDeviceId: String?,
    ): ManagedDevice {
        val managedMatch = repo.managedDevices.value.firstOrNull {
            (associatedDeviceId != null && it.id == associatedDeviceId) ||
                (requestedDeviceId != null && it.id == requestedDeviceId)
        }
        if (managedMatch != null) return managedMatch

        val discoveredMatch = repo.discoveredDevices.value.firstOrNull {
            (associatedDeviceId != null && it.id == associatedDeviceId) ||
                (requestedDeviceId != null && it.id == requestedDeviceId)
        }
        if (discoveredMatch != null) {
            return ManagedDevice(
                id = discoveredMatch.id,
                name = discoveredMatch.name,
                kind = discoveredMatch.kind,
                supportStatus = SupportStatus.PLANNED,
                isConnected = discoveredMatch.isConnected,
                connectionProfile = ConnectionProfile(
                    transportType = discoveredMatch.transportType,
                    isBleConnected = discoveredMatch.transportType != BluetoothTransportType.CLASSIC,
                ),
                serviceUuids = discoveredMatch.serviceUuids,
            )
        }

        return ManagedDevice(
            id = associatedDeviceId ?: requestedDeviceId ?: "companion-device",
            name = "Paired audio device",
            kind = DeviceKind.EARBUDS,
            supportStatus = SupportStatus.PLANNED,
            isConnected = true,
        )
    }

    private fun buildScanUiState(
        discovered: List<DiscoveredBluetoothDevice>,
        state: ScanInternalState,
        demoModeEnabled: Boolean,
        liveIsScanning: Boolean,
    ): ScanUiState {
        val visible = if (state.audioDevicesOnly) {
            discovered.filter(::isAudioDevice)
        } else {
            discovered
        }
        val visibleBlips = if (demoModeEnabled) {
            if (state.audioDevicesOnly) {
                state.discoveredBlips.filter { isAudioDevice(it.device) }
            } else {
                state.discoveredBlips
            }
        } else {
            visible.mapIndexed { index, device -> createRadarBlip(index, device) }
        }
        return ScanUiState(
            isScanning = if (demoModeEnabled) state.isScanning else liveIsScanning,
            audioDevicesOnly = state.audioDevicesOnly,
            allDiscovered = discovered,
            visibleDevices = visible,
            radarBlips = visibleBlips,
            pairingDeviceId = state.pairingDeviceId,
            pendingAssociationIntentSender = state.pendingAssociationIntentSender,
            connectBurstDevice = state.connectBurstDevice,
            errorMessage = state.errorMessage,
        )
    }

    private fun createRadarBlip(
        index: Int,
        device: DiscoveredBluetoothDevice,
    ): ScanRadarBlip {
        val angle = ((index * 95) + 30) % 360
        val rssi = device.rssiDbm ?: -65
        val distance = ((-rssi - 35f) / 55f).coerceIn(0.22f, 0.9f)
        return ScanRadarBlip(
            device = device,
            angleDegrees = angle.toFloat(),
            distanceFraction = distance,
            discoveredOrder = index + 1,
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

private interface SettingsStoreAdapter {
    val state: StateFlow<AppSettingsState>
    fun setThemeMode(mode: SynergyThemeMode)
    fun setColorSource(source: SynergyColorSource)
    fun setHapticsEnabled(enabled: Boolean)
    fun setReduceMotion(enabled: Boolean)
    fun setConnectPopupEnabled(enabled: Boolean)
    fun setOngoingNotificationEnabled(enabled: Boolean)
    fun setAutoApplyEq(enabled: Boolean)
    fun setDemoModeEnabled(enabled: Boolean)
    fun setMicVisualizerOptIn(optIn: Boolean)
    fun resetDefaults()
}

private class PreferencesStoreAdapter(
    private val store: SynergyPreferencesStore,
) : SettingsStoreAdapter {
    override val state: StateFlow<AppSettingsState> = store.state
    override fun setThemeMode(mode: SynergyThemeMode) = store.setThemeMode(mode)
    override fun setColorSource(source: SynergyColorSource) = store.setColorSource(source)
    override fun setHapticsEnabled(enabled: Boolean) = store.setHapticsEnabled(enabled)
    override fun setReduceMotion(enabled: Boolean) = store.setReduceMotion(enabled)
    override fun setConnectPopupEnabled(enabled: Boolean) = store.setConnectPopupEnabled(enabled)
    override fun setOngoingNotificationEnabled(enabled: Boolean) =
        store.setOngoingNotificationEnabled(enabled)
    override fun setAutoApplyEq(enabled: Boolean) = store.setAutoApplyEq(enabled)
    override fun setDemoModeEnabled(enabled: Boolean) = store.setDemoModeEnabled(enabled)
    override fun setMicVisualizerOptIn(optIn: Boolean) = store.setMicVisualizerOptIn(optIn)
    override fun resetDefaults() = store.resetDefaults()
}

private class InMemorySettingsStoreAdapter(
    private val store: AppSettingsStore,
) : SettingsStoreAdapter {
    override val state: StateFlow<AppSettingsState> = store.state
    override fun setThemeMode(mode: SynergyThemeMode) = store.setThemeMode(mode)
    override fun setColorSource(source: SynergyColorSource) = store.setColorSource(source)
    override fun setHapticsEnabled(enabled: Boolean) = store.setHapticsEnabled(enabled)
    override fun setReduceMotion(enabled: Boolean) = store.setReduceMotion(enabled)
    override fun setConnectPopupEnabled(enabled: Boolean) = store.setConnectPopupEnabled(enabled)
    override fun setOngoingNotificationEnabled(enabled: Boolean) =
        store.setOngoingNotificationEnabled(enabled)
    override fun setAutoApplyEq(enabled: Boolean) = store.setAutoApplyEq(enabled)
    override fun setDemoModeEnabled(enabled: Boolean) = store.setDemoModeEnabled(enabled)
    override fun setMicVisualizerOptIn(optIn: Boolean) = store.setMicVisualizerOptIn(optIn)
    override fun resetDefaults() = store.resetDefaults()
}

/**
 * State holder for theme/feature preferences and redacted diagnostic log inspection.
 */
class SettingsViewModel private constructor(
    private val repo: DeviceRepository,
    private val settingsStore: SettingsStoreAdapter,
) : ViewModel() {

    constructor(
        repo: HybridDeviceRepository,
        preferencesStore: SynergyPreferencesStore,
    ) : this(
        repo = repo,
        settingsStore = PreferencesStoreAdapter(preferencesStore),
    )

    constructor(
        repo: HybridDeviceRepository,
        settingsStore: AppSettingsStore,
    ) : this(
        repo = repo,
        settingsStore = InMemorySettingsStoreAdapter(settingsStore),
    )

    constructor(
        repo: DemoDeviceRepository,
        settingsStore: AppSettingsStore,
    ) : this(
        repo = repo,
        settingsStore = InMemorySettingsStoreAdapter(settingsStore),
    )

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
