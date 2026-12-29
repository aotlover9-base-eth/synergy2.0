package io.github.aotlover9baseeth.synergy.data

import io.github.aotlover9baseeth.synergy.audio.EqBuiltInPresets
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
import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Previewable Home scenarios in M1 Demo Mode covering all 8 empty/error/normal states.
 */
enum class DemoHomeScenario {
    NORMAL,
    LOADING,
    NO_PERMISSION,
    BLUETOOTH_OFF,
    NOTHING_PAIRED,
    NOTHING_CONNECTED,
    SINGLE_DEVICE,
    ERROR,
}

/**
 * Device-resident equalizer state tracked per demo device.
 */
data class DeviceEqState(
    val selectedPresetId: String? = "builtin_flat",
    val gainsDb: List<Float> = List(EqBuiltInPresets.bandsHz.size) { 0f },
    val isEnabled: Boolean = false,
)

/**
 * In-memory M1 Demo Mode implementation of [DeviceRepository].
 *
 * Pre-populates the §7.9 demo devices, supports simulated latency and command failure
 * for optimistic UI verification, tracks local overrides, and emits redacted logs.
 */
class DemoDeviceRepository(
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) : DeviceRepository {

    private val mutex = Mutex()

    private val _rawDevices = MutableStateFlow(createInitialDevices())
    private val _selectedActiveDeviceId = MutableStateFlow<String?>(REDMI_BUDS_6_ID)
    private val _homeScenario = MutableStateFlow(DemoHomeScenario.NORMAL)
    private val _localAliases = MutableStateFlow<Map<String, String>>(emptyMap())
    private val _kindOverrides = MutableStateFlow<Map<String, DeviceKind>>(emptyMap())
    private val _deviceEqState = MutableStateFlow<Map<String, DeviceEqState>>(
        mapOf(
            REDMI_BUDS_6_ID to DeviceEqState(
                selectedPresetId = "builtin_flat",
                gainsDb = EqBuiltInPresets.all.first().gainsDb,
                isEnabled = false,
            ),
        ),
    )

    private val _managedDevices = MutableStateFlow<List<ManagedDevice>>(emptyList())
    override val managedDevices: StateFlow<List<ManagedDevice>> = _managedDevices.asStateFlow()

    private val _activeDevice = MutableStateFlow<ManagedDevice?>(null)
    override val activeDevice: StateFlow<ManagedDevice?> = _activeDevice.asStateFlow()

    private val _discoveredDevices = MutableStateFlow(createInitialDiscoveredDevices())
    override val discoveredDevices: StateFlow<List<DiscoveredBluetoothDevice>> =
        _discoveredDevices.asStateFlow()

    private val _diagnosticLogs = MutableStateFlow(createInitialLogs())
    override val diagnosticLogs: StateFlow<List<DiagnosticLogEntry>> =
        _diagnosticLogs.asStateFlow()

    val homeScenario: StateFlow<DemoHomeScenario> = _homeScenario.asStateFlow()
    val localAliases: StateFlow<Map<String, String>> = _localAliases.asStateFlow()
    val kindOverrides: StateFlow<Map<String, DeviceKind>> = _kindOverrides.asStateFlow()
    val deviceEqState: StateFlow<Map<String, DeviceEqState>> = _deviceEqState.asStateFlow()

    init {
        recomputeProjectedFlows()
    }

    fun setHomeScenario(scenario: DemoHomeScenario) {
        _homeScenario.value = scenario
        recomputeProjectedFlows()
        appendLog(
            level = DiagnosticLevel.INFO,
            tag = "DemoMode",
            message = "Switched Home preview scenario to ${scenario.name}.",
        )
    }

    fun rawDeviceName(deviceId: String): String? =
        _rawDevices.value.firstOrNull { it.id == deviceId }?.name

    fun maskedMacAddress(deviceId: String): String {
        val suffix = deviceId.hashCode().let { hash ->
            val b1 = (hash ushr 8) and 0xFF
            val b2 = hash and 0xFF
            String.format(Locale.ROOT, "%02X:%02X", b1, b2)
        }
        return "XX:XX:XX:XX:$suffix"
    }

    fun setLocalAlias(deviceId: String, alias: String?) {
        val trimmed = alias?.trim().orEmpty()
        _localAliases.value = if (trimmed.isEmpty()) {
            _localAliases.value - deviceId
        } else {
            _localAliases.value + (deviceId to trimmed)
        }
        recomputeProjectedFlows()
        appendLog(
            level = DiagnosticLevel.INFO,
            tag = "DeviceMeta",
            message = if (trimmed.isEmpty()) {
                "Cleared local alias for device."
            } else {
                "Updated local alias for device."
            },
            deviceId = deviceId,
        )
    }

    fun setKindOverride(deviceId: String, kind: DeviceKind?) {
        _kindOverrides.value = if (kind == null) {
            _kindOverrides.value - deviceId
        } else {
            _kindOverrides.value + (deviceId to kind)
        }
        recomputeProjectedFlows()
        appendLog(
            level = DiagnosticLevel.INFO,
            tag = "DeviceMeta",
            message = "Updated device kind override to ${kind?.name ?: "DEFAULT"}.",
            deviceId = deviceId,
        )
    }

    suspend fun setDeviceEq(
        deviceId: String,
        presetId: String?,
        gainsDb: List<Float>,
        enabled: Boolean,
    ): CommandResult = mutex.withLock {
        val device = _rawDevices.value.firstOrNull { it.id == deviceId }
            ?: return CommandResult.Unsupported("Unknown device")
        if (!device.isConnected) {
            return CommandResult.NotConnected
        }
        val supportsPresets = Capability.DEVICE_EQ_PRESETS in device.capabilities
        val supportsCustom = Capability.DEVICE_EQ_CUSTOM in device.capabilities
        if (!supportsPresets && !supportsCustom) {
            return CommandResult.Unsupported("Device EQ is not supported")
        }
        if (presetId == null && !supportsCustom) {
            return CommandResult.Unsupported("Custom device EQ bands are not supported")
        }
        val clamped = gainsDb.map { it.coerceIn(EqBuiltInPresets.MIN_GAIN_DB, EqBuiltInPresets.MAX_GAIN_DB) }
        _deviceEqState.value = _deviceEqState.value + (
            deviceId to DeviceEqState(
                selectedPresetId = presetId,
                gainsDb = clamped,
                isEnabled = enabled,
            )
            )
        appendLog(
            level = DiagnosticLevel.INFO,
            tag = "DeviceEq",
            message = "Applied device EQ (enabled=$enabled, preset=${presetId ?: "custom"}).",
            deviceId = deviceId,
        )
        CommandResult.Success
    }

    suspend fun pairDiscoveredDevice(deviceId: String): Result<ManagedDevice> = mutex.withLock {
        val discovered = _discoveredDevices.value.firstOrNull { it.id == deviceId }
            ?: return Result.failure(IllegalArgumentException("Discovered device not found: $deviceId"))

        delay(250L)
        _discoveredDevices.value = _discoveredDevices.value.map { entry ->
            if (entry.id == deviceId) entry.copy(isBonded = true, isConnected = true) else entry
        }

        val existing = _rawDevices.value.firstOrNull { it.id == deviceId }
        val pairedDevice = if (existing != null) {
            existing.copy(isConnected = true)
        } else {
            val isEarbuds = discovered.kind == DeviceKind.EARBUDS
            ManagedDevice(
                id = discovered.id,
                name = discovered.name,
                kind = discovered.kind,
                supportStatus = SupportStatus.PLANNED,
                driverId = "demo-cdm-paired",
                isConnected = true,
                connectionProfile = ConnectionProfile(
                    transportType = discovered.transportType,
                    isA2dpConnected = discovered.kind != DeviceKind.OTHER,
                    isHfpConnected = discovered.kind != DeviceKind.OTHER,
                    isBleConnected = discovered.transportType != BluetoothTransportType.CLASSIC,
                    activeCodec = null,
                ),
                battery = if (isEarbuds) {
                    BatteryStatus(
                        leftPercent = 88,
                        rightPercent = 86,
                        casePercent = 72,
                        isChargingCase = false,
                        updatedAtEpochMs = clockEpochMs(),
                    )
                } else {
                    BatteryStatus(
                        singlePercent = 80,
                        isChargingSingle = false,
                        updatedAtEpochMs = clockEpochMs(),
                    )
                },
                capabilities = if (isEarbuds) {
                    setOf(
                        Capability.BATTERY_LEFT_RIGHT,
                        Capability.BATTERY_CASE,
                        Capability.CHARGING_STATE,
                    )
                } else {
                    setOf(Capability.BATTERY_SINGLE, Capability.CHARGING_STATE)
                },
                serviceUuids = discovered.serviceUuids,
            )
        }

        _rawDevices.value = if (existing != null) {
            _rawDevices.value.map { if (it.id == deviceId) pairedDevice else it }
        } else {
            _rawDevices.value + pairedDevice
        }
        _selectedActiveDeviceId.value = pairedDevice.id
        recomputeProjectedFlows()
        appendLog(
            level = DiagnosticLevel.INFO,
            tag = "CompanionPair",
            message = "Paired and connected simulated CDM device.",
            deviceId = pairedDevice.id,
        )
        Result.success(applyOverrides(pairedDevice))
    }

    override suspend fun refreshDevices() {
        delay(120L)
        recomputeProjectedFlows()
        appendLog(
            level = DiagnosticLevel.DEBUG,
            tag = "DemoRepo",
            message = "Refreshed demo device inventory (${_managedDevices.value.size} devices).",
        )
    }

    override suspend fun selectActiveDevice(deviceId: String): CommandResult = mutex.withLock {
        val target = _managedDevices.value.firstOrNull { it.id == deviceId }
            ?: return CommandResult.Unsupported("Unknown device")
        _selectedActiveDeviceId.value = target.id
        recomputeProjectedFlows()
        appendLog(
            level = DiagnosticLevel.INFO,
            tag = "Session",
            message = "Selected active device.",
            deviceId = deviceId,
        )
        CommandResult.Success
    }

    override suspend fun connect(deviceId: String): CommandResult = mutex.withLock {
        val target = _rawDevices.value.firstOrNull { it.id == deviceId }
            ?: return CommandResult.Unsupported("Unknown device")
        if (target.isConnected) {
            return CommandResult.Success
        }
        delay(180L)
        val connected = when (deviceId) {
            GALAXY_BUDS2_ID -> target.copy(
                isConnected = true,
                connectionProfile = target.connectionProfile.copy(
                    isA2dpConnected = true,
                    isHfpConnected = true,
                    isBleConnected = true,
                ),
                battery = BatteryStatus(
                    leftPercent = 74,
                    rightPercent = 71,
                    casePercent = 90,
                    isChargingLeft = false,
                    isChargingRight = false,
                    isChargingCase = false,
                    updatedAtEpochMs = clockEpochMs(),
                ),
                noiseMode = NoiseMode.OFF,
                ancStrength = 2,
                transparencyStrength = 2,
                ambientVolume = 50,
                wearDetected = true,
                touchLocked = false,
                firmwareVersion = "Demo-1.2",
            )

            else -> target.copy(
                isConnected = true,
                connectionProfile = target.connectionProfile.copy(
                    isA2dpConnected = true,
                    isHfpConnected = true,
                ),
                battery = BatteryStatus(
                    singlePercent = 75,
                    isChargingSingle = false,
                    updatedAtEpochMs = clockEpochMs(),
                ),
            )
        }
        _rawDevices.value = _rawDevices.value.map { if (it.id == deviceId) connected else it }
        _selectedActiveDeviceId.value = deviceId
        recomputeProjectedFlows()
        appendLog(
            level = DiagnosticLevel.INFO,
            tag = "Handshake",
            message = "Opened demo protocol session and synced telemetry.",
            deviceId = deviceId,
        )
        CommandResult.Success
    }

    override suspend fun disconnect(deviceId: String): CommandResult = mutex.withLock {
        val target = _rawDevices.value.firstOrNull { it.id == deviceId }
            ?: return CommandResult.Unsupported("Unknown device")
        val disconnected = target.copy(
            isConnected = false,
            connectionProfile = ConnectionProfile(transportType = target.connectionProfile.transportType),
            battery = BatteryStatus(),
            noiseMode = null,
            ancStrength = null,
            transparencyStrength = null,
            ambientVolume = null,
            wearDetected = null,
            touchLocked = null,
        )
        _rawDevices.value = _rawDevices.value.map { if (it.id == deviceId) disconnected else it }
        recomputeProjectedFlows()
        appendLog(
            level = DiagnosticLevel.INFO,
            tag = "Session",
            message = "Disconnected demo protocol session; cleared live readings.",
            deviceId = deviceId,
        )
        CommandResult.Success
    }

    override suspend fun setNoiseMode(deviceId: String, mode: NoiseMode): CommandResult {
        val initialCheck = mutex.withLock {
            val target = _rawDevices.value.firstOrNull { it.id == deviceId }
                ?: return@withLock CommandResult.Unsupported("Unknown device")
            if (!target.isConnected) return@withLock CommandResult.NotConnected
            if (Capability.NOISE_CONTROL !in target.capabilities) {
                return@withLock CommandResult.Unsupported("Noise control is not supported")
            }
            null
        }
        if (initialCheck != null) return initialCheck

        if (deviceId == SLOW_BUDS_ID) {
            delay(SLOW_DEVICE_LATENCY_MS)
        }

        if (deviceId == FAILING_NECKBAND_ID) {
            delay(FAILING_DEVICE_LATENCY_MS)
            val failure = if (mode == NoiseMode.ADAPTIVE) {
                CommandResult.Rejected("Device rejected ADAPTIVE mode")
            } else {
                CommandResult.Timeout
            }
            appendLog(
                level = DiagnosticLevel.ERROR,
                tag = "NoiseControl",
                message = "Failed to set noise mode to $mode: $failure.",
                deviceId = deviceId,
            )
            return failure
        }

        return mutex.withLock {
            val target = _rawDevices.value.firstOrNull { it.id == deviceId }
                ?: return@withLock CommandResult.Unsupported("Unknown device")
            if (!target.isConnected) return@withLock CommandResult.NotConnected

            val updated = target.copy(noiseMode = mode)
            _rawDevices.value = _rawDevices.value.map { if (it.id == deviceId) updated else it }
            recomputeProjectedFlows()
            appendLog(
                level = DiagnosticLevel.INFO,
                tag = "NoiseControl",
                message = "Set noise mode to $mode.",
                deviceId = deviceId,
            )
            CommandResult.Success
        }
    }

    override suspend fun setAncStrength(deviceId: String, level: Int): CommandResult =
        updateConnectedDevice(deviceId, Capability.ANC_STRENGTH, "AncStrength") { device ->
            val clamped = level.coerceIn(1, 3)
            device.copy(ancStrength = clamped) to "Set ANC strength to level $clamped."
        }

    override suspend fun setTransparencyStrength(deviceId: String, level: Int): CommandResult =
        updateConnectedDevice(deviceId, Capability.TRANSPARENCY_STRENGTH, "Transparency") { device ->
            val clamped = level.coerceIn(1, 3)
            device.copy(transparencyStrength = clamped) to "Set transparency strength to level $clamped."
        }

    override suspend fun setAmbientVolume(deviceId: String, level: Int): CommandResult =
        updateConnectedDevice(deviceId, Capability.AMBIENT_VOLUME, "AmbientVolume") { device ->
            val clamped = level.coerceIn(0, 100)
            device.copy(ambientVolume = clamped) to "Set ambient volume to $clamped%."
        }

    override suspend fun setTouchLock(deviceId: String, locked: Boolean): CommandResult =
        updateConnectedDevice(deviceId, Capability.TOUCH_LOCK, "TouchLock") { device ->
            device.copy(touchLocked = locked) to "Set touch lock to $locked."
        }

    override suspend fun triggerFindDevice(deviceId: String): CommandResult =
        updateConnectedDevice(deviceId, Capability.FIND_DEVICE, "FindDevice") { device ->
            device to "Triggered find-device locate ring tone."
        }

    override suspend fun sendCommand(deviceId: String, command: DeviceCommand): CommandResult =
        when (command) {
            is DeviceCommand.SetNoiseMode -> setNoiseMode(deviceId, command.mode)
            is DeviceCommand.SetAncStrength -> setAncStrength(deviceId, command.level)
            is DeviceCommand.SetTransparencyStrength -> setTransparencyStrength(deviceId, command.level)
            is DeviceCommand.SetAmbientVolume -> setAmbientVolume(deviceId, command.level)
            is DeviceCommand.SetTouchLock -> setTouchLock(deviceId, command.locked)
            is DeviceCommand.SetFindDevice -> if (command.active) triggerFindDevice(deviceId) else CommandResult.Success
            is DeviceCommand.SetWearingDetection -> CommandResult.Unsupported("Wearing detection toggle is fixed in demo mode")
            is DeviceCommand.SetDeviceEq -> setDeviceEq(deviceId, command.presetId, command.gainsDb, command.enabled)
        }

    override fun clearDiagnosticLogs() {
        _diagnosticLogs.value = emptyList()
    }

    private suspend fun updateConnectedDevice(
        deviceId: String,
        requiredCapability: Capability,
        tag: String,
        transform: (ManagedDevice) -> Pair<ManagedDevice, String>,
    ): CommandResult = mutex.withLock {
        val target = _rawDevices.value.firstOrNull { it.id == deviceId }
            ?: return CommandResult.Unsupported("Unknown device")
        if (!target.isConnected) {
            return CommandResult.NotConnected
        }
        if (requiredCapability !in target.capabilities) {
            return CommandResult.Unsupported("${requiredCapability.name} is not supported")
        }
        val (updated, logMessage) = transform(target)
        _rawDevices.value = _rawDevices.value.map { if (it.id == deviceId) updated else it }
        recomputeProjectedFlows()
        appendLog(
            level = DiagnosticLevel.INFO,
            tag = tag,
            message = logMessage,
            deviceId = deviceId,
        )
        CommandResult.Success
    }

    private fun recomputeProjectedFlows() {
        val base = _rawDevices.value.map(::applyOverrides)
        val projected = when (_homeScenario.value) {
            DemoHomeScenario.NORMAL,
            DemoHomeScenario.LOADING,
            DemoHomeScenario.NO_PERMISSION,
            DemoHomeScenario.ERROR,
            -> base

            DemoHomeScenario.SINGLE_DEVICE -> base.take(1)

            DemoHomeScenario.NOTHING_PAIRED -> emptyList()

            DemoHomeScenario.BLUETOOTH_OFF,
            DemoHomeScenario.NOTHING_CONNECTED,
            -> base.map { device ->
                device.copy(
                    isConnected = false,
                    connectionProfile = ConnectionProfile(transportType = device.connectionProfile.transportType),
                    battery = BatteryStatus(),
                    noiseMode = null,
                    ancStrength = null,
                    transparencyStrength = null,
                    ambientVolume = null,
                    wearDetected = null,
                    touchLocked = null,
                )
            }
        }
        _managedDevices.value = projected
        val selectedId = _selectedActiveDeviceId.value
        _activeDevice.value = projected.firstOrNull { it.id == selectedId && it.isConnected }
            ?: projected.firstOrNull { it.isConnected }
    }

    private fun applyOverrides(device: ManagedDevice): ManagedDevice {
        val alias = _localAliases.value[device.id]
        val kindOverride = _kindOverrides.value[device.id]
        return device.copy(
            name = alias ?: device.name,
            kind = kindOverride ?: device.kind,
        )
    }

    private fun appendLog(
        level: DiagnosticLevel,
        tag: String,
        message: String,
        deviceId: String? = null,
    ) {
        val entry = DiagnosticLogEntry(
            timestampEpochMs = clockEpochMs(),
            level = level,
            tag = tag,
            message = message,
            deviceId = deviceId,
        )
        _diagnosticLogs.value = (_diagnosticLogs.value + entry).takeLast(MAX_DIAGNOSTIC_LOGS)
    }

    private fun createInitialDevices(): List<ManagedDevice> {
        val timestamp = DEMO_BASE_EPOCH_MS
        return listOf(
            ManagedDevice(
                id = REDMI_BUDS_6_ID,
                name = "Redmi Buds 6",
                kind = DeviceKind.EARBUDS,
                supportStatus = SupportStatus.BETA,
                driverId = "demo-xiaomi-buds6",
                isConnected = true,
                connectionProfile = ConnectionProfile(
                    transportType = BluetoothTransportType.DUAL,
                    isA2dpConnected = true,
                    isHfpConnected = true,
                    isBleConnected = true,
                    activeCodec = null,
                    sampleRateHz = null,
                    bitDepth = null,
                ),
                battery = BatteryStatus(
                    leftPercent = 82,
                    rightPercent = 78,
                    casePercent = 54,
                    isChargingLeft = false,
                    isChargingRight = false,
                    isChargingCase = true,
                    updatedAtEpochMs = timestamp,
                ),
                noiseMode = NoiseMode.NOISE_CANCELLING,
                ancStrength = 3,
                transparencyStrength = 2,
                wearDetected = true,
                touchLocked = false,
                firmwareVersion = "Demo-1.0",
                capabilities = setOf(
                    Capability.BATTERY_LEFT_RIGHT,
                    Capability.BATTERY_CASE,
                    Capability.CHARGING_STATE,
                    Capability.NOISE_CONTROL,
                    Capability.ANC_STRENGTH,
                    Capability.TRANSPARENCY_STRENGTH,
                    Capability.DEVICE_EQ_PRESETS,
                    Capability.DEVICE_EQ_CUSTOM,
                    Capability.WEAR_DETECTION,
                    Capability.TOUCH_LOCK,
                    Capability.FIND_DEVICE,
                    Capability.FIRMWARE_VERSION,
                ),
            ),
            ManagedDevice(
                id = SPEAKER_ID,
                name = "Living Room Speaker",
                kind = DeviceKind.SPEAKER,
                supportStatus = SupportStatus.PLANNED,
                driverId = "demo-generic-audio",
                isConnected = true,
                connectionProfile = ConnectionProfile(
                    transportType = BluetoothTransportType.CLASSIC,
                    isA2dpConnected = true,
                    isHfpConnected = false,
                    isBleConnected = false,
                    activeCodec = null,
                ),
                battery = BatteryStatus(
                    singlePercent = 60,
                    isChargingSingle = false,
                    updatedAtEpochMs = timestamp,
                ),
                capabilities = setOf(Capability.BATTERY_SINGLE),
            ),
            ManagedDevice(
                id = GALAXY_BUDS2_ID,
                name = "Galaxy Buds2",
                kind = DeviceKind.EARBUDS,
                supportStatus = SupportStatus.BETA,
                driverId = "demo-samsung-buds2",
                isConnected = false,
                connectionProfile = ConnectionProfile(
                    transportType = BluetoothTransportType.DUAL,
                ),
                battery = BatteryStatus(),
                capabilities = setOf(
                    Capability.BATTERY_LEFT_RIGHT,
                    Capability.BATTERY_CASE,
                    Capability.CHARGING_STATE,
                    Capability.NOISE_CONTROL,
                    Capability.ANC_STRENGTH,
                    Capability.TRANSPARENCY_STRENGTH,
                    Capability.AMBIENT_VOLUME,
                    Capability.DEVICE_EQ_PRESETS,
                    Capability.WEAR_DETECTION,
                    Capability.TOUCH_LOCK,
                    Capability.FIND_DEVICE,
                    Capability.FIRMWARE_VERSION,
                ),
            ),
            ManagedDevice(
                id = LOW_BATTERY_HEADPHONES_ID,
                name = "Low-Battery Headphones",
                kind = DeviceKind.HEADPHONES,
                supportStatus = SupportStatus.PLANNED,
                driverId = "demo-generic-audio",
                isConnected = true,
                connectionProfile = ConnectionProfile(
                    transportType = BluetoothTransportType.CLASSIC,
                    isA2dpConnected = true,
                    isHfpConnected = true,
                    activeCodec = null,
                ),
                battery = BatteryStatus(
                    singlePercent = 12,
                    isChargingSingle = false,
                    updatedAtEpochMs = timestamp,
                ),
                capabilities = setOf(
                    Capability.BATTERY_SINGLE,
                    Capability.CHARGING_STATE,
                ),
            ),
            ManagedDevice(
                id = SLOW_BUDS_ID,
                name = "Slow Studio Buds",
                kind = DeviceKind.EARBUDS,
                supportStatus = SupportStatus.BETA,
                driverId = "demo-slow-studio",
                isConnected = true,
                connectionProfile = ConnectionProfile(
                    transportType = BluetoothTransportType.DUAL,
                    isA2dpConnected = true,
                    isBleConnected = true,
                    activeCodec = null,
                ),
                battery = BatteryStatus(
                    leftPercent = 65,
                    rightPercent = 64,
                    casePercent = 88,
                    isChargingLeft = false,
                    isChargingRight = false,
                    isChargingCase = false,
                    updatedAtEpochMs = timestamp,
                ),
                noiseMode = NoiseMode.OFF,
                ancStrength = 2,
                transparencyStrength = 2,
                touchLocked = false,
                capabilities = setOf(
                    Capability.BATTERY_LEFT_RIGHT,
                    Capability.BATTERY_CASE,
                    Capability.CHARGING_STATE,
                    Capability.NOISE_CONTROL,
                    Capability.ANC_STRENGTH,
                    Capability.TRANSPARENCY_STRENGTH,
                    Capability.DEVICE_EQ_PRESETS,
                    Capability.TOUCH_LOCK,
                    Capability.FIND_DEVICE,
                ),
            ),
            ManagedDevice(
                id = FAILING_NECKBAND_ID,
                name = "Failing Neckband",
                kind = DeviceKind.NECKBAND,
                supportStatus = SupportStatus.BETA,
                driverId = "demo-failing-neckband",
                isConnected = true,
                connectionProfile = ConnectionProfile(
                    transportType = BluetoothTransportType.BLE,
                    isA2dpConnected = true,
                    isBleConnected = true,
                    activeCodec = null,
                ),
                battery = BatteryStatus(
                    singlePercent = 45,
                    isChargingSingle = false,
                    updatedAtEpochMs = timestamp,
                ),
                noiseMode = NoiseMode.OFF,
                ancStrength = 2,
                capabilities = setOf(
                    Capability.BATTERY_SINGLE,
                    Capability.CHARGING_STATE,
                    Capability.NOISE_CONTROL,
                    Capability.ANC_STRENGTH,
                ),
            ),
        )
    }

    private fun createInitialDiscoveredDevices(): List<DiscoveredBluetoothDevice> = listOf(
        DiscoveredBluetoothDevice(
            id = "scan-synergy-buds",
            name = "Synergy Pro Buds",
            kind = DeviceKind.EARBUDS,
            transportType = BluetoothTransportType.DUAL,
            isBonded = false,
            isConnected = false,
            rssiDbm = -52,
        ),
        DiscoveredBluetoothDevice(
            id = "scan-studio-cans",
            name = "Studio Monitor Cans",
            kind = DeviceKind.HEADPHONES,
            transportType = BluetoothTransportType.CLASSIC,
            isBonded = false,
            isConnected = false,
            rssiDbm = -64,
        ),
        DiscoveredBluetoothDevice(
            id = "scan-fitness-band",
            name = "Fitness Band (Non-Audio)",
            kind = DeviceKind.OTHER,
            transportType = BluetoothTransportType.BLE,
            isBonded = false,
            isConnected = false,
            rssiDbm = -71,
        ),
        DiscoveredBluetoothDevice(
            id = "scan-desk-speaker",
            name = "Desk Mini Speaker",
            kind = DeviceKind.SPEAKER,
            transportType = BluetoothTransportType.CLASSIC,
            isBonded = false,
            isConnected = false,
            rssiDbm = -58,
        ),
    )

    private fun createInitialLogs(): List<DiagnosticLogEntry> = listOf(
        DiagnosticLogEntry(
            timestampEpochMs = DEMO_BASE_EPOCH_MS,
            level = DiagnosticLevel.INFO,
            tag = "DemoMode",
            message = "Initialized M1 Demo Mode inventory with 6 simulated devices.",
        ),
        DiagnosticLogEntry(
            timestampEpochMs = DEMO_BASE_EPOCH_MS + 120L,
            level = DiagnosticLevel.DEBUG,
            tag = "Handshake",
            message = "Redmi Buds 6 demo session active; codec telemetry unavailable.",
            deviceId = REDMI_BUDS_6_ID,
        ),
    )

    companion object {
        const val REDMI_BUDS_6_ID: String = "demo-redmi-buds-6"
        const val SPEAKER_ID: String = "demo-speaker"
        const val GALAXY_BUDS2_ID: String = "demo-galaxy-buds2"
        const val LOW_BATTERY_HEADPHONES_ID: String = "demo-low-headphones"
        const val SLOW_BUDS_ID: String = "demo-slow-buds"
        const val FAILING_NECKBAND_ID: String = "demo-failing-neckband"

        const val SLOW_DEVICE_LATENCY_MS: Long = 900L
        private const val FAILING_DEVICE_LATENCY_MS: Long = 100L
        private const val DEMO_BASE_EPOCH_MS: Long = 1_760_000_000_000L
        private const val MAX_DIAGNOSTIC_LOGS: Int = 200
    }
}
