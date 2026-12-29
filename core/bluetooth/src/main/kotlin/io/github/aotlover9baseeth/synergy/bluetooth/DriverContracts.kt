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
    val noiseMode: NoiseMode? = null,
)

/** Commands that can be dispatched over an open [DeviceSession]. */
sealed interface DeviceCommand {
    data class SetNoiseMode(val mode: NoiseMode) : DeviceCommand
}

/** Underlying Bluetooth transport handle bound to a single [DeviceSession]. */
interface Transport : AutoCloseable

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
