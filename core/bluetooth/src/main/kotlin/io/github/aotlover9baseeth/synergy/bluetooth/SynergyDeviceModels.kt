package io.github.aotlover9baseeth.synergy.bluetooth

import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import kotlinx.coroutines.flow.StateFlow

/**
 * Physical Bluetooth transport used to communicate with an audio device.
 */
enum class BluetoothTransportType {
    /** Classic BR/EDR link (e.g., A2DP, HFP, SPP/RFCOMM). */
    CLASSIC,

    /** Bluetooth Low Energy GATT link. */
    BLE,

    /** Device exposes both Classic and BLE links simultaneously. */
    DUAL,

    /** Transport type has not yet been determined. */
    UNKNOWN,
}

/**
 * Active audio and control link metadata observed for a Bluetooth device.
 *
 * Nullable fields are `null` when unavailable from the platform or driver.
 */
data class ConnectionProfile(
    val transportType: BluetoothTransportType = BluetoothTransportType.UNKNOWN,
    val isA2dpConnected: Boolean = false,
    val isHfpConnected: Boolean = false,
    val isBleConnected: Boolean = false,
    val activeCodec: String? = null,
    val sampleRateHz: Int? = null,
    val bitDepth: Int? = null,
)

/**
 * Observed battery percentages and charging states reported by a device driver.
 *
 * Unknown readings remain `null` so the UI never displays fabricated values.
 */
data class BatteryStatus(
    val singlePercent: Int? = null,
    val leftPercent: Int? = null,
    val rightPercent: Int? = null,
    val casePercent: Int? = null,
    val isChargingSingle: Boolean? = null,
    val isChargingLeft: Boolean? = null,
    val isChargingRight: Boolean? = null,
    val isChargingCase: Boolean? = null,
    val updatedAtEpochMs: Long? = null,
) {
    /** `true` when at least one real battery percentage has been observed. */
    val hasAnyReading: Boolean
        get() = singlePercent != null || leftPercent != null || rightPercent != null || casePercent != null
}

/**
 * Canonical domain representation of a Bluetooth audio device managed by Synergy.
 */
data class ManagedDevice(
    val id: String,
    val name: String?,
    val kind: DeviceKind,
    val supportStatus: SupportStatus,
    val driverId: String? = null,
    val isConnected: Boolean = false,
    val connectionProfile: ConnectionProfile = ConnectionProfile(),
    val battery: BatteryStatus = BatteryStatus(),
    val noiseMode: NoiseMode? = null,
    val ancStrength: Int? = null,
    val transparencyStrength: Int? = null,
    val ambientVolume: Int? = null,
    val wearDetected: Boolean? = null,
    val touchLocked: Boolean? = null,
    val firmwareVersion: String? = null,
    val capabilities: Set<Capability> = emptySet(),
    val serviceUuids: Set<String> = emptySet(),
)

/**
 * Metadata for a bonded or scanned Bluetooth audio device discovered by the adapter
 * prior to or during driver matching.
 */
data class DiscoveredBluetoothDevice(
    val id: String,
    val name: String?,
    val kind: DeviceKind,
    val transportType: BluetoothTransportType = BluetoothTransportType.UNKNOWN,
    val isBonded: Boolean = false,
    val isConnected: Boolean = false,
    val rssiDbm: Int? = null,
    val serviceUuids: Set<String> = emptySet(),
)

/**
 * Severity level for redacted protocol and connection diagnostic logs.
 */
enum class DiagnosticLevel {
    DEBUG,
    INFO,
    WARN,
    ERROR,
}

/**
 * Single redacted diagnostic log entry emitted by Bluetooth discovery or driver sessions.
 *
 * Implementations must never store raw MAC addresses or sensitive identifiers in [message].
 */
data class DiagnosticLogEntry(
    val timestampEpochMs: Long,
    val level: DiagnosticLevel = DiagnosticLevel.INFO,
    val tag: String,
    val message: String,
    val deviceId: String? = null,
)

/**
 * Single source of truth for Bluetooth device discovery, active session state,
 * control dispatch, and redacted diagnostic logs across the app, widget, and notification.
 */
interface DeviceRepository {
    /** All known managed devices and their latest observed state. */
    val managedDevices: StateFlow<List<ManagedDevice>>

    /** Currently selected or active connected device, or `null` if none. */
    val activeDevice: StateFlow<ManagedDevice?>

    /** Raw Bluetooth devices discovered from system bonded/connected/scan sources. */
    val discoveredDevices: StateFlow<List<DiscoveredBluetoothDevice>>

    /** Bounded stream of redacted diagnostic log entries. */
    val diagnosticLogs: StateFlow<List<DiagnosticLogEntry>>

    /** Refreshes device inventory and connection state from the Bluetooth adapter. */
    suspend fun refreshDevices()

    /** Selects the active device shown in the primary UI and system entry points. */
    suspend fun selectActiveDevice(deviceId: String): CommandResult

    /** Opens a protocol transport and driver session for [deviceId]. */
    suspend fun connect(deviceId: String): CommandResult

    /** Closes the active protocol transport and driver session for [deviceId]. */
    suspend fun disconnect(deviceId: String): CommandResult

    /** Sets the noise control operating mode on [deviceId]. */
    suspend fun setNoiseMode(deviceId: String, mode: NoiseMode): CommandResult

    /** Sets the active noise cancellation intensity level on [deviceId]. */
    suspend fun setAncStrength(deviceId: String, level: Int): CommandResult

    /** Sets the transparency pass-through intensity level on [deviceId]. */
    suspend fun setTransparencyStrength(deviceId: String, level: Int): CommandResult

    /** Sets the ambient sound volume level on [deviceId]. */
    suspend fun setAmbientVolume(deviceId: String, level: Int): CommandResult

    /** Enables or disables touch/button lock on [deviceId]. */
    suspend fun setTouchLock(deviceId: String, locked: Boolean): CommandResult

    /** Triggers the locate/ring tone on [deviceId]. */
    suspend fun triggerFindDevice(deviceId: String): CommandResult

    /** Dispatches a typed [DeviceCommand] directly to [deviceId]. */
    suspend fun sendCommand(deviceId: String, command: DeviceCommand): CommandResult

    /** Clears all accumulated diagnostic log entries. */
    fun clearDiagnosticLogs()
}
