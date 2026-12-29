package io.github.aotlover9baseeth.synergy.data

import io.github.aotlover9baseeth.synergy.bluetooth.DeviceCommand
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceKind
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceRepository
import io.github.aotlover9baseeth.synergy.bluetooth.DiagnosticLogEntry
import io.github.aotlover9baseeth.synergy.bluetooth.DiscoveredBluetoothDevice
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.bluetooth.PairingLaunchResult
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/**
 * [DeviceRepository] facade that dynamically switches between [demoRepository] and [liveRepository]
 * according to [AppSettingsState.demoModeEnabled].
 *
 * Also exposes alias, device-kind override, MAC-masking, and Demo scenario hooks so all
 * ViewModels work uniformly across Live Mode and Demo Mode.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HybridDeviceRepository(
    private val demoRepository: DemoDeviceRepository,
    private val liveRepository: DeviceRepository,
    private val settingsState: StateFlow<AppSettingsState>,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val preferencesStore: SynergyPreferencesStore? = null,
) : DeviceRepository {

    constructor(
        demoRepository: DemoDeviceRepository,
        liveRepository: DeviceRepository,
        preferencesStore: SynergyPreferencesStore,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    ) : this(
        demoRepository = demoRepository,
        liveRepository = liveRepository,
        settingsState = preferencesStore.state,
        scope = scope,
        preferencesStore = preferencesStore,
    )

    constructor(
        demoRepository: DemoDeviceRepository,
        liveRepository: DeviceRepository,
        settingsStore: AppSettingsStore,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    ) : this(
        demoRepository = demoRepository,
        liveRepository = liveRepository,
        settingsState = settingsStore.state,
        scope = scope,
        preferencesStore = null,
    )

    private val inMemoryLiveAliases = MutableStateFlow<Map<String, String>>(emptyMap())
    private val inMemoryLiveKindOverrides = MutableStateFlow<Map<String, DeviceKind>>(emptyMap())
    private val liveDeviceEqState: StateFlow<Map<String, DeviceEqState>> =
        (liveRepository as? LiveBluetoothRepository)?.deviceEqState
            ?: MutableStateFlow<Map<String, DeviceEqState>>(emptyMap()).asStateFlow()

    private val liveAliasesSource: StateFlow<Map<String, String>> =
        preferencesStore?.localAliases ?: inMemoryLiveAliases

    private val liveKindOverridesSource: StateFlow<Map<String, DeviceKind>> =
        preferencesStore?.kindOverrides ?: inMemoryLiveKindOverrides

    private val demoModeFlow: Flow<Boolean> = settingsState
        .map { it.demoModeEnabled }
        .distinctUntilChanged()

    private val isDemoMode: Boolean
        get() = settingsState.value.demoModeEnabled

    private val activeRepository: DeviceRepository
        get() = if (isDemoMode) demoRepository else liveRepository

    override val managedDevices: StateFlow<List<ManagedDevice>> = demoModeFlow
        .flatMapLatest { isDemo ->
            if (isDemo) {
                demoRepository.managedDevices
            } else {
                combine(
                    liveRepository.managedDevices,
                    liveAliasesSource,
                    liveKindOverridesSource,
                ) { devices, aliases, kinds ->
                    devices.map { applyOverrides(it, aliases, kinds) }
                }
            }
        }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = currentManagedDevicesSnapshot(),
        )

    override val activeDevice: StateFlow<ManagedDevice?> = demoModeFlow
        .flatMapLatest { isDemo ->
            if (isDemo) {
                demoRepository.activeDevice
            } else {
                combine(
                    liveRepository.activeDevice,
                    liveAliasesSource,
                    liveKindOverridesSource,
                ) { active, aliases, kinds ->
                    active?.let { applyOverrides(it, aliases, kinds) }
                }
            }
        }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = currentActiveDeviceSnapshot(),
        )

    override val discoveredDevices: StateFlow<List<DiscoveredBluetoothDevice>> = demoModeFlow
        .flatMapLatest { isDemo ->
            if (isDemo) demoRepository.discoveredDevices else liveRepository.discoveredDevices
        }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = if (isDemoMode) {
                demoRepository.discoveredDevices.value
            } else {
                liveRepository.discoveredDevices.value
            },
        )

    override val diagnosticLogs: StateFlow<List<DiagnosticLogEntry>> = demoModeFlow
        .flatMapLatest { isDemo ->
            if (isDemo) demoRepository.diagnosticLogs else liveRepository.diagnosticLogs
        }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = if (isDemoMode) {
                demoRepository.diagnosticLogs.value
            } else {
                liveRepository.diagnosticLogs.value
            },
        )

    val homeScenario: StateFlow<DemoHomeScenario> = demoModeFlow
        .flatMapLatest { isDemo ->
            if (isDemo) demoRepository.homeScenario else flowOf(DemoHomeScenario.NORMAL)
        }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = if (isDemoMode) demoRepository.homeScenario.value else DemoHomeScenario.NORMAL,
        )

    val localAliases: StateFlow<Map<String, String>> = demoModeFlow
        .flatMapLatest { isDemo ->
            if (isDemo) demoRepository.localAliases else liveAliasesSource
        }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = if (isDemoMode) demoRepository.localAliases.value else liveAliasesSource.value,
        )

    val kindOverrides: StateFlow<Map<String, DeviceKind>> = demoModeFlow
        .flatMapLatest { isDemo ->
            if (isDemo) demoRepository.kindOverrides else liveKindOverridesSource
        }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = if (isDemoMode) demoRepository.kindOverrides.value else liveKindOverridesSource.value,
        )

    val deviceEqState: StateFlow<Map<String, DeviceEqState>> = demoModeFlow
        .flatMapLatest { isDemo ->
            if (isDemo) demoRepository.deviceEqState else liveDeviceEqState
        }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = if (isDemoMode) demoRepository.deviceEqState.value else liveDeviceEqState.value,
        )

    val liveHasConnectPermission: StateFlow<Boolean> =
        (liveRepository as? LiveBluetoothRepository)?.hasConnectPermission
            ?: MutableStateFlow(true).asStateFlow()

    val liveIsBluetoothEnabled: StateFlow<Boolean> =
        (liveRepository as? LiveBluetoothRepository)?.isBluetoothEnabled
            ?: MutableStateFlow(true).asStateFlow()

    val liveIsScanning: StateFlow<Boolean> =
        (liveRepository as? LiveBluetoothRepository)?.isScanning
            ?: MutableStateFlow(false).asStateFlow()

    fun setHomeScenario(scenario: DemoHomeScenario) {
        demoRepository.setHomeScenario(scenario)
    }

    fun rawDeviceName(deviceId: String): String? = if (isDemoMode) {
        demoRepository.rawDeviceName(deviceId)
    } else {
        liveRepository.managedDevices.value.firstOrNull { it.id == deviceId }?.name
    }

    fun maskedMacAddress(deviceId: String): String = if (isDemoMode) {
        demoRepository.maskedMacAddress(deviceId)
    } else {
        (liveRepository as? LiveBluetoothRepository)?.maskedMacAddress(deviceId)
            ?: run {
                val hash = deviceId.hashCode()
                val b1 = (hash ushr 8) and 0xFF
                val b2 = hash and 0xFF
                String.format(Locale.ROOT, "XX:XX:XX:XX:%02X:%02X", b1, b2)
            }
    }

    fun setLocalAlias(deviceId: String, alias: String?) {
        if (isDemoMode) {
            demoRepository.setLocalAlias(deviceId, alias)
            return
        }
        val store = preferencesStore
        if (store != null) {
            store.setLocalAlias(deviceId, alias)
        } else {
            val trimmed = alias?.trim().orEmpty()
            inMemoryLiveAliases.update { current ->
                if (trimmed.isEmpty()) current - deviceId else current + (deviceId to trimmed)
            }
        }
    }

    fun setKindOverride(deviceId: String, kind: DeviceKind?) {
        if (isDemoMode) {
            demoRepository.setKindOverride(deviceId, kind)
            return
        }
        val store = preferencesStore
        if (store != null) {
            store.setKindOverride(deviceId, kind)
        } else {
            inMemoryLiveKindOverrides.update { current ->
                if (kind == null) current - deviceId else current + (deviceId to kind)
            }
        }
    }

    suspend fun setDeviceEq(
        deviceId: String,
        presetId: String?,
        gainsDb: List<Float>,
        enabled: Boolean,
    ): CommandResult = if (isDemoMode) {
        demoRepository.setDeviceEq(deviceId, presetId, gainsDb, enabled)
    } else {
        liveRepository.sendCommand(
            deviceId,
            DeviceCommand.SetDeviceEq(
                presetId = presetId,
                gainsDb = gainsDb,
                enabled = enabled,
            ),
        )
    }

    suspend fun setWearingDetection(
        deviceId: String,
        enabled: Boolean,
    ): CommandResult = activeRepository.sendCommand(
        deviceId,
        DeviceCommand.SetWearingDetection(enabled),
    )

    suspend fun pairDiscoveredDevice(deviceId: String): Result<ManagedDevice> = if (isDemoMode) {
        demoRepository.pairDiscoveredDevice(deviceId)
    } else {
        val existing = managedDevices.value.firstOrNull { it.id == deviceId }
        if (existing != null) {
            Result.success(existing)
        } else {
            Result.failure(
                UnsupportedOperationException(
                    "Live Bluetooth pairing uses Android CompanionDeviceManager.",
                ),
            )
        }
    }

    suspend fun startScan(audioOnly: Boolean) {
        if (!isDemoMode) {
            (liveRepository as? LiveBluetoothRepository)?.startScan(audioOnly)
        }
    }

    fun stopScan() {
        (liveRepository as? LiveBluetoothRepository)?.stopScan()
    }

    suspend fun requestCompanionAssociation(audioOnly: Boolean): PairingLaunchResult =
        if (isDemoMode) {
            PairingLaunchResult.Unsupported
        } else {
            (liveRepository as? LiveBluetoothRepository)?.requestCompanionAssociation(audioOnly)
                ?: PairingLaunchResult.Unsupported
        }

    fun onCompanionAssociationCompleted() {
        (liveRepository as? LiveBluetoothRepository)?.onCompanionAssociationCompleted()
    }

    override suspend fun refreshDevices() = activeRepository.refreshDevices()

    override suspend fun selectActiveDevice(deviceId: String): CommandResult =
        activeRepository.selectActiveDevice(deviceId)

    override suspend fun connect(deviceId: String): CommandResult =
        activeRepository.connect(deviceId)

    override suspend fun disconnect(deviceId: String): CommandResult =
        activeRepository.disconnect(deviceId)

    override suspend fun setNoiseMode(deviceId: String, mode: NoiseMode): CommandResult =
        activeRepository.setNoiseMode(deviceId, mode)

    override suspend fun setAncStrength(deviceId: String, level: Int): CommandResult =
        activeRepository.setAncStrength(deviceId, level)

    override suspend fun setTransparencyStrength(deviceId: String, level: Int): CommandResult =
        activeRepository.setTransparencyStrength(deviceId, level)

    override suspend fun setAmbientVolume(deviceId: String, level: Int): CommandResult =
        activeRepository.setAmbientVolume(deviceId, level)

    override suspend fun setTouchLock(deviceId: String, locked: Boolean): CommandResult =
        activeRepository.setTouchLock(deviceId, locked)

    override suspend fun triggerFindDevice(deviceId: String): CommandResult =
        activeRepository.triggerFindDevice(deviceId)

    override suspend fun sendCommand(deviceId: String, command: DeviceCommand): CommandResult =
        activeRepository.sendCommand(deviceId, command)

    override fun clearDiagnosticLogs() = activeRepository.clearDiagnosticLogs()

    private fun currentManagedDevicesSnapshot(): List<ManagedDevice> = if (isDemoMode) {
        demoRepository.managedDevices.value
    } else {
        val aliases = liveAliasesSource.value
        val kinds = liveKindOverridesSource.value
        liveRepository.managedDevices.value.map { applyOverrides(it, aliases, kinds) }
    }

    private fun currentActiveDeviceSnapshot(): ManagedDevice? = if (isDemoMode) {
        demoRepository.activeDevice.value
    } else {
        val aliases = liveAliasesSource.value
        val kinds = liveKindOverridesSource.value
        liveRepository.activeDevice.value?.let { applyOverrides(it, aliases, kinds) }
    }

    private fun applyOverrides(
        device: ManagedDevice,
        aliases: Map<String, String>,
        kindOverrides: Map<String, DeviceKind>,
    ): ManagedDevice {
        val alias = aliases[device.id]
        val kindOverride = kindOverrides[device.id]
        return if (alias == null && kindOverride == null) {
            device
        } else {
            device.copy(
                name = alias ?: device.name,
                kind = kindOverride ?: device.kind,
            )
        }
    }
}
