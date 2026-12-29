package io.github.aotlover9baseeth.synergy.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothHearingAid
import android.bluetooth.BluetoothLeAudio
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Snapshot of a bonded/discovered Bluetooth device observed via public Android APIs.
 *
 * Raw MAC addresses are never exposed on this snapshot; [device].id uses [MacRedactor.stableDeviceId]
 * and [maskedMac] uses [MacRedactor.maskAddress].
 */
data class BluetoothDeviceSnapshot(
    val device: DiscoveredBluetoothDevice,
    val maskedMac: String,
    val brandModelHint: String?,
    val supportStatus: SupportStatus,
    val connectionProfile: ConnectionProfile,
    val battery: BatteryStatus,
    val isActiveAudioOutput: Boolean,
    val bluetoothType: Int,
)

/**
 * Real Android Bluetooth device inventory backed strictly by public Android SDK APIs
 * (no hidden APIs and no reflection).
 *
 * - Checks [Manifest.permission.BLUETOOTH_CONNECT] before every adapter/device/profile call.
 * - Opens standard [BluetoothProfile] proxies (`A2DP`, `HEADSET`, `HEARING_AID`, and
 *   `LE_AUDIO` on API 33+).
 * - Inspects [AudioManager.getDevices] (`GET_DEVICES_OUTPUTS`) to determine active audio routing.
 * - Performs optional throttled GATT Battery Service (`0x180F` / `0x2A19`) reads on connected
 *   LE/Dual devices on [Dispatchers.IO] with timeout.
 * - Listens to best-effort `android.bluetooth.device.action.BATTERY_LEVEL_CHANGED` broadcasts
 *   (`[VERIFY]` OEM/AOSP optional signal; accepted only when within `0..100`).
 * - Leaves [ConnectionProfile.activeCodec], [ConnectionProfile.sampleRateHz], and
 *   [ConnectionProfile.bitDepth] as `null` (`"Not available"` in UI) because
 *   `BluetoothA2dp.getCodecStatus(...)` is a privileged/hidden API on Android 12+.
 */
class AndroidBluetoothInventory(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) {
    private val appContext = context.applicationContext
    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(BluetoothManager::class.java)
    private val audioManager: AudioManager? =
        appContext.getSystemService(AudioManager::class.java)

    private val refreshMutex = Mutex()
    private val started = AtomicBoolean(false)
    private val receiverRegistered = AtomicBoolean(false)

    private var scope: CoroutineScope? = null

    @Volatile
    private var a2dpProxy: BluetoothProfile? = null

    @Volatile
    private var headsetProxy: BluetoothProfile? = null

    @Volatile
    private var hearingAidProxy: BluetoothProfile? = null

    @Volatile
    private var leAudioProxy: BluetoothProfile? = null

    private val deviceById = ConcurrentHashMap<String, BluetoothDevice>()
    private val sdpRequestedDeviceIds = ConcurrentHashMap.newKeySet<String>()
    private val extraUuidsByDeviceId = ConcurrentHashMap<String, Set<String>>()
    private val batteryReadingsByDeviceId = ConcurrentHashMap<String, BatteryStatus>()
    private val lastGattBatteryAttemptMs = ConcurrentHashMap<String, Long>()

    private val _devices = MutableStateFlow<List<BluetoothDeviceSnapshot>>(emptyList())
    val devices: StateFlow<List<BluetoothDeviceSnapshot>> = _devices.asStateFlow()

    private val _isBluetoothEnabled = MutableStateFlow(false)
    val isBluetoothEnabled: StateFlow<Boolean> = _isBluetoothEnabled.asStateFlow()

    private val _hasConnectPermission = MutableStateFlow(hasConnectPermission())
    val hasConnectPermission: StateFlow<Boolean> = _hasConnectPermission.asStateFlow()

