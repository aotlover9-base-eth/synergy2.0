package io.github.aotlover9baseeth.synergy.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import io.github.aotlover9baseeth.synergy.bluetooth.AndroidBluetoothInventory
import io.github.aotlover9baseeth.synergy.bluetooth.BluetoothDeviceSnapshot
import io.github.aotlover9baseeth.synergy.bluetooth.BluetoothTransportType
import io.github.aotlover9baseeth.synergy.bluetooth.CompanionPairingManager
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceClassifier
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceCommand
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceRepository
import io.github.aotlover9baseeth.synergy.bluetooth.DiagnosticLevel
import io.github.aotlover9baseeth.synergy.bluetooth.DiagnosticLogEntry
import io.github.aotlover9baseeth.synergy.bluetooth.DiscoveredBluetoothDevice
import io.github.aotlover9baseeth.synergy.bluetooth.GenericDriver
import io.github.aotlover9baseeth.synergy.bluetooth.MacRedactor
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.bluetooth.PairingLaunchResult
import io.github.aotlover9baseeth.synergy.bluetooth.UuidDirectory
import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Real Android Bluetooth [DeviceRepository] implementation for M2.
 *
 * Projects bonded/connected [AndroidBluetoothInventory] snapshots into read-only
 * [ManagedDevice] entries (battery + connection profile only, no vendor noise control or EQ
 * capabilities yet), performs permission-checked BLE scanning with auto-stop, and coordinates
 * [CompanionPairingManager] association requests with strict MAC redaction.
 */
