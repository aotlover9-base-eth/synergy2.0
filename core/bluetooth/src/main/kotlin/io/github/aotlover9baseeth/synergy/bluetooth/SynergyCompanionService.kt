package io.github.aotlover9baseeth.synergy.bluetooth

import android.companion.AssociationInfo
import android.companion.CompanionDeviceManager
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.os.Build
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Redacted presence notification emitted by [SynergyCompanionService].
 */
data class CompanionPresenceUpdate(
    val deviceId: String?,
    val maskedMac: String,
    val associationId: Int?,
    val isPresent: Boolean,
    val sourceEvent: String,
    val timestampEpochMs: Long,
)

/**
 * [CompanionDeviceService] that receives companion device appearance, disappearance,
 * and presence events across Android 12–17 (API 31–37) and publishes redacted
 * [CompanionPresenceUpdate] signals for observers.
 */
class SynergyCompanionService : CompanionDeviceService() {

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onDeviceAppeared(address: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
        publishAddressPresence(
            address = address,
            isPresent = true,
            sourceEvent = "LEGACY_APPEARED",
        )
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onDeviceDisappeared(address: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
        publishAddressPresence(
            address = address,
            isPresent = false,
            sourceEvent = "LEGACY_DISAPPEARED",
        )
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onDeviceAppeared(associationInfo: AssociationInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA
        ) {
            return
        }
        publishAssociationPresence(
            associationInfo = associationInfo,
            isPresent = true,
            sourceEvent = "ASSOCIATION_APPEARED",
        )
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onDeviceDisappeared(associationInfo: AssociationInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA
        ) {
            return
        }
        publishAssociationPresence(
            associationInfo = associationInfo,
            isPresent = false,
            sourceEvent = "ASSOCIATION_DISAPPEARED",
        )
    }

    override fun onDevicePresenceEvent(event: DevicePresenceEvent) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return

        val isPresent = when (event.event) {
            DevicePresenceEvent.EVENT_BLE_APPEARED,
            DevicePresenceEvent.EVENT_BT_CONNECTED,
            DevicePresenceEvent.EVENT_SELF_MANAGED_APPEARED,
            DevicePresenceEvent.EVENT_SELF_MANAGED_NEARBY,
            -> true

            DevicePresenceEvent.EVENT_BLE_DISAPPEARED,
            DevicePresenceEvent.EVENT_BT_DISCONNECTED,
            DevicePresenceEvent.EVENT_SELF_MANAGED_DISAPPEARED,
            DevicePresenceEvent.EVENT_SELF_MANAGED_NOT_NEARBY,
            DevicePresenceEvent.EVENT_ASSOCIATION_REMOVED,
            -> false

            else -> return
        }

        val associationId = event.associationId.takeIf {
            it != DevicePresenceEvent.NO_ASSOCIATION
        }
        val rawMac = associationId?.let(::resolveMacForAssociationId)
        val update = CompanionPresenceUpdate(
            deviceId = rawMac?.let(MacRedactor::stableDeviceId),
            maskedMac = MacRedactor.maskAddress(rawMac),
            associationId = associationId,
            isPresent = isPresent,
            sourceEvent = presenceEventName(event.event),
            timestampEpochMs = System.currentTimeMillis(),
        )
        emitPresenceUpdate(update)
    }

    private fun publishAddressPresence(
        address: String,
        isPresent: Boolean,
        sourceEvent: String,
    ) {
        val update = CompanionPresenceUpdate(
            deviceId = MacRedactor.stableDeviceId(address),
            maskedMac = MacRedactor.maskAddress(address),
            associationId = null,
            isPresent = isPresent,
            sourceEvent = sourceEvent,
            timestampEpochMs = System.currentTimeMillis(),
        )
        emitPresenceUpdate(update)
    }

    private fun publishAssociationPresence(
        associationInfo: AssociationInfo,
        isPresent: Boolean,
        sourceEvent: String,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val rawMac = associationInfo.deviceMacAddress?.toString()
        val update = CompanionPresenceUpdate(
            deviceId = rawMac?.let(MacRedactor::stableDeviceId),
            maskedMac = MacRedactor.maskAddress(rawMac),
            associationId = associationInfo.id,
            isPresent = isPresent,
            sourceEvent = sourceEvent,
            timestampEpochMs = System.currentTimeMillis(),
        )
        emitPresenceUpdate(update)
    }

    private fun resolveMacForAssociationId(associationId: Int): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return runCatching {
            val manager = getSystemService(CompanionDeviceManager::class.java) ?: return null
            manager.myAssociations
                .firstOrNull { it.id == associationId }
                ?.deviceMacAddress
                ?.toString()
        }.getOrNull()
    }

    private fun presenceEventName(eventCode: Int): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            when (eventCode) {
                DevicePresenceEvent.EVENT_BLE_APPEARED -> "EVENT_BLE_APPEARED"
                DevicePresenceEvent.EVENT_BLE_DISAPPEARED -> "EVENT_BLE_DISAPPEARED"
                DevicePresenceEvent.EVENT_BT_CONNECTED -> "EVENT_BT_CONNECTED"
                DevicePresenceEvent.EVENT_BT_DISCONNECTED -> "EVENT_BT_DISCONNECTED"
                DevicePresenceEvent.EVENT_SELF_MANAGED_APPEARED -> "EVENT_SELF_MANAGED_APPEARED"
                DevicePresenceEvent.EVENT_SELF_MANAGED_DISAPPEARED -> "EVENT_SELF_MANAGED_DISAPPEARED"
                DevicePresenceEvent.EVENT_SELF_MANAGED_NEARBY -> "EVENT_SELF_MANAGED_NEARBY"
                DevicePresenceEvent.EVENT_SELF_MANAGED_NOT_NEARBY -> "EVENT_SELF_MANAGED_NOT_NEARBY"
                DevicePresenceEvent.EVENT_ASSOCIATION_REMOVED -> "EVENT_ASSOCIATION_REMOVED"
                else -> "EVENT_$eventCode"
            }
        } else {
            "EVENT_$eventCode"
        }

    companion object {
        private val _presenceEvents = MutableSharedFlow<CompanionPresenceUpdate>(
            extraBufferCapacity = 32,
        )
        val presenceEvents: SharedFlow<CompanionPresenceUpdate> = _presenceEvents.asSharedFlow()

        private val _activeAssociations =
            MutableStateFlow<Map<String, CompanionPresenceUpdate>>(emptyMap())
        val activeAssociations: StateFlow<Map<String, CompanionPresenceUpdate>> =
            _activeAssociations.asStateFlow()

        internal fun emitPresenceUpdate(update: CompanionPresenceUpdate) {
            _presenceEvents.tryEmit(update)
            val key = update.deviceId
                ?: update.associationId?.let { "assoc_$it" }
                ?: return
            val updatedMap = _activeAssociations.value.toMutableMap()
            if (update.isPresent) {
                updatedMap[key] = update
            } else {
                updatedMap.remove(key)
            }
            _activeAssociations.value = updatedMap.toMap()
        }
    }
}
