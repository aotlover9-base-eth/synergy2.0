package io.github.aotlover9baseeth.synergy.bluetooth

import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import kotlinx.coroutines.flow.StateFlow

/** Coarse hardware form factor used to classify discovered Bluetooth audio devices. */
enum class DeviceKind {
    EARBUDS,
    HEADPHONES,
    SPEAKER,
    NECKBAND,
    CAR,
    HEARING_AID,
    OTHER,
}

/** Observed identity and GATT/SDP metadata used by drivers to match a device. */
data class DeviceFacts(
    val id: String,
    val name: String?,
    val kind: DeviceKind,
    val serviceUuids: Set<String> = emptySet(),
)

/** Confidence level reported by a [VendorDriver] when evaluating [DeviceFacts]. */
enum class MatchScore {
    NONE,
    GENERIC,
    FAMILY,
    EXACT,
}

/** Live session state emitted by an active [DeviceSession]. */
data class DeviceState(
    val isConnected: Boolean = false,
    val battery: BatteryStatus = BatteryStatus(),
    val noiseMode: NoiseMode? = null,
    val ancStrength: Int? = null,
    val transparencyStrength: Int? = null,
    val ambientVolume: Int? = null,
    val wearDetected: Boolean? = null,
    val wearDetectionEnabled: Boolean? = null,
    val touchLocked: Boolean? = null,
    val isFindDeviceActive: Boolean = false,
    val firmwareVersion: String? = null,
    val deviceEqPresetId: String? = null,
    val deviceEqPresetCode: Int? = null,
    val deviceEqCustomGainsDb: List<Float>? = null,
    val deviceEqEnabled: Boolean = false,
    val activeServiceUuid: String? = null,
    val lastError: String? = null,
    val companionAppConflict: Boolean = false,
)

/** Commands that can be dispatched over an open [DeviceSession]. */
sealed interface DeviceCommand {
    data class SetNoiseMode(val mode: NoiseMode) : DeviceCommand
    data class SetAncStrength(val level: Int) : DeviceCommand
    data class SetTransparencyStrength(val level: Int) : DeviceCommand
    data class SetAmbientVolume(val level: Int) : DeviceCommand
    data class SetTouchLock(val locked: Boolean) : DeviceCommand
    data class SetFindDevice(val active: Boolean) : DeviceCommand
    data class SetWearingDetection(val enabled: Boolean) : DeviceCommand
    data class SetDeviceEq(
        val presetId: String?,
        val gainsDb: List<Float>,
        val enabled: Boolean,
    ) : DeviceCommand
}

/** Underlying Bluetooth transport handle bound to a single [DeviceSession]. */
interface Transport : AutoCloseable

/** Bidirectional byte-stream [Transport] (implemented by RFCOMM sockets and test doubles). */
interface ByteStreamTransport : Transport {
    val serviceUuid: String?
    val isOpen: Boolean

    suspend fun write(bytes: ByteArray)

    /** Reads up to `buffer.size` bytes into [buffer], returning the count read or `-1` on EOF. */
    suspend fun read(buffer: ByteArray): Int
}

/**
 * Exception raised when opening an RFCOMM transport fails, indicating whether the control channel
 * is likely held by the OEM companion app (Galaxy Wearable / Xiaomi Earbuds).
 */
class TransportConnectException(
    message: String,
    val likelyCompanionConflict: Boolean = false,
    cause: Throwable? = null,
) : Exception(message, cause)

/** Sink for redacted protocol and transport diagnostics. */
fun interface ProtocolLogSink {
    fun log(level: DiagnosticLevel, tag: String, message: String, deviceId: String?)
}

/** Helper to format raw protocol frames into bounded, MAC-redacted hex strings for diagnostics. */
object ProtocolHex {
    fun format(bytes: ByteArray, maxBytes: Int = 64): String {
        if (bytes.isEmpty()) return "<empty>"
        val count = minOf(bytes.size, maxBytes)
        val hex = buildString(count * 3) {
            for (i in 0 until count) {
                if (i > 0) append(' ')
                val v = bytes[i].toInt() and 0xFF
                val hi = "0123456789ABCDEF"[v ushr 4]
                val lo = "0123456789ABCDEF"[v and 0x0F]
                append(hi).append(lo)
            }
            if (bytes.size > maxBytes) {
                append(" ... (+").append(bytes.size - maxBytes).append("B)")
            }
        }
        return MacRedactor.redactLogs(hex)
    }
}

/** Active protocol session managing state observation and command dispatch for a device. */
interface DeviceSession : AutoCloseable {
    val state: StateFlow<DeviceState>
    val capabilities: StateFlow<Set<Capability>>

    suspend fun send(command: DeviceCommand): CommandResult
}

/** Pluggable driver contract capable of matching a device and opening a [DeviceSession]. */
interface VendorDriver {
    val id: String
    val status: SupportStatus

    fun match(device: DeviceFacts): MatchScore

    suspend fun open(device: DeviceFacts, transport: Transport): DeviceSession
}