class LiveBluetoothRepository(
    context: Context,
    private val inventory: AndroidBluetoothInventory,
    private val pairingManager: CompanionPairingManager,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : DeviceRepository {

    private val appContext: Context = context.applicationContext ?: context
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val bluetoothManager: BluetoothManager? by lazy {
        runCatching { appContext.getSystemService(BluetoothManager::class.java) }.getOrNull()
    }

    private val scanLock = Any()
    private var activeScanner: BluetoothLeScanner? = null
    private var activeScanCallback: ScanCallback? = null
    private var scanTimeoutJob: Job? = null

    @Volatile
    private var scanAudioOnly: Boolean = true

    private val selectedActiveDeviceId = MutableStateFlow<String?>(null)
    private val _scannedDevices = MutableStateFlow<Map<String, DiscoveredBluetoothDevice>>(emptyMap())
    private val _repositoryLogs = MutableStateFlow<List<DiagnosticLogEntry>>(emptyList())
    private val _isScanning = MutableStateFlow(false)

    val hasConnectPermission: StateFlow<Boolean> = inventory.hasConnectPermission
    val isBluetoothEnabled: StateFlow<Boolean> = inventory.isBluetoothEnabled
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    override val managedDevices: StateFlow<List<ManagedDevice>> = inventory.devices
        .map { snapshots -> snapshots.map(::toManagedDevice) }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = inventory.devices.value.map(::toManagedDevice),
        )

    override val activeDevice: StateFlow<ManagedDevice?> = combine(
        inventory.devices,
        selectedActiveDeviceId,
    ) { snapshots, selectedId ->
        resolveActiveDevice(snapshots, selectedId)
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = resolveActiveDevice(inventory.devices.value, selectedActiveDeviceId.value),
    )

    override val discoveredDevices: StateFlow<List<DiscoveredBluetoothDevice>> = combine(
        inventory.devices,
        _scannedDevices,
    ) { bondedSnapshots, scanned ->
        combineDiscoveredDevices(bondedSnapshots, scanned)
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = combineDiscoveredDevices(inventory.devices.value, _scannedDevices.value),
    )

    override val diagnosticLogs: StateFlow<List<DiagnosticLogEntry>> = combine(
        inventory.logs,
        _repositoryLogs,
    ) { inventoryLogs, repoLogs ->
        redactAndMergeLogs(inventoryLogs, repoLogs)
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = redactAndMergeLogs(inventory.logs.value, _repositoryLogs.value),
    )

    /**
     * Starts a BLE scan on [ioDispatcher] after checking [Manifest.permission.BLUETOOTH_SCAN]
     * and [Manifest.permission.BLUETOOTH_CONNECT], auto-stopping after 12 seconds.
     */
    suspend fun startScan(audioOnly: Boolean) = withContext(ioDispatcher) {
        if (!hasScanAndConnectPermissions()) {
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "BLUETOOTH_SCAN or BLUETOOTH_CONNECT permission missing; BLE scan skipped.",
            )
            return@withContext
        }

        val adapter = bluetoothManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "Bluetooth adapter disabled or unavailable; BLE scan skipped.",
            )
            return@withContext
        }

        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "BluetoothLeScanner unavailable; BLE scan skipped.",
            )
            return@withContext
        }

        stopScanInternal(logStop = false)

        scanAudioOnly = audioOnly
        _scannedDevices.value = emptyMap()

        val callback = createScanCallback()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        val started = startBleScanSafely(scanner, settings, callback)
        if (!started) {
            _isScanning.value = false
            return@withContext
        }

        synchronized(scanLock) {
            activeScanner = scanner
            activeScanCallback = callback
            _isScanning.value = true
            scanTimeoutJob?.cancel()
            scanTimeoutJob = scope.launch {
                delay(SCAN_TIMEOUT_MS)
                appendLog(
                    level = DiagnosticLevel.INFO,
                    tag = TAG,
                    message = "BLE scan auto-stopped after 12 seconds.",
                )
                stopScanInternal(logStop = false)
            }
        }

        appendLog(
            level = DiagnosticLevel.INFO,
            tag = TAG,
            message = "Started BLE scan (audioOnly=$audioOnly).",
        )
    }

    /**
     * Stops any active BLE scan and cancels the auto-stop timer.
     */
    fun stopScan() {
        stopScanInternal(logStop = true)
    }

    /**
     * Initiates a [CompanionDeviceManager] association request and logs the redacted outcome.
     */
    suspend fun requestCompanionAssociation(audioOnly: Boolean): PairingLaunchResult {
        val result = pairingManager.requestAssociation(audioOnly = audioOnly)
        when (result) {
            is PairingLaunchResult.PendingUserConsent -> appendLog(
                level = DiagnosticLevel.INFO,
                tag = TAG,
                message = "Companion association pending user consent.",
            )

            is PairingLaunchResult.Associated -> appendLog(
                level = DiagnosticLevel.INFO,
                tag = TAG,
                message = "Companion association completed (${MacRedactor.redactLogs(result.maskedMac)}).",
                deviceId = result.deviceId,
            )

            is PairingLaunchResult.Failed -> appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "Companion association failed: ${MacRedactor.redactLogs(result.reason)}",
            )

            PairingLaunchResult.Unsupported -> appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "CompanionDeviceManager is unavailable on this device.",
            )
        }
        return result
    }

    /**
     * Schedules an inventory refresh after a companion association chooser completes.
     */
    fun onCompanionAssociationCompleted() {
        appendLog(
            level = DiagnosticLevel.INFO,
            tag = TAG,
            message = "Companion association completed; refreshing Bluetooth inventory.",
        )
        scope.launch { refreshDevices() }
    }

    /**
     * Returns the masked MAC address (`XX:XX:XX:XX:AB:CD`) for [deviceId], or
     * `"XX:XX:XX:XX:XX:XX"` if unavailable.
     */
    fun maskedMacAddress(deviceId: String): String =
        inventory.devices.value.firstOrNull { it.device.id == deviceId }?.maskedMac
            ?: MASKED_MAC_FALLBACK

    override suspend fun refreshDevices() {
        inventory.refresh()
    }

    override suspend fun selectActiveDevice(deviceId: String): CommandResult {
        val exists = inventory.devices.value.any { it.device.id == deviceId }
        if (!exists) {
            return CommandResult.Unsupported("Unknown device.")
        }
        selectedActiveDeviceId.value = deviceId
        appendLog(
            level = DiagnosticLevel.INFO,
            tag = TAG,
            message = "Selected active device.",
            deviceId = deviceId,
        )
        return CommandResult.Success
    }

    override suspend fun connect(deviceId: String): CommandResult =
        CommandResult.Unsupported(SYSTEM_MANAGED_CONNECTION_REASON)

    override suspend fun disconnect(deviceId: String): CommandResult =
        CommandResult.Unsupported(SYSTEM_MANAGED_CONNECTION_REASON)

    override suspend fun setNoiseMode(deviceId: String, mode: NoiseMode): CommandResult =
        CommandResult.Unsupported(NOISE_DRIVER_INACTIVE_REASON)

    override suspend fun setAncStrength(deviceId: String, level: Int): CommandResult =
        CommandResult.Unsupported(NOISE_DRIVER_INACTIVE_REASON)

    override suspend fun setTransparencyStrength(deviceId: String, level: Int): CommandResult =
        CommandResult.Unsupported(NOISE_DRIVER_INACTIVE_REASON)

    override suspend fun setAmbientVolume(deviceId: String, level: Int): CommandResult =
        CommandResult.Unsupported(NOISE_DRIVER_INACTIVE_REASON)

    override suspend fun setTouchLock(deviceId: String, locked: Boolean): CommandResult =
        CommandResult.Unsupported(NOISE_DRIVER_INACTIVE_REASON)

    override suspend fun triggerFindDevice(deviceId: String): CommandResult =
        CommandResult.Unsupported(NOISE_DRIVER_INACTIVE_REASON)

    override suspend fun sendCommand(deviceId: String, command: DeviceCommand): CommandResult =
        when (command) {
            is DeviceCommand.SetNoiseMode -> CommandResult.Unsupported(NOISE_DRIVER_INACTIVE_REASON)
            is DeviceCommand.SetAncStrength -> CommandResult.Unsupported(NOISE_DRIVER_INACTIVE_REASON)
            is DeviceCommand.SetTransparencyStrength -> CommandResult.Unsupported(NOISE_DRIVER_INACTIVE_REASON)
            is DeviceCommand.SetAmbientVolume -> CommandResult.Unsupported(NOISE_DRIVER_INACTIVE_REASON)
            is DeviceCommand.SetTouchLock -> CommandResult.Unsupported(NOISE_DRIVER_INACTIVE_REASON)
            is DeviceCommand.SetFindDevice -> CommandResult.Unsupported(NOISE_DRIVER_INACTIVE_REASON)
            is DeviceCommand.SetWearingDetection -> CommandResult.Unsupported(NOISE_DRIVER_INACTIVE_REASON)
            is DeviceCommand.SetDeviceEq -> CommandResult.Unsupported(NOISE_DRIVER_INACTIVE_REASON)
        }

    override fun clearDiagnosticLogs() {
        inventory.clearLogs()
        _repositoryLogs.value = emptyList()
    }

    private fun stopScanInternal(logStop: Boolean) {
        val scanner: BluetoothLeScanner?
        val callback: ScanCallback?
        val wasScanning: Boolean

        synchronized(scanLock) {
            scanTimeoutJob?.cancel()
            scanTimeoutJob = null
            scanner = activeScanner
            callback = activeScanCallback
            wasScanning = _isScanning.value || callback != null
            activeScanner = null
            activeScanCallback = null
            _isScanning.value = false
        }

        if (scanner != null && callback != null) {
            stopScanSafely(scanner, callback)
        }
        if (logStop && wasScanning) {
            appendLog(
                level = DiagnosticLevel.INFO,
                tag = TAG,
                message = "Stopped BLE scan.",
            )
        }
    }

    private fun createScanCallback(): ScanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleScanResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            for (result in results) {
                handleScanResult(result)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "BLE scan failed (errorCode=$errorCode).",
            )
            synchronized(scanLock) {
                scanTimeoutJob?.cancel()
                scanTimeoutJob = null
                activeScanner = null
                activeScanCallback = null
                _isScanning.value = false
            }
        }
    }

    private fun handleScanResult(result: ScanResult) {
        if (!hasScanAndConnectPermissions()) return
        val btDevice = result.device ?: return
        val address = readAddressSafely(btDevice) ?: return
        val deviceId = MacRedactor.stableDeviceId(address)

        val name = result.scanRecord?.deviceName?.takeIf { it.isNotBlank() }
            ?: readDisplayNameSafely(btDevice)
        val btClass = readBluetoothClassSafely(btDevice)
        val majorClass = btClass?.majorDeviceClass
        val deviceClass = btClass?.deviceClass
        val rawUuids = result.scanRecord?.serviceUuids
            ?.map { it.uuid.toString() }
            .orEmpty()
        val normalizedUuids = UuidDirectory.normalizeAll(rawUuids)

        val isAudio = DeviceClassifier.isAudioDevice(
            name = name,
            majorClass = majorClass,
            deviceClass = deviceClass,
            serviceUuids = normalizedUuids,
        )
        if (scanAudioOnly && !isAudio) {
            return
        }

        val classification = DeviceClassifier.classify(
            name = name,
            majorClass = majorClass,
            deviceClass = deviceClass,
            serviceUuids = normalizedUuids,
        )
        val mappedTransport = mapTransportType(readDeviceTypeSafely(btDevice))
        val transportType = if (mappedTransport == BluetoothTransportType.UNKNOWN) {
            BluetoothTransportType.BLE
        } else {
            mappedTransport
        }
        val isBonded = readBondStateSafely(btDevice) == BluetoothDevice.BOND_BONDED

        val discovered = DiscoveredBluetoothDevice(
            id = deviceId,
            name = name,
            kind = classification.kind,
            transportType = transportType,
            isBonded = isBonded,
            isConnected = false,
            rssiDbm = result.rssi,
            serviceUuids = normalizedUuids,
        )

        _scannedDevices.update { current ->
            val existing = current[deviceId]
            val merged = if (existing == null) {
                discovered
            } else {
                discovered.copy(
                    name = discovered.name ?: existing.name,
                    serviceUuids = existing.serviceUuids + discovered.serviceUuids,
                )
            }
            current + (deviceId to merged)
        }
    }

    private fun toManagedDevice(snapshot: BluetoothDeviceSnapshot): ManagedDevice {
        val battery = snapshot.battery
        val capabilities = buildSet {
            if (battery.singlePercent != null) {
                add(Capability.BATTERY_SINGLE)
            }
            if (battery.leftPercent != null || battery.rightPercent != null) {
                add(Capability.BATTERY_LEFT_RIGHT)
            }
            if (battery.casePercent != null) {
                add(Capability.BATTERY_CASE)
            }
            if (battery.isChargingSingle != null ||
                battery.isChargingLeft != null ||
                battery.isChargingRight != null ||
                battery.isChargingCase != null
            ) {
                add(Capability.CHARGING_STATE)
            }
        }

        return ManagedDevice(
            id = snapshot.device.id,
            name = snapshot.device.name,
            kind = snapshot.device.kind,
            supportStatus = snapshot.supportStatus,
            driverId = GenericDriver.DRIVER_ID,
            isConnected = snapshot.device.isConnected,
            connectionProfile = snapshot.connectionProfile,
            battery = battery,
            noiseMode = null,
            ancStrength = null,
            transparencyStrength = null,
            ambientVolume = null,
            wearDetected = null,
            touchLocked = null,
            firmwareVersion = null,
            capabilities = capabilities,
            serviceUuids = snapshot.device.serviceUuids,
        )
    }

    private fun resolveActiveDevice(
        snapshots: List<BluetoothDeviceSnapshot>,
        selectedId: String?,
    ): ManagedDevice? {
        val selected = selectedId?.let { id ->
            snapshots.firstOrNull { it.device.id == id && it.device.isConnected }
        }
        if (selected != null) {
            return toManagedDevice(selected)
        }

        val activeOutput = snapshots.firstOrNull { it.isActiveAudioOutput }
        if (activeOutput != null) {
            return toManagedDevice(activeOutput)
        }

        val firstConnected = snapshots.firstOrNull { it.device.isConnected }
        if (firstConnected != null) {
            return toManagedDevice(firstConnected)
        }

        return null
    }

    private fun combineDiscoveredDevices(
        bondedSnapshots: List<BluetoothDeviceSnapshot>,
        scanned: Map<String, DiscoveredBluetoothDevice>,
    ): List<DiscoveredBluetoothDevice> {
        val bondedById = LinkedHashMap<String, DiscoveredBluetoothDevice>(bondedSnapshots.size)
        for (snapshot in bondedSnapshots) {
            val bonded = snapshot.device
            val scanHit = scanned[bonded.id]
            bondedById[bonded.id] = if (scanHit != null) {
                bonded.copy(
                    name = bonded.name ?: scanHit.name,
                    rssiDbm = scanHit.rssiDbm ?: bonded.rssiDbm,
                    serviceUuids = bonded.serviceUuids + scanHit.serviceUuids,
                )
            } else {
                bonded
            }
        }
        val unbonded = scanned.values
            .filter { it.id !in bondedById }
            .sortedWith(
                compareByDescending<DiscoveredBluetoothDevice> { it.rssiDbm ?: Int.MIN_VALUE }
                    .thenBy { it.name?.lowercase(Locale.ROOT) ?: "\uffff" },
            )
        return bondedById.values.toList() + unbonded
    }

    private fun redactAndMergeLogs(
        inventoryLogs: List<DiagnosticLogEntry>,
        repoLogs: List<DiagnosticLogEntry>,
    ): List<DiagnosticLogEntry> =
        (inventoryLogs + repoLogs)
            .sortedBy { it.timestampEpochMs }
            .takeLast(MAX_LOG_ENTRIES)
            .map { entry ->
                val redacted = MacRedactor.redactLogs(entry.message)
                if (redacted == entry.message) entry else entry.copy(message = redacted)
            }

    private fun hasScanPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.BLUETOOTH_SCAN,
        ) == PackageManager.PERMISSION_GRANTED

    private fun hasConnectPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.BLUETOOTH_CONNECT,
        ) == PackageManager.PERMISSION_GRANTED

    private fun hasScanAndConnectPermissions(): Boolean =
        hasScanPermission() && hasConnectPermission()

    @SuppressLint("MissingPermission")
    private fun startBleScanSafely(
        scanner: BluetoothLeScanner,
        settings: ScanSettings,
        callback: ScanCallback,
    ): Boolean {
        if (!hasScanAndConnectPermissions()) return false
        return try {
            scanner.startScan(emptyList<ScanFilter>(), settings, callback)
            true
        } catch (se: SecurityException) {
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "SecurityException starting BLE scan: ${se.message}",
            )
            false
        } catch (re: RuntimeException) {
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "Failed to start BLE scan: ${re.message}",
            )
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopScanSafely(
        scanner: BluetoothLeScanner,
        callback: ScanCallback,
    ) {
        if (!hasScanPermission()) return
        try {
            scanner.stopScan(callback)
        } catch (se: SecurityException) {
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "SecurityException stopping BLE scan: ${se.message}",
            )
        } catch (re: RuntimeException) {
            appendLog(
                level = DiagnosticLevel.DEBUG,
                tag = TAG,
                message = "Ignoring exception stopping BLE scan: ${re.message}",
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun readAddressSafely(device: BluetoothDevice): String? {
        if (!hasConnectPermission()) return null
        return try {
            device.address
        } catch (_: SecurityException) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun readDisplayNameSafely(device: BluetoothDevice): String? {
        if (!hasConnectPermission()) return null
        return try {
            device.alias?.takeIf { it.isNotBlank() }
                ?: device.name?.takeIf { it.isNotBlank() }
        } catch (_: SecurityException) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun readBluetoothClassSafely(device: BluetoothDevice): BluetoothClass? {
        if (!hasConnectPermission()) return null
        return try {
            device.bluetoothClass
        } catch (_: SecurityException) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun readDeviceTypeSafely(device: BluetoothDevice): Int {
        if (!hasConnectPermission()) return BluetoothDevice.DEVICE_TYPE_UNKNOWN
        return try {
            device.type
        } catch (_: SecurityException) {
            BluetoothDevice.DEVICE_TYPE_UNKNOWN
        }
    }

    @SuppressLint("MissingPermission")
    private fun readBondStateSafely(device: BluetoothDevice): Int {
        if (!hasConnectPermission()) return BluetoothDevice.BOND_NONE
        return try {
            device.bondState
        } catch (_: SecurityException) {
            BluetoothDevice.BOND_NONE
        }
    }

    private fun mapTransportType(type: Int): BluetoothTransportType = when (type) {
        BluetoothDevice.DEVICE_TYPE_CLASSIC -> BluetoothTransportType.CLASSIC
        BluetoothDevice.DEVICE_TYPE_LE -> BluetoothTransportType.BLE
        BluetoothDevice.DEVICE_TYPE_DUAL -> BluetoothTransportType.DUAL
        else -> BluetoothTransportType.UNKNOWN
    }

    private fun appendLog(
        level: DiagnosticLevel,
        tag: String,
        message: String,
        deviceId: String? = null,
    ) {
        val entry = DiagnosticLogEntry(
            timestampEpochMs = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = MacRedactor.redactLogs(message),
            deviceId = deviceId,
        )
        _repositoryLogs.update { current ->
            (current + entry).takeLast(MAX_LOG_ENTRIES)
        }
    }

    companion object {
        private const val TAG = "LiveBluetoothRepo"
        private const val MAX_LOG_ENTRIES = 200
        private const val SCAN_TIMEOUT_MS = 12_000L
        private const val MASKED_MAC_FALLBACK = "XX:XX:XX:XX:XX:XX"

        private const val NOISE_DRIVER_INACTIVE_REASON =
            "Noise control driver is not active for this device yet."
        private const val SYSTEM_MANAGED_CONNECTION_REASON =
            "Android manages audio profile connections in system Bluetooth settings."
    }
}
