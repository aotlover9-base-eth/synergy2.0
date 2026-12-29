package io.github.aotlover9baseeth.synergy.bluetooth

import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.CommandResult
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Fallback read-only [VendorDriver] for Bluetooth audio devices without an active
 * vendor-specific protocol adapter.
 *
 * Matches any device at [MatchScore.GENERIC] and opens a [GenericDeviceSession]
 * that exposes no writable capabilities and rejects vendor commands with
 * [CommandResult.Unsupported].
 */
class GenericDriver : VendorDriver {

    override val id: String = DRIVER_ID

    override val status: SupportStatus = SupportStatus.PLANNED

    override fun match(device: DeviceFacts): MatchScore = MatchScore.GENERIC

    override suspend fun open(device: DeviceFacts, transport: Transport): DeviceSession =
        GenericDeviceSession(
            deviceId = device.id,
            transport = transport,
        )

    companion object {
        const val DRIVER_ID = "generic"
    }
}

/**
 * Read-only [DeviceSession] backed by [GenericDriver].
 */
class GenericDeviceSession(
    val deviceId: String,
    private val transport: Transport,
) : DeviceSession {

    private val _state = MutableStateFlow(
        DeviceState(
            isConnected = true,
            noiseMode = null,
        ),
    )
    override val state: StateFlow<DeviceState> = _state.asStateFlow()

    private val _capabilities = MutableStateFlow<Set<Capability>>(emptySet())
    override val capabilities: StateFlow<Set<Capability>> = _capabilities.asStateFlow()

    override suspend fun send(command: DeviceCommand): CommandResult =
        CommandResult.Unsupported(
            "Generic read-only profile does not support vendor command ${command::class.simpleName}.",
        )

    override fun close() {
        try {
            transport.close()
        } catch (_: Exception) {
            // Ignore close errors on teardown.
        }
        _state.value = _state.value.copy(isConnected = false)
    }
}
