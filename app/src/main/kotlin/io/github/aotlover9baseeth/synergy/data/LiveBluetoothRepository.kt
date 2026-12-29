package io.github.aotlover9baseeth.synergy.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import io.github.aotlover9baseeth.synergy.audio.EqBuiltInPresets
import io.github.aotlover9baseeth.synergy.bluetooth.AndroidBluetoothInventory
import io.github.aotlover9baseeth.synergy.bluetooth.AndroidRfcommConnector
import io.github.aotlover9baseeth.synergy.bluetooth.BatteryStatus
import io.github.aotlover9baseeth.synergy.bluetooth.BluetoothDeviceSnapshot
import io.github.aotlover9baseeth.synergy.bluetooth.BluetoothTransportType
import io.github.aotlover9baseeth.synergy.bluetooth.CompanionPairingManager
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceClassifier
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceCommand
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceFacts
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceKind
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceRepository
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceSession
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceState
import io.github.aotlover9baseeth.synergy.bluetooth.DiagnosticLevel
import io.github.aotlover9baseeth.synergy.bluetooth.DiagnosticLogEntry
import io.github.aotlover9baseeth.synergy.bluetooth.DiscoveredBluetoothDevice
import io.github.aotlover9baseeth.synergy.bluetooth.GalaxyBuds2Driver
import io.github.aotlover9baseeth.synergy.bluetooth.GenericDriver
import io.github.aotlover9baseeth.synergy.bluetooth.MacRedactor
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.bluetooth.MatchScore
import io.github.aotlover9baseeth.synergy.bluetooth.PairingLaunchResult
import io.github.aotlover9baseeth.synergy.bluetooth.ProtocolLogSink
import io.github.aotlover9baseeth.synergy.bluetooth.ReconnectBackoff
import io.github.aotlover9baseeth.synergy.bluetooth.RedmiBuds6Driver
import io.github.aotlover9baseeth.synergy.bluetooth.RfcommConnector
import io.github.aotlover9baseeth.synergy.bluetooth.TransportConnectException
import io.github.aotlover9baseeth.synergy.bluetooth.UuidDirectory
import io.github.aotlover9baseeth.synergy.bluetooth.VendorDriver
import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Real Android Bluetooth [DeviceRepository] implementation with live vendor RFCOMM sessions.
 *
 * Projects bonded/connected [AndroidBluetoothInventory] snapshots into [ManagedDevice] entries,
 * automatically attaches matching [VendorDriver] sessions over [RfcommConnector] (with
 * exponential-backoff reconnect and companion-app conflict detection), performs permission-checked
 * BLE scanning with auto-stop, and coordinates [CompanionPairingManager] association requests
 * with strict MAC redaction.
 */