    private val _logs = MutableStateFlow<List<DiagnosticLogEntry>>(emptyList())
    val logs: StateFlow<List<DiagnosticLogEntry>> = _logs.asStateFlow()

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            when (profile) {
                BluetoothProfile.A2DP -> a2dpProxy = proxy
                BluetoothProfile.HEADSET -> headsetProxy = proxy
                BluetoothProfile.HEARING_AID -> hearingAidProxy = proxy
                else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    profile == BluetoothProfile.LE_AUDIO
                ) {
                    leAudioProxy = proxy
                }
            }
            appendLog(
                level = DiagnosticLevel.DEBUG,
                tag = TAG,
                message = "Profile proxy connected: ${profileName(profile)}.",
            )
            scheduleRefresh()
        }

        override fun onServiceDisconnected(profile: Int) {
            when (profile) {
                BluetoothProfile.A2DP -> a2dpProxy = null
                BluetoothProfile.HEADSET -> headsetProxy = null
                BluetoothProfile.HEARING_AID -> hearingAidProxy = null
                else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    profile == BluetoothProfile.LE_AUDIO
                ) {
                    leAudioProxy = null
                }
            }
            appendLog(
                level = DiagnosticLevel.DEBUG,
                tag = TAG,
                message = "Profile proxy disconnected: ${profileName(profile)}.",
            )
            scheduleRefresh()
        }
    }

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    _isBluetoothEnabled.value = (state == BluetoothAdapter.STATE_ON)
                    appendLog(
                        level = DiagnosticLevel.INFO,
                        tag = TAG,
                        message = "Bluetooth adapter state changed ($state).",
                    )
                    scheduleRefresh()
                }

                BluetoothDevice.ACTION_UUID -> {
                    val device = IntentCompat.getParcelableExtra(
                        intent,
                        BluetoothDevice.EXTRA_DEVICE,
                        BluetoothDevice::class.java,
                    )
                    if (device != null && hasConnectPermission()) {
                        handleUuidBroadcast(device, intent)
                    }
                    scheduleRefresh()
                }

                ACTION_BATTERY_LEVEL_CHANGED -> {
                    val device = IntentCompat.getParcelableExtra(
                        intent,
                        BluetoothDevice.EXTRA_DEVICE,
                        BluetoothDevice::class.java,
                    )
                    val level = intent.getIntExtra(EXTRA_BATTERY_LEVEL, -1)
                    if (device != null && level in 0..100 && hasConnectPermission()) {
                        recordBatteryFromBroadcast(device, level)
                    }
                    scheduleRefresh()
                }

                BluetoothDevice.ACTION_BOND_STATE_CHANGED,
                BluetoothDevice.ACTION_ACL_CONNECTED,
                BluetoothDevice.ACTION_ACL_DISCONNECTED,
                BluetoothDevice.ACTION_NAME_CHANGED,
                BluetoothDevice.ACTION_ALIAS_CHANGED,
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothHearingAid.ACTION_CONNECTION_STATE_CHANGED,
                -> scheduleRefresh()

                else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    intent.action == BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED
                ) {
                    scheduleRefresh()
                }
            }
        }
    }

    /** Returns `true` when [Manifest.permission.BLUETOOTH_CONNECT] is granted. */
    fun hasConnectPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.BLUETOOTH_CONNECT,
        ) == PackageManager.PERMISSION_GRANTED

    /** Returns `true` when [Manifest.permission.BLUETOOTH_SCAN] is granted. */
    fun hasScanPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.BLUETOOTH_SCAN,
        ) == PackageManager.PERMISSION_GRANTED

    /**
     * Starts listening for Bluetooth broadcasts, opens standard profile proxies,
     * and triggers an initial inventory refresh. Safe to call multiple times.
     */
    fun start() {
        if (!started.compareAndSet(false, true)) {
            scheduleRefresh()
            return
        }
        val activeScope = CoroutineScope(SupervisorJob() + ioDispatcher)
        scope = activeScope
        registerBluetoothReceiver()
        openProfileProxies()
        activeScope.launch { refresh() }
    }

    /**
     * Unregisters broadcast receivers, closes all profile proxies, and cancels background work.
     */
    fun stop() {
        if (!started.compareAndSet(true, false)) return
        unregisterBluetoothReceiver()
        closeProfileProxies()
        sdpRequestedDeviceIds.clear()
        scope?.cancel()
        scope = null
    }

    /**
     * Resolves an in-memory [BluetoothDevice] handle from its redacted [deviceId].
     * Returns `null` if the device is not currently in the bonded inventory.
     */
    fun resolveBluetoothDevice(deviceId: String): BluetoothDevice? = deviceById[deviceId]

    /** Clears accumulated redacted diagnostic log entries. */
    fun clearLogs() {
        _logs.value = emptyList()
    }

    /**
     * Refreshes bonded device inventory, profile connection states, active audio output routing,
     * SDP UUIDs, and best-effort GATT battery levels.
     */
    suspend fun refresh(): Unit = refreshMutex.withLock {
        val connectGranted = hasConnectPermission()
        _hasConnectPermission.value = connectGranted

        val adapter = bluetoothManager?.adapter
        val btEnabled = adapter?.isEnabled == true
        _isBluetoothEnabled.value = btEnabled

        if (!connectGranted || adapter == null || !btEnabled) {
            if (!connectGranted) {
                appendLog(
                    level = DiagnosticLevel.WARN,
                    tag = TAG,
                    message = "BLUETOOTH_CONNECT permission missing; inventory cleared.",
                )
            }
            _devices.value = emptyList()
            return
        }

        val activeAudioAddresses = readActiveAudioOutputAddresses()
        val bonded = readBondedDevicesSafely(adapter)
        val gattConnectedAddresses = readGattConnectedAddressesSafely()

        val snapshots = mutableListOf<BluetoothDeviceSnapshot>()
        val activeIds = HashSet<String>(bonded.size)

        for (btDevice in bonded) {
            val address = readAddressSafely(btDevice) ?: continue
            val deviceId = MacRedactor.stableDeviceId(address)
            val masked = MacRedactor.maskAddress(address)
            activeIds.add(deviceId)
            deviceById[deviceId] = btDevice

            val name = readDisplayNameSafely(btDevice)
            val btClass = readBluetoothClassSafely(btDevice)
            val majorClass = btClass?.majorDeviceClass
            val deviceClass = btClass?.deviceClass
            val btType = readDeviceTypeSafely(btDevice)

            val rawUuids = readAndNormalizeUuidsSafely(btDevice, deviceId)
            if (rawUuids.isEmpty() && sdpRequestedDeviceIds.add(deviceId)) {
                requestSdpUuidsSafely(btDevice, deviceId)
            }

            val a2dpConnected = isProfileConnectedSafely(a2dpProxy, btDevice)
            val headsetConnected = isProfileConnectedSafely(headsetProxy, btDevice)
            val hearingAidConnected = isProfileConnectedSafely(hearingAidProxy, btDevice)
            val leAudioConnected = isProfileConnectedSafely(leAudioProxy, btDevice)
            val bleConnected = address.uppercase(Locale.ROOT) in gattConnectedAddresses || leAudioConnected
            val isAclConnected = isDeviceConnectedSafely(btDevice)
            val isActiveOutput = address.uppercase(Locale.ROOT) in activeAudioAddresses

            val isConnected = isAclConnected || a2dpConnected || headsetConnected ||
                hearingAidConnected || bleConnected || isActiveOutput

            val transportType = mapTransportType(btType)
            val classification = DeviceClassifier.classify(
                name = name,
                majorClass = majorClass,
                deviceClass = deviceClass,
                serviceUuids = rawUuids,
            )

            // Best-effort GATT Battery Service (0x180F / 0x2A19) read on connected LE/Dual devices.
            if (isConnected &&
                (transportType == BluetoothTransportType.BLE || transportType == BluetoothTransportType.DUAL)
            ) {
                maybeReadGattBattery(btDevice, deviceId)
            }

            val battery = batteryReadingsByDeviceId[deviceId] ?: BatteryStatus()

            // Active A2DP codec is intentionally null ("Not available" in UI) because
            // BluetoothA2dp.getCodecStatus(...) is privileged/hidden on Android 12+.
            val profile = ConnectionProfile(
                transportType = transportType,
                isA2dpConnected = a2dpConnected,
                isHfpConnected = headsetConnected,
                isBleConnected = bleConnected,
                activeCodec = null,
                sampleRateHz = null,
                bitDepth = null,
            )

            val discovered = DiscoveredBluetoothDevice(
                id = deviceId,
                name = name,
                kind = classification.kind,
                transportType = transportType,
                isBonded = true,
                isConnected = isConnected,
                rssiDbm = null,
                serviceUuids = rawUuids,
            )

            snapshots += BluetoothDeviceSnapshot(
                device = discovered,
                maskedMac = masked,
                brandModelHint = classification.brandModelHint,
                supportStatus = classification.supportStatus,
                connectionProfile = profile,
                battery = battery,
                isActiveAudioOutput = isActiveOutput,
                bluetoothType = btType,
            )
        }

        // Remove stale entries for unbonded devices.
        deviceById.keys.retainAll(activeIds)
        sdpRequestedDeviceIds.retainAll(activeIds)
        extraUuidsByDeviceId.keys.retainAll(activeIds)
        batteryReadingsByDeviceId.keys.retainAll(activeIds)
        lastGattBatteryAttemptMs.keys.retainAll(activeIds)

        _devices.value = snapshots.sortedWith(
            compareByDescending<BluetoothDeviceSnapshot> { it.isActiveAudioOutput }
                .thenByDescending { it.device.isConnected }
                .thenBy { it.device.name?.lowercase(Locale.ROOT) ?: "\uffff" },
        )
    }

    private fun scheduleRefresh(): Job? =
        scope?.launch { refresh() }

    private fun registerBluetoothReceiver() {
        if (!receiverRegistered.compareAndSet(false, true)) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothDevice.ACTION_NAME_CHANGED)
            addAction(BluetoothDevice.ACTION_ALIAS_CHANGED)
            addAction(BluetoothDevice.ACTION_UUID)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHearingAid.ACTION_CONNECTION_STATE_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                addAction(BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED)
            }
            addAction(ACTION_BATTERY_LEVEL_CHANGED)
        }
        ContextCompat.registerReceiver(
            appContext,
            bluetoothReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    private fun unregisterBluetoothReceiver() {
        if (!receiverRegistered.compareAndSet(true, false)) return
        try {
            appContext.unregisterReceiver(bluetoothReceiver)
        } catch (_: IllegalArgumentException) {
            // Receiver already unregistered.
        }
    }

    @SuppressLint("MissingPermission")
    private fun openProfileProxies() {
        if (!hasConnectPermission()) return
        val adapter = bluetoothManager?.adapter ?: return
        try {
            adapter.getProfileProxy(appContext, profileListener, BluetoothProfile.A2DP)
            adapter.getProfileProxy(appContext, profileListener, BluetoothProfile.HEADSET)
            adapter.getProfileProxy(appContext, profileListener, BluetoothProfile.HEARING_AID)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                adapter.getProfileProxy(appContext, profileListener, BluetoothProfile.LE_AUDIO)
            }
        } catch (se: SecurityException) {
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "SecurityException opening Bluetooth profile proxies: ${se.message}",
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun closeProfileProxies() {
        val adapter = bluetoothManager?.adapter ?: return
        val proxies = listOf(
            BluetoothProfile.A2DP to a2dpProxy,
            BluetoothProfile.HEADSET to headsetProxy,
            BluetoothProfile.HEARING_AID to hearingAidProxy,
        )
        for ((profile, proxy) in proxies) {
            if (proxy != null) {
                try {
                    adapter.closeProfileProxy(profile, proxy)
                } catch (_: Throwable) {
                    // Ignore profile proxy close failures during shutdown.
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            leAudioProxy?.let { proxy ->
                try {
                    adapter.closeProfileProxy(BluetoothProfile.LE_AUDIO, proxy)
                } catch (_: Throwable) {
                    // Ignore LE Audio proxy close failures during shutdown.
                }
            }
        }
        a2dpProxy = null
        headsetProxy = null
        hearingAidProxy = null
        leAudioProxy = null
    }

    @SuppressLint("MissingPermission")
    private fun readBondedDevicesSafely(adapter: BluetoothAdapter): Set<BluetoothDevice> {
        if (!hasConnectPermission()) return emptySet()
        return try {
            adapter.bondedDevices.orEmpty()
        } catch (se: SecurityException) {
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "SecurityException reading bonded devices: ${se.message}",
            )
            emptySet()
        }
    }

    @SuppressLint("MissingPermission")
    private fun readGattConnectedAddressesSafely(): Set<String> {
        if (!hasConnectPermission()) return emptySet()
        val manager = bluetoothManager ?: return emptySet()
        return try {
            manager.getConnectedDevices(BluetoothProfile.GATT)
                .mapNotNull { readAddressSafely(it)?.uppercase(Locale.ROOT) }
                .toSet()
        } catch (_: SecurityException) {
            emptySet()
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
    private fun readBluetoothClassSafely(device: BluetoothDevice) =
        if (!hasConnectPermission()) {
            null
        } else {
            try {
                device.bluetoothClass
            } catch (_: SecurityException) {
                null
            }
        }

    @SuppressLint("MissingPermission")
    private fun readDeviceTypeSafely(device: BluetoothDevice): Int =
        if (!hasConnectPermission()) {
            BluetoothDevice.DEVICE_TYPE_UNKNOWN
        } else {
            try {
                device.type
            } catch (_: SecurityException) {
                BluetoothDevice.DEVICE_TYPE_UNKNOWN
            }
        }

    @SuppressLint("MissingPermission")
    private fun readAndNormalizeUuidsSafely(device: BluetoothDevice, deviceId: String): Set<String> {
        if (!hasConnectPermission()) return emptySet()
        val adapterUuids = try {
            device.uuids?.map { it.uuid.toString() }.orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }
        val cached = extraUuidsByDeviceId[deviceId].orEmpty()
        return UuidDirectory.normalizeAll(adapterUuids + cached)
    }

    @SuppressLint("MissingPermission")
    private fun requestSdpUuidsSafely(device: BluetoothDevice, deviceId: String) {
        if (!hasConnectPermission()) return
        try {
            val startedSdp = device.fetchUuidsWithSdp()
            appendLog(
                level = DiagnosticLevel.DEBUG,
                tag = TAG,
                message = "Requested SDP UUID fetch (dispatched=$startedSdp).",
                deviceId = deviceId,
            )
        } catch (se: SecurityException) {
            appendLog(
                level = DiagnosticLevel.WARN,
                tag = TAG,
                message = "SecurityException fetching SDP UUIDs: ${se.message}",
                deviceId = deviceId,
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun isProfileConnectedSafely(proxy: BluetoothProfile?, device: BluetoothDevice): Boolean {
        if (proxy == null || !hasConnectPermission()) return false
        return try {
            proxy.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED
        } catch (_: SecurityException) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun isDeviceConnectedSafely(device: BluetoothDevice): Boolean {
        if (!hasConnectPermission()) return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
                Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1
            ) {
                device.isConnected(BluetoothDevice.TRANSPORT_BREDR) ||
                    device.isConnected(BluetoothDevice.TRANSPORT_LE)
            } else {
                false
            }
        } catch (_: SecurityException) {
            false
        }
    }

    private fun readActiveAudioOutputAddresses(): Set<String> {
        val manager = audioManager ?: return emptySet()
        val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return outputs.asSequence()
            .filter { isBluetoothOutputType(it.type) }
            .mapNotNull { info -> info.address.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT) }
            .toSet()
    }

    private fun isBluetoothOutputType(type: Int): Boolean {
        if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            type == AudioDeviceInfo.TYPE_HEARING_AID ||
            type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            type == AudioDeviceInfo.TYPE_BLE_SPEAKER
        ) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            type == AudioDeviceInfo.TYPE_BLE_BROADCAST
        ) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN &&
            type == AudioDeviceInfo.TYPE_BLE_HEARING_AID
        ) {
            return true
        }
        return false
    }

    @SuppressLint("MissingPermission")
    private fun handleUuidBroadcast(device: BluetoothDevice, intent: Intent) {
        val address = readAddressSafely(device) ?: return
        val deviceId = MacRedactor.stableDeviceId(address)
        val parcelables = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayExtra(BluetoothDevice.EXTRA_UUID, ParcelUuid::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayExtra(BluetoothDevice.EXTRA_UUID)
        }
        val uuids = parcelables
            ?.mapNotNull { (it as? ParcelUuid)?.uuid?.toString() }
            .orEmpty()
        if (uuids.isNotEmpty()) {
            extraUuidsByDeviceId[deviceId] = UuidDirectory.normalizeAll(uuids)
            appendLog(
                level = DiagnosticLevel.DEBUG,
                tag = TAG,
                message = "Updated ${uuids.size} SDP UUID(s).",
                deviceId = deviceId,
            )
        }
    }

    private fun recordBatteryFromBroadcast(device: BluetoothDevice, level: Int) {
        val address = readAddressSafely(device) ?: return
        val deviceId = MacRedactor.stableDeviceId(address)
        val now = clockEpochMs()
        val existing = batteryReadingsByDeviceId[deviceId]
        batteryReadingsByDeviceId[deviceId] = (existing ?: BatteryStatus()).copy(
            singlePercent = level,
            updatedAtEpochMs = now,
        )
        appendLog(
            level = DiagnosticLevel.DEBUG,
            tag = TAG,
            message = "Observed broadcast battery level ($level%).",
            deviceId = deviceId,
        )
    }

    private suspend fun maybeReadGattBattery(device: BluetoothDevice, deviceId: String) {
        if (!hasConnectPermission()) return
        val now = clockEpochMs()
        val previousAttempt = lastGattBatteryAttemptMs[deviceId]
        if (previousAttempt != null && now - previousAttempt < GATT_BATTERY_TTL_MS) {
            return
        }
        lastGattBatteryAttemptMs[deviceId] = now

        val level = readGattBatteryLevel(device, deviceId) ?: return
        val existing = batteryReadingsByDeviceId[deviceId]
        batteryReadingsByDeviceId[deviceId] = (existing ?: BatteryStatus()).copy(
            singlePercent = level,
            updatedAtEpochMs = clockEpochMs(),
        )
        appendLog(
            level = DiagnosticLevel.DEBUG,
            tag = TAG,
            message = "Read GATT Battery Service level ($level%).",
            deviceId = deviceId,
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun readGattBatteryLevel(device: BluetoothDevice, deviceId: String): Int? =
        withContext(ioDispatcher) {
            if (!hasConnectPermission()) return@withContext null
            withTimeoutOrNull(GATT_READ_TIMEOUT_MS) {
                suspendCancellableCoroutine { continuation ->
                    var gattRef: BluetoothGatt? = null

                    fun finish(value: Int?) {
                        closeGattSafely(gattRef)
                        gattRef = null
                        if (continuation.isActive) {
                            continuation.resume(value)
                        }
                    }

                    val callback = object : BluetoothGattCallback() {
                        override fun onConnectionStateChange(
                            gatt: BluetoothGatt,
                            status: Int,
                            newState: Int,
                        ) {
                            if (status != BluetoothGatt.GATT_SUCCESS) {
                                finish(null)
                                return
                            }
                            if (newState == BluetoothProfile.STATE_CONNECTED) {
                                if (!hasConnectPermission()) {
                                    finish(null)
                                    return
                                }
                                try {
                                    if (!gatt.discoverServices()) {
                                        finish(null)
                                    }
                                } catch (_: SecurityException) {
                                    finish(null)
                                }
                            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                                finish(null)
                            }
                        }

                        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                            if (status != BluetoothGatt.GATT_SUCCESS || !hasConnectPermission()) {
                                finish(null)
                                return
                            }
                            val batteryService = gatt.getService(BATTERY_SERVICE_JAVA_UUID)
                            val batteryChar = batteryService?.getCharacteristic(BATTERY_LEVEL_CHAR_JAVA_UUID)
                            if (batteryChar == null) {
                                finish(null)
                                return
                            }
                            try {
                                if (!gatt.readCharacteristic(batteryChar)) {
                                    finish(null)
                                }
                            } catch (_: SecurityException) {
                                finish(null)
                            }
                        }

                        override fun onCharacteristicRead(
                            gatt: BluetoothGatt,
                            characteristic: BluetoothGattCharacteristic,
                            value: ByteArray,
                            status: Int,
                        ) {
                            finish(parseBatteryLevel(characteristic, value, status))
                        }

                        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
                        override fun onCharacteristicRead(
                            gatt: BluetoothGatt,
                            characteristic: BluetoothGattCharacteristic,
                            status: Int,
                        ) {
                            @Suppress("DEPRECATION")
                            val legacyValue = characteristic.value
                            finish(parseBatteryLevel(characteristic, legacyValue, status))
                        }
                    }

                    try {
                        gattRef = device.connectGatt(
                            appContext,
                            false,
                            callback,
                            BluetoothDevice.TRANSPORT_LE,
                        )
                        if (gattRef == null) {
                            finish(null)
                        }
                    } catch (se: SecurityException) {
                        appendLog(
                            level = DiagnosticLevel.WARN,
                            tag = TAG,
                            message = "SecurityException connecting GATT for Battery Service: ${se.message}",
                            deviceId = deviceId,
                        )
                        finish(null)
                    }

                    continuation.invokeOnCancellation {
                        closeGattSafely(gattRef)
                        gattRef = null
                    }
                }
            }
        }

    @SuppressLint("MissingPermission")
    private fun closeGattSafely(gatt: BluetoothGatt?) {
        if (gatt == null) return
        if (hasConnectPermission()) {
            try {
                gatt.disconnect()
            } catch (_: Throwable) {
                // Ignore GATT disconnect errors during cleanup.
            }
            try {
                gatt.close()
            } catch (_: Throwable) {
                // Ignore GATT close errors during cleanup.
            }
        }
    }

    private fun parseBatteryLevel(
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray?,
        status: Int,
    ): Int? {
        if (status != BluetoothGatt.GATT_SUCCESS) return null
        if (characteristic.uuid != BATTERY_LEVEL_CHAR_JAVA_UUID) return null
        val firstByte = value?.firstOrNull() ?: return null
        val level = firstByte.toInt() and 0xFF
        return level.takeIf { it in 0..100 }
    }

    private fun mapTransportType(type: Int): BluetoothTransportType = when (type) {
        BluetoothDevice.DEVICE_TYPE_CLASSIC -> BluetoothTransportType.CLASSIC
        BluetoothDevice.DEVICE_TYPE_LE -> BluetoothTransportType.BLE
        BluetoothDevice.DEVICE_TYPE_DUAL -> BluetoothTransportType.DUAL
        else -> BluetoothTransportType.UNKNOWN
    }

    private fun profileName(profile: Int): String = when {
        profile == BluetoothProfile.A2DP -> "A2DP"
        profile == BluetoothProfile.HEADSET -> "HEADSET"
        profile == BluetoothProfile.HEARING_AID -> "HEARING_AID"
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            profile == BluetoothProfile.LE_AUDIO -> "LE_AUDIO"
        else -> "PROFILE_$profile"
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
            message = MacRedactor.redactLogs(message),
            deviceId = deviceId,
        )
        _logs.value = (_logs.value + entry).takeLast(MAX_LOG_ENTRIES)
    }

    companion object {
        private const val TAG = "AndroidBtInventory"
        private const val MAX_LOG_ENTRIES = 200
        private const val GATT_READ_TIMEOUT_MS = 5_000L
        private const val GATT_BATTERY_TTL_MS = 60_000L

        /**
         * `[VERIFY]` Best-effort system/OEM broadcast emitted on some Android devices for
         * HFP/accessory battery level updates. Not a public SDK constant on [BluetoothDevice].
         */
        private const val ACTION_BATTERY_LEVEL_CHANGED =
            "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        private const val EXTRA_BATTERY_LEVEL =
            "android.bluetooth.device.extra.BATTERY_LEVEL"

        private val BATTERY_SERVICE_JAVA_UUID: UUID =
            UUID.fromString(UuidDirectory.BATTERY_SERVICE_UUID)
        private val BATTERY_LEVEL_CHAR_JAVA_UUID: UUID =
            UUID.fromString(UuidDirectory.BATTERY_LEVEL_CHARACTERISTIC_UUID)
    }
}