class LiveBluetoothRepository(
    context: Context,
    private val inventory: AndroidBluetoothInventory,
    private val pairingManager: CompanionPairingManager,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val rfcommConnector: RfcommConnector = AndroidRfcommConnector(ioDispatcher),
) : DeviceRepository {

    private val appContext: Context = context.applicationContext ?: context
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val bluetoothManager: BluetoothManager? by lazy {
        try {
            appContext.getSystemService(BluetoothManager::class.java)
        } catch (_: Throwable) {
            null
        }
    }

    private val scanLock = Any()
    private var activeScanner: BluetoothLeScanner? = null
    private var activeScanCallback: ScanCallback? = null
    private var activeDiscoveryReceiver: BroadcastReceiver? = null
    private var scanTimeoutJob: Job? = null

    @Volatile
    private var scanAudioOnly: Boolean = true

    private val selectedActiveDeviceId = MutableStateFlow<String?>(null)
    private val _scannedDevices = MutableStateFlow<Map<String, DiscoveredBluetoothDevice>>(emptyMap())
    private val _repositoryLogs = MutableStateFlow<List<DiagnosticLogEntry>>(emptyList())
    private val _isScanning = MutableStateFlow(false)
    private val _sessionStates = MutableStateFlow<Map<String, SessionOverlay>>(emptyMap())

    private val protocolLogSink = ProtocolLogSink { level, tag, message, deviceId ->
        appendLog(level = level, tag = tag, message = message, deviceId = deviceId)
    }

    private val drivers: List<VendorDriver> = listOf(
        GalaxyBuds2Driver(logSink = protocolLogSink),
        RedmiBuds6Driver(logSink = protocolLogSink),
        GenericDriver(),
    )

    private val sessionLock = Any()
    private val sessions = HashMap<String, ActiveSessionHolder>()
    private val connectMutexByDevice = ConcurrentHashMap<String, Mutex>()
    private val uuidRefreshAttemptedDeviceIds = ConcurrentHashMap.newKeySet<String>()

    val hasConnectPermission: StateFlow<Boolean> = inventory.hasConnectPermission
    val isBluetoothEnabled: StateFlow<Boolean> = inventory.isBluetoothEnabled
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    val deviceEqState: StateFlow<Map<String, DeviceEqState>> = _sessionStates
        .map { overlays ->
            overlays.mapNotNull { (deviceId, overlay) ->
                if (!overlay.deviceState.isConnected) {
                    null
                } else {
                    deviceId to overlay.deviceState.toDeviceEqState()
                }
            }.toMap()
        }
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = emptyMap(),
        )

    override val managedDevices: StateFlow<List<ManagedDevice>> = combine(
        inventory.devices,
        _sessionStates,
    ) { snapshots, overlays ->
        snapshots.map { snapshot -> toManagedDevice(snapshot, overlays[snapshot.device.id]) }
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = inventory.devices.value.map { snapshot ->
            toManagedDevice(snapshot, _sessionStates.value[snapshot.device.id])
        },
    )

    override val activeDevice: StateFlow<ManagedDevice?> = combine(
        inventory.devices,
        _sessionStates,
        selectedActiveDeviceId,
    ) { snapshots, overlays, selectedId ->
        resolveActiveDevice(snapshots, overlays, selectedId)
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = resolveActiveDevice(
            inventory.devices.value,
            _sessionStates.value,
            selectedActiveDeviceId.value,
        ),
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

    init {
        scope.launch {
            inventory.devices.collect { snapshots ->
                reconcileVendorSessions(snapshots)
            }
        }
    }

    /**
     * Starts both BLE scanning and Classic Bluetooth inquiry on [ioDispatcher] after checking
     * [Manifest.permission.BLUETOOTH_SCAN] and [Manifest.permission.BLUETOOTH_CONNECT],
     * auto-stopping after 12 seconds.
     */
    suspend fun startScan(audioOnly: Boolean) = withContext(ioDispatcher) {
        if (!hasScanAndConnectPermissions()) {
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "BLUETOOTH_SCAN or BLUETOOTH_CONNECT permission missing; scan skipped.",
            )
            return@withContext
        }

        val adapter = bluetoothManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "Bluetooth adapter disabled or unavailable; scan skipped.",
            )
            return@withContext
        }

        stopScanInternal(logStop = false)

        scanAudioOnly = audioOnly
        _scannedDevices.value = emptyMap()

        val scanner = adapter.bluetoothLeScanner
        val callback = if (scanner != null) createScanCallback() else null
        val bleStarted = if (scanner != null && callback != null) {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            startBleScanSafely(scanner, settings, callback)
        } else {
            false
        }

        val classicStarted = startClassicDiscoverySafely(adapter)

        if (!bleStarted && !classicStarted) {
            _isScanning.value = false
            return@withContext
        }

        synchronized(scanLock) {
            activeScanner = if (bleStarted) scanner else null
            activeScanCallback = if (bleStarted) callback else null
            _isScanning.value = true
            scanTimeoutJob?.cancel()
            scanTimeoutJob = scope.launch {
                delay(SCAN_TIMEOUT_MS)
                appendLog(
                    level = DiagnosticLevel.INFO,
                    tag = TAG,
                    message = "Bluetooth scan auto-stopped after 12 seconds.",
                )
                stopScanInternal(logStop = false)
            }
        }

        appendLog(
            level = DiagnosticLevel.INFO,
            tag = TAG,
            message = "Started scan (audioOnly=$audioOnly, ble=$bleStarted, classic=$classicStarted).",
        )
    }

    /**
     * Stops any active BLE scan or Classic discovery and cancels the auto-stop timer.
     */
    fun stopScan() {
        stopScanInternal(logStop = true)
    }

    /**
     * Initiates a [CompanionDeviceManager] association request and logs the redacted outcome.
     * Stops Synergy's active BLE/Classic scan first so it does not contend with the system chooser.
     */
    suspend fun requestCompanionAssociation(audioOnly: Boolean): PairingLaunchResult {
        stopScanInternal(logStop = false)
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
     * Records an app-level diagnostic message (redacted against MAC leaks) into [diagnosticLogs].
     */
    fun recordSystemDiagnostic(message: String, deviceId: String? = null) {
        appendLog(
            level = DiagnosticLevel.INFO,
            tag = TAG,
            message = message,
            deviceId = deviceId,
        )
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

    override suspend fun connect(deviceId: String): CommandResult {
        val snapshot = inventory.devices.value.firstOrNull { it.device.id == deviceId }
            ?: return CommandResult.Unsupported("Unknown device.")
        val driver = matchVendorDriver(snapshot.toDeviceFacts())
            ?: return CommandResult.Unsupported(SYSTEM_MANAGED_CONNECTION_REASON)

        val currentJob = currentCoroutineContext()[Job]
        val existingOpen = synchronized(sessionLock) {
            val holder = sessions[deviceId]
            val activeSession = holder?.session
            if (activeSession != null && activeSession.state.value.isConnected) {
                sessions[deviceId] = holder.copy(
                    manuallyDisconnected = false,
                    lastConnectError = null,
                    likelyCompanionConflict = false,
                    reconnectAttempts = 0,
                )
                return@synchronized activeSession
            }
            holder?.reconnectJob?.cancel()
            holder?.job?.cancel()
            holder?.session?.let(::closeQuietly)
            sessions[deviceId] = ActiveSessionHolder(
                driver = driver,
                session = null,
                job = currentJob,
                reconnectJob = null,
                manuallyDisconnected = false,
                lastConnectError = null,
                likelyCompanionConflict = false,
                reconnectAttempts = 0,
            )
            null
        }
        if (existingOpen != null) {
            return CommandResult.Success
        }

        return try {
            openVendorSession(snapshot = snapshot, driver = driver, isManual = true)
        } finally {
            synchronized(sessionLock) {
                val cur = sessions[deviceId]
                if (cur != null && cur.job === currentJob && cur.session == null) {
                    sessions[deviceId] = cur.copy(job = null)
                }
            }
        }
    }

    override suspend fun disconnect(deviceId: String): CommandResult {
        val snapshot = inventory.devices.value.firstOrNull { it.device.id == deviceId }
        val matchedDriver = snapshot?.let { matchVendorDriver(it.toDeviceFacts()) }
        val hadSession = synchronized(sessionLock) { sessions.containsKey(deviceId) }
        if (matchedDriver == null && !hadSession) {
            return if (snapshot == null) {
                CommandResult.Unsupported("Unknown device.")
            } else {
                CommandResult.Unsupported(SYSTEM_MANAGED_CONNECTION_REASON)
            }
        }

        val toClose: DeviceSession?
        val jobToCancel: Job?
        val reconnectToCancel: Job?
        synchronized(sessionLock) {
            val holder = sessions[deviceId]
            toClose = holder?.session
            jobToCancel = holder?.job
            reconnectToCancel = holder?.reconnectJob
            val targetDriver = holder?.driver ?: matchedDriver
            if (targetDriver != null) {
                sessions[deviceId] = ActiveSessionHolder(
                    driver = targetDriver,
                    session = null,
                    job = null,
                    reconnectJob = null,
                    manuallyDisconnected = true,
                    lastConnectError = null,
                    likelyCompanionConflict = false,
                    reconnectAttempts = 0,
                )
            } else {
                sessions.remove(deviceId)
            }
        }
        reconnectToCancel?.cancel()
        jobToCancel?.cancel()
        closeQuietly(toClose)
        _sessionStates.update { it - deviceId }

        appendLog(
            level = DiagnosticLevel.INFO,
            tag = TAG,
            message = "Closed vendor control session.",
            deviceId = deviceId,
        )
        return CommandResult.Success
    }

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
        val commandLabel = when (command) {
            is DeviceCommand.SetNoiseMode -> "SetNoiseMode(${command.mode})"
            is DeviceCommand.SetAncStrength -> "SetAncStrength(${command.level})"
            is DeviceCommand.SetTransparencyStrength -> "SetTransparencyStrength(${command.level})"
            is DeviceCommand.SetAmbientVolume -> "SetAmbientVolume(${command.level})"
            is DeviceCommand.SetTouchLock -> "SetTouchLock(${command.locked})"
            is DeviceCommand.SetFindDevice -> "SetFindDevice(${command.active})"
            is DeviceCommand.SetWearingDetection -> "SetWearingDetection(${command.enabled})"
            is DeviceCommand.SetDeviceEq ->
                "SetDeviceEq(enabled=${command.enabled}, preset=${command.presetId ?: "custom"})"
        }

        val holder = synchronized(sessionLock) { sessions[deviceId] }
        val openSession = holder?.session?.takeIf { it.state.value.isConnected }
        if (openSession == null) {
            val snapshot = inventory.devices.value.firstOrNull { it.device.id == deviceId }
                ?: return CommandResult.Unsupported("Unknown device.")
            if (matchVendorDriver(snapshot.toDeviceFacts()) == null) {
                return CommandResult.Unsupported(NOISE_DRIVER_INACTIVE_REASON)
            }
            if (holder?.likelyCompanionConflict == true) {
                return CommandResult.Rejected(COMPANION_CONFLICT_REASON)
            }
            return CommandResult.NotConnected
        }

        val result = openSession.send(command)
        val outcomeText = when (result) {
            CommandResult.Success -> "success"
            CommandResult.Timeout -> "timeout"
            CommandResult.NotConnected -> "not connected"
            is CommandResult.Unsupported -> "unsupported (${MacRedactor.redactLogs(result.reason)})"
            is CommandResult.Rejected -> "rejected (${MacRedactor.redactLogs(result.reason)})"
        }
        appendLog(
            level = if (result is CommandResult.Success) DiagnosticLevel.INFO else DiagnosticLevel.WARN,
            tag = TAG,
            message = MacRedactor.redactLogs("Command $commandLabel -> $outcomeText"),
            deviceId = deviceId,
        )
        return result
    }

    override fun clearDiagnosticLogs() {
        inventory.clearLogs()
        _repositoryLogs.value = emptyList()
    }

    private fun reconcileVendorSessions(snapshots: List<BluetoothDeviceSnapshot>) {
        val snapshotsById = snapshots.associateBy { it.device.id }
        val disconnectedHolders = mutableListOf<Pair<String, ActiveSessionHolder>>()
        val toLaunch = mutableListOf<Pair<BluetoothDeviceSnapshot, VendorDriver>>()

        synchronized(sessionLock) {
            val iterator = sessions.entries.iterator()
            while (iterator.hasNext()) {
                val (deviceId, holder) = iterator.next()
                val snapshot = snapshotsById[deviceId]
                if (snapshot == null || !snapshot.device.isConnected) {
                    disconnectedHolders.add(deviceId to holder)
                    iterator.remove()
                }
            }

            for (snapshot in snapshots) {
                if (!snapshot.device.isConnected) continue
                val deviceId = snapshot.device.id
                val driver = matchVendorDriver(snapshot.toDeviceFacts()) ?: continue
                val holder = sessions[deviceId]

                val shouldAttach = when {
                    holder == null -> true
                    holder.manuallyDisconnected -> false
                    holder.likelyCompanionConflict -> false
                    holder.session?.state?.value?.isConnected == true -> false
                    holder.job?.isActive == true -> false
                    holder.reconnectJob?.isActive == true -> false
                    else -> true
                }
                if (shouldAttach) {
                    val launchJob = launchAutoOpenJobLocked(snapshot, driver, holder)
                    sessions[deviceId] = ActiveSessionHolder(
                        driver = driver,
                        session = null,
                        job = launchJob,
                        reconnectJob = null,
                        manuallyDisconnected = false,
                        lastConnectError = null,
                        likelyCompanionConflict = false,
                        reconnectAttempts = holder?.reconnectAttempts ?: 0,
                    )
                    toLaunch.clear() // placeholder; job already launched under scope
                }
            }
        }

        if (disconnectedHolders.isNotEmpty()) {
            val disconnectedIds = disconnectedHolders.map { it.first }.toSet()
            _sessionStates.update { current -> current - disconnectedIds }
            for ((deviceId, holder) in disconnectedHolders) {
                uuidRefreshAttemptedDeviceIds.remove(deviceId)
                holder.reconnectJob?.cancel()
                holder.job?.cancel()
                closeQuietly(holder.session)
            }
        }
    }

    private fun launchAutoOpenJobLocked(
        snapshot: BluetoothDeviceSnapshot,
        driver: VendorDriver,
        previousHolder: ActiveSessionHolder?,
    ): Job {
        val deviceId = snapshot.device.id
        previousHolder?.session?.let(::closeQuietly)
        return scope.launch {
            val myJob = currentCoroutineContext()[Job]
            val result = try {
                openVendorSession(snapshot = snapshot, driver = driver, isManual = false)
            } finally {
                synchronized(sessionLock) {
                    val cur = sessions[deviceId]
                    if (cur != null && cur.job === myJob && cur.session == null) {
                        sessions[deviceId] = cur.copy(job = null)
                    }
                }
            }
            if (result is CommandResult.Rejected) {
                scheduleReconnectIfEligible(deviceId, driver)
            }
        }
    }

    private suspend fun openVendorSession(
        snapshot: BluetoothDeviceSnapshot,
        driver: VendorDriver,
        isManual: Boolean,
    ): CommandResult = mutexForDevice(snapshot.device.id).withLock {
        val deviceId = snapshot.device.id
        val precheck = synchronized(sessionLock) {
            val holder = sessions[deviceId]
            when {
                !isManual && holder?.manuallyDisconnected == true -> CommandResult.NotConnected
                !isManual && holder?.likelyCompanionConflict == true ->
                    CommandResult.Rejected(holder.lastConnectError ?: COMPANION_CONFLICT_REASON)
                holder?.session?.state?.value?.isConnected == true -> CommandResult.Success
                else -> null
            }
        }
        if (precheck != null) {
            return@withLock precheck
        }

        var effectiveSnapshot = inventory.devices.value.firstOrNull { it.device.id == deviceId } ?: snapshot
        if (effectiveSnapshot.device.serviceUuids.isEmpty() && uuidRefreshAttemptedDeviceIds.add(deviceId)) {
            inventory.refresh()
            effectiveSnapshot = inventory.devices.value.firstOrNull { it.device.id == deviceId }
                ?: effectiveSnapshot
        }

        if (!effectiveSnapshot.device.isConnected) {
            return@withLock CommandResult.NotConnected
        }

        val btDevice = inventory.resolveBluetoothDevice(deviceId)
        if (btDevice == null) {
            val reason = "Bluetooth device handle unavailable; refresh inventory and retry."
            synchronized(sessionLock) {
                val cur = sessions[deviceId] ?: ActiveSessionHolder(driver = driver)
                sessions[deviceId] = cur.copy(
                    session = null,
                    lastConnectError = reason,
                )
            }
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = reason,
                deviceId = deviceId,
            )
            return@withLock CommandResult.NotConnected
        }

        val candidateUuids = candidateUuidsFor(driver)
        val transport = try {
            withContext(ioDispatcher) {
                rfcommConnector.open(
                    device = btDevice,
                    candidateUuids = candidateUuids,
                    hasConnectPermission = ::hasConnectPermission,
                    isDiscoveryActive = ::isDiscoveryActiveSafely,
                    cancelDiscovery = ::cancelDiscoverySafely,
                    logSink = protocolLogSink,
                    deviceId = deviceId,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: TransportConnectException) {
            val reason = if (e.likelyCompanionConflict) {
                COMPANION_CONFLICT_REASON
            } else {
                MacRedactor.redactLogs(e.message ?: "Failed to open RFCOMM control channel.")
            }
            synchronized(sessionLock) {
                val cur = sessions[deviceId] ?: ActiveSessionHolder(driver = driver)
                sessions[deviceId] = cur.copy(
                    session = null,
                    lastConnectError = reason,
                    likelyCompanionConflict = e.likelyCompanionConflict,
                )
            }
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = reason,
                deviceId = deviceId,
            )
            return@withLock CommandResult.Rejected(reason)
        } catch (t: Throwable) {
            val reason = MacRedactor.redactLogs(t.message ?: "Failed to open RFCOMM control channel.")
            synchronized(sessionLock) {
                val cur = sessions[deviceId] ?: ActiveSessionHolder(driver = driver)
                sessions[deviceId] = cur.copy(
                    session = null,
                    lastConnectError = reason,
                )
            }
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = reason,
                deviceId = deviceId,
            )
            return@withLock CommandResult.Rejected(reason)
        }

        val session = try {
            driver.open(effectiveSnapshot.toDeviceFacts(), transport)
        } catch (e: CancellationException) {
            closeQuietly(transport)
            throw e
        } catch (t: Throwable) {
            closeQuietly(transport)
            val reason = MacRedactor.redactLogs(t.message ?: "Vendor driver failed to open session.")
            synchronized(sessionLock) {
                val cur = sessions[deviceId] ?: ActiveSessionHolder(driver = driver)
                sessions[deviceId] = cur.copy(
                    session = null,
                    lastConnectError = reason,
                )
            }
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = reason,
                deviceId = deviceId,
            )
            return@withLock CommandResult.Rejected(reason)
        }

        val initialState = session.state.value
        val sessionLastError = initialState.lastError
        if (!initialState.isConnected && sessionLastError != null) {
            val reason = MacRedactor.redactLogs(sessionLastError)
            closeQuietly(session)
            synchronized(sessionLock) {
                val cur = sessions[deviceId] ?: ActiveSessionHolder(driver = driver)
                sessions[deviceId] = cur.copy(
                    session = null,
                    lastConnectError = reason,
                    likelyCompanionConflict = initialState.companionAppConflict,
                )
            }
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = reason,
                deviceId = deviceId,
            )
            return@withLock CommandResult.Rejected(reason)
        }

        val aborted = synchronized(sessionLock) {
            val cur = sessions[deviceId]
            cur?.manuallyDisconnected == true ||
                inventory.devices.value.none { it.device.id == deviceId && it.device.isConnected }
        }
        if (aborted) {
            closeQuietly(session)
            return@withLock CommandResult.NotConnected
        }

        val collectorJob = scope.launch {
            combine(session.state, session.capabilities) { state, caps ->
                state to caps
            }.collect { (state, caps) ->
                handleSessionEmission(deviceId, driver, session, state, caps)
            }
        }

        synchronized(sessionLock) {
            val cur = sessions[deviceId]
            cur?.reconnectJob?.cancel()
            if (cur?.session != null && cur.session !== session) {
                closeQuietly(cur.session)
            }
            sessions[deviceId] = ActiveSessionHolder(
                driver = driver,
                session = session,
                job = collectorJob,
                reconnectJob = null,
                manuallyDisconnected = false,
                lastConnectError = null,
                likelyCompanionConflict = false,
                reconnectAttempts = cur?.reconnectAttempts ?: 0,
            )
        }

        handleSessionEmission(
            deviceId = deviceId,
            driver = driver,
            session = session,
            state = session.state.value,
            capabilities = session.capabilities.value,
        )

        appendLog(
            level = DiagnosticLevel.INFO,
            tag = TAG,
            message = "Opened ${driver.id} vendor session.",
            deviceId = deviceId,
        )
        CommandResult.Success
    }

    private fun handleSessionEmission(
        deviceId: String,
        driver: VendorDriver,
        session: DeviceSession,
        state: DeviceState,
        capabilities: Set<Capability>,
    ) {
        var shouldScheduleReconnect = false
        var droppedJob: Job? = null

        synchronized(sessionLock) {
            val holder = sessions[deviceId] ?: return
            if (holder.session !== session) return

            if (state.isConnected) {
                if (holder.reconnectAttempts != 0 ||
                    holder.lastConnectError != null ||
                    holder.likelyCompanionConflict
                ) {
                    sessions[deviceId] = holder.copy(
                        reconnectAttempts = 0,
                        lastConnectError = null,
                        likelyCompanionConflict = false,
                    )
                }
            } else {
                droppedJob = holder.job
                val isCompanionConflict = state.companionAppConflict
                val error = state.lastError?.let { MacRedactor.redactLogs(it) }
                    ?: if (isCompanionConflict) COMPANION_CONFLICT_REASON else null
                sessions[deviceId] = holder.copy(
                    session = null,
                    job = null,
                    lastConnectError = error,
                    likelyCompanionConflict = isCompanionConflict,
                )
                val deviceStillConnected = inventory.devices.value.any {
                    it.device.id == deviceId && it.device.isConnected
                }
                shouldScheduleReconnect = deviceStillConnected &&
                    !holder.manuallyDisconnected &&
                    !isCompanionConflict
            }
        }

        if (state.isConnected) {
            _sessionStates.update { current ->
                current + (
                    deviceId to SessionOverlay(
                        driverId = driver.id,
                        supportStatus = driver.status,
                        deviceState = state,
                        capabilities = capabilities,
                    )
                )
            }
        } else {
            _sessionStates.update { current -> current - deviceId }
            droppedJob?.cancel()
            closeQuietly(session)
            if (shouldScheduleReconnect) {
                appendLog(
                    level = DiagnosticLevel.WARN,
                    tag = TAG,
                    message = "Vendor control session dropped unexpectedly; scheduling reconnect.",
                    deviceId = deviceId,
                )
                scheduleReconnectIfEligible(deviceId, driver)
            }
        }
    }

    private fun scheduleReconnectIfEligible(deviceId: String, driver: VendorDriver) {
        synchronized(sessionLock) {
            val holder = sessions[deviceId] ?: return
            if (holder.manuallyDisconnected || holder.likelyCompanionConflict) return
            if (holder.session?.state?.value?.isConnected == true) return
            if (holder.reconnectJob?.isActive == true || holder.job?.isActive == true) return
            if (holder.reconnectAttempts >= MAX_RECONNECT_ATTEMPTS) {
                appendLog(
                    level = DiagnosticLevel.WARN,
                    tag = TAG,
                    message = "Vendor reconnect attempts exhausted ($MAX_RECONNECT_ATTEMPTS).",
                    deviceId = deviceId,
                )
                return
            }
            val stillConnected = inventory.devices.value.any {
                it.device.id == deviceId && it.device.isConnected
            }
            if (!stillConnected) return

            val attemptIndex = holder.reconnectAttempts
            val delayMs = ReconnectBackoff.computeDelayMs(attempt = attemptIndex)
            val reconnectJob = scope.launch {
                val myJob = currentCoroutineContext()[Job]
                delay(delayMs)

                val latestSnapshot = inventory.devices.value.firstOrNull {
                    it.device.id == deviceId && it.device.isConnected
                }
                if (latestSnapshot == null) {
                    synchronized(sessionLock) {
                        val cur = sessions[deviceId]
                        if (cur != null && cur.reconnectJob === myJob) {
                            sessions[deviceId] = cur.copy(reconnectJob = null)
                        }
                    }
                    return@launch
                }

                synchronized(sessionLock) {
                    val cur = sessions[deviceId]
                    if (cur == null || cur.manuallyDisconnected || cur.likelyCompanionConflict) {
                        return@launch
                    }
                    sessions[deviceId] = cur.copy(
                        reconnectJob = null,
                        job = myJob,
                        reconnectAttempts = attemptIndex + 1,
                    )
                }

                appendLog(
                    level = DiagnosticLevel.INFO,
                    tag = TAG,
                    message = "Reconnecting ${driver.id} session (attempt ${attemptIndex + 1}/$MAX_RECONNECT_ATTEMPTS).",
                    deviceId = deviceId,
                )

                val result = try {
                    openVendorSession(
                        snapshot = latestSnapshot,
                        driver = driver,
                        isManual = false,
                    )
                } finally {
                    synchronized(sessionLock) {
                        val cur = sessions[deviceId]
                        if (cur != null && cur.job === myJob && cur.session == null) {
                            sessions[deviceId] = cur.copy(job = null)
                        }
                    }
                }
                if (result is CommandResult.Rejected) {
                    scheduleReconnectIfEligible(deviceId, driver)
                }
            }
            sessions[deviceId] = holder.copy(reconnectJob = reconnectJob)
        }
    }

    private fun matchVendorDriver(facts: DeviceFacts): VendorDriver? {
        var bestFamily: VendorDriver? = null
        for (driver in drivers) {
            when (driver.match(facts)) {
                MatchScore.EXACT -> return driver
                MatchScore.FAMILY -> if (bestFamily == null) {
                    bestFamily = driver
                }
                MatchScore.GENERIC,
                MatchScore.NONE,
                -> Unit
            }
        }
        return bestFamily
    }

    private fun candidateUuidsFor(driver: VendorDriver): List<String> = when (driver) {
        is GalaxyBuds2Driver -> GalaxyBuds2Driver.CANDIDATE_SERVICE_UUIDS
        is RedmiBuds6Driver -> RedmiBuds6Driver.CANDIDATE_SERVICE_UUIDS
        else -> emptyList()
    }

    private fun mutexForDevice(deviceId: String): Mutex =
        connectMutexByDevice.getOrPut(deviceId) { Mutex() }

    private fun stopScanInternal(logStop: Boolean) {
        val scanner: BluetoothLeScanner?
        val callback: ScanCallback?
        val discoveryReceiver: BroadcastReceiver?
        val wasScanning: Boolean

        synchronized(scanLock) {
            scanTimeoutJob?.cancel()
            scanTimeoutJob = null
            scanner = activeScanner
            callback = activeScanCallback
            discoveryReceiver = activeDiscoveryReceiver
            wasScanning = _isScanning.value || callback != null || discoveryReceiver != null
            activeScanner = null
            activeScanCallback = null
            activeDiscoveryReceiver = null
            _isScanning.value = false
        }

        if (scanner != null && callback != null) {
            stopScanSafely(scanner, callback)
        }
        if (discoveryReceiver != null) {
            unregisterDiscoveryReceiverSafely(discoveryReceiver)
            cancelDiscoverySafely()
        }
        if (logStop && wasScanning) {
            appendLog(
                level = DiagnosticLevel.INFO,
                tag = TAG,
                message = "Stopped Bluetooth scan.",
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun startClassicDiscoverySafely(adapter: BluetoothAdapter): Boolean {
        if (!hasScanAndConnectPermissions()) return false
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    BluetoothDevice.ACTION_FOUND -> handleClassicFoundIntent(intent)
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                        val hasBle = synchronized(scanLock) { activeScanCallback != null }
                        if (!hasBle) {
                            stopScanInternal(logStop = false)
                        }
                    }
                }
            }
        }
        return try {
            val filter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            }
            ContextCompat.registerReceiver(
                appContext,
                receiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
            synchronized(scanLock) {
                activeDiscoveryReceiver = receiver
            }
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
            val started = adapter.startDiscovery()
            if (!started) {
                synchronized(scanLock) {
                    if (activeDiscoveryReceiver === receiver) {
                        activeDiscoveryReceiver = null
                    }
                }
                unregisterDiscoveryReceiverSafely(receiver)
            }
            started
        } catch (se: SecurityException) {
            unregisterDiscoveryReceiverSafely(receiver)
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "SecurityException starting Classic discovery: ${se.message}",
            )
            false
        } catch (re: RuntimeException) {
            unregisterDiscoveryReceiverSafely(receiver)
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "Failed to start Classic discovery: ${re.message}",
            )
            false
        }
    }

    private fun unregisterDiscoveryReceiverSafely(receiver: BroadcastReceiver) {
        try {
            appContext.unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
            // Receiver already unregistered.
        }
    }

    private fun handleClassicFoundIntent(intent: Intent) {
        if (!hasScanAndConnectPermissions()) return
        val btDevice = IntentCompat.getParcelableExtra(
            intent,
            BluetoothDevice.EXTRA_DEVICE,
            BluetoothDevice::class.java,
        ) ?: return
        val address = readAddressSafely(btDevice) ?: return
        val deviceId = MacRedactor.stableDeviceId(address)

        val extraName = intent.getStringExtra(BluetoothDevice.EXTRA_NAME)?.takeIf { it.isNotBlank() }
        val name = extraName ?: readDisplayNameSafely(btDevice)
        val extraClass = IntentCompat.getParcelableExtra(
            intent,
            BluetoothDevice.EXTRA_CLASS,
            BluetoothClass::class.java,
        )
        val btClass = extraClass ?: readBluetoothClassSafely(btDevice)
        val majorClass = btClass?.majorDeviceClass
        val deviceClass = btClass?.deviceClass
        val rssiRaw = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)
        val rssiDbm = if (rssiRaw == Short.MIN_VALUE) null else rssiRaw.toInt()

        val isAudio = DeviceClassifier.isAudioDevice(
            name = name,
            majorClass = majorClass,
            deviceClass = deviceClass,
            serviceUuids = emptySet(),
        )
        if (scanAudioOnly && !isAudio) {
            return
        }

        val classification = DeviceClassifier.classify(
            name = name,
            majorClass = majorClass,
            deviceClass = deviceClass,
            serviceUuids = emptySet(),
        )
        val mappedTransport = mapTransportType(readDeviceTypeSafely(btDevice))
        val transportType = if (mappedTransport == BluetoothTransportType.UNKNOWN) {
            BluetoothTransportType.CLASSIC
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
            rssiDbm = rssiDbm,
            serviceUuids = emptySet(),
        )

        _scannedDevices.update { current ->
            val existing = current[deviceId]
            val merged = if (existing == null) {
                discovered
            } else {
                existing.copy(
                    name = discovered.name ?: existing.name,
                    kind = if (discovered.kind != DeviceKind.OTHER) discovered.kind else existing.kind,
                    rssiDbm = discovered.rssiDbm ?: existing.rssiDbm,
                    isBonded = existing.isBonded || discovered.isBonded,
                )
            }
            current + (deviceId to merged)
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

    private fun toManagedDevice(
        snapshot: BluetoothDeviceSnapshot,
        overlay: SessionOverlay?,
    ): ManagedDevice {
        val activeOverlay = overlay?.takeIf { it.deviceState.isConnected }
        val battery = if (activeOverlay != null) {
            mergeBattery(snapshot.battery, activeOverlay.deviceState.battery)
        } else {
            snapshot.battery
        }

        val inventoryCapabilities = buildSet {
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

        return if (activeOverlay != null) {
            val state = activeOverlay.deviceState
            ManagedDevice(
                id = snapshot.device.id,
                name = snapshot.device.name,
                kind = snapshot.device.kind,
                supportStatus = activeOverlay.supportStatus,
                driverId = activeOverlay.driverId,
                isConnected = snapshot.device.isConnected,
                connectionProfile = snapshot.connectionProfile,
                battery = battery,
                noiseMode = state.noiseMode,
                ancStrength = state.ancStrength,
                transparencyStrength = state.transparencyStrength,
                ambientVolume = state.ambientVolume,
                wearDetected = state.wearDetected,
                touchLocked = state.touchLocked,
                firmwareVersion = state.firmwareVersion,
                capabilities = inventoryCapabilities + activeOverlay.capabilities,
                serviceUuids = snapshot.device.serviceUuids,
            )
        } else {
            ManagedDevice(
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
                capabilities = inventoryCapabilities,
                serviceUuids = snapshot.device.serviceUuids,
            )
        }
    }

    private fun mergeBattery(
        inventoryBattery: BatteryStatus,
        vendorBattery: BatteryStatus,
    ): BatteryStatus {
        val hasVendorLrCase = vendorBattery.leftPercent != null ||
            vendorBattery.rightPercent != null ||
            vendorBattery.casePercent != null
        val hasVendorCharging = vendorBattery.isChargingLeft != null ||
            vendorBattery.isChargingRight != null ||
            vendorBattery.isChargingCase != null ||
            vendorBattery.isChargingSingle != null
        if (!vendorBattery.hasAnyReading && !hasVendorCharging) {
            return inventoryBattery
        }
        return BatteryStatus(
            singlePercent = vendorBattery.singlePercent
                ?: if (hasVendorLrCase) null else inventoryBattery.singlePercent,
            leftPercent = vendorBattery.leftPercent ?: inventoryBattery.leftPercent,
            rightPercent = vendorBattery.rightPercent ?: inventoryBattery.rightPercent,
            casePercent = vendorBattery.casePercent ?: inventoryBattery.casePercent,
            isChargingSingle = vendorBattery.isChargingSingle ?: inventoryBattery.isChargingSingle,
            isChargingLeft = vendorBattery.isChargingLeft ?: inventoryBattery.isChargingLeft,
            isChargingRight = vendorBattery.isChargingRight ?: inventoryBattery.isChargingRight,
            isChargingCase = vendorBattery.isChargingCase ?: inventoryBattery.isChargingCase,
            updatedAtEpochMs = vendorBattery.updatedAtEpochMs ?: inventoryBattery.updatedAtEpochMs,
        )
    }

    private fun resolveActiveDevice(
        snapshots: List<BluetoothDeviceSnapshot>,
        overlays: Map<String, SessionOverlay>,
        selectedId: String?,
    ): ManagedDevice? {
        val selected = selectedId?.let { id ->
            snapshots.firstOrNull { it.device.id == id && it.device.isConnected }
        }
        if (selected != null) {
            return toManagedDevice(selected, overlays[selected.device.id])
        }

        val activeOutput = snapshots.firstOrNull { it.isActiveAudioOutput }
        if (activeOutput != null) {
            return toManagedDevice(activeOutput, overlays[activeOutput.device.id])
        }

        val firstConnected = snapshots.firstOrNull { it.device.isConnected }
        if (firstConnected != null) {
            return toManagedDevice(firstConnected, overlays[firstConnected.device.id])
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
        return unbonded + bondedById.values.toList()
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

    private fun BluetoothDeviceSnapshot.toDeviceFacts(): DeviceFacts = DeviceFacts(
        id = device.id,
        name = device.name,
        kind = device.kind,
        serviceUuids = device.serviceUuids,
    )

    private fun DeviceState.toDeviceEqState(): DeviceEqState {
        val presetId = deviceEqPresetId
        val presetGains = presetId?.let { id ->
            EqBuiltInPresets.all.firstOrNull { it.id == id }?.gainsDb
        }
        val customGains = deviceEqCustomGainsDb?.let { raw ->
            if (raw.size == EqBuiltInPresets.bandsHz.size) {
                raw
            } else {
                EqBuiltInPresets.interpolateToBands(raw, EqBuiltInPresets.bandsHz.size)
            }
        }
        val gainsDb = customGains ?: presetGains ?: List(EqBuiltInPresets.bandsHz.size) { 0f }
        return DeviceEqState(
            selectedPresetId = presetId,
            gainsDb = gainsDb,
            isEnabled = deviceEqEnabled,
        )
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
    private fun isDiscoveryActiveSafely(): Boolean {
        if (!hasScanAndConnectPermissions()) return false
        return try {
            bluetoothManager?.adapter?.isDiscovering == true
        } catch (_: SecurityException) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun cancelDiscoverySafely() {
        if (!hasScanAndConnectPermissions()) return
        try {
            bluetoothManager?.adapter?.cancelDiscovery()
        } catch (se: SecurityException) {
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "SecurityException cancelling Bluetooth discovery: ${se.message}",
            )
        }
    }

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

    private fun closeQuietly(closeable: AutoCloseable?) {
        if (closeable == null) return
        try {
            closeable.close()
        } catch (_: Exception) {
            // Best-effort close on teardown.
        }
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

    private data class ActiveSessionHolder(
        val driver: VendorDriver,
        val session: DeviceSession? = null,
        val job: Job? = null,
        val reconnectJob: Job? = null,
        val manuallyDisconnected: Boolean = false,
        val lastConnectError: String? = null,
        val likelyCompanionConflict: Boolean = false,
        val reconnectAttempts: Int = 0,
    )

    private data class SessionOverlay(
        val driverId: String,
        val supportStatus: SupportStatus,
        val deviceState: DeviceState,
        val capabilities: Set<Capability>,
    )

    companion object {
        private const val TAG = "LiveBluetoothRepo"
        private const val MAX_LOG_ENTRIES = 200
        private const val SCAN_TIMEOUT_MS = 12_000L
        private const val MAX_RECONNECT_ATTEMPTS = 3
        private const val MASKED_MAC_FALLBACK = "XX:XX:XX:XX:XX:XX"

        private const val NOISE_DRIVER_INACTIVE_REASON =
            "Noise control driver is not active for this device yet."
        private const val SYSTEM_MANAGED_CONNECTION_REASON =
            "Android manages audio profile connections in system Bluetooth settings."
        private const val COMPANION_CONFLICT_REASON =
            "Could not open control channel; force-stop Galaxy Wearable / Xiaomi Earbuds and retry."
    }
}
