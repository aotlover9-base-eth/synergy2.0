package io.github.aotlover9baseeth.synergy.bluetooth

import android.Manifest
import android.bluetooth.le.ScanFilter
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.ObservingDevicePresenceRequest
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicBoolean
import java.util.regex.Pattern
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Outcome of launching a [CompanionDeviceManager] association request.
 */
sealed interface PairingLaunchResult {
    /** System pairing chooser is ready to launch via [intentSender]. */
    data class PendingUserConsent(val intentSender: IntentSender) : PairingLaunchResult

    /** Association completed immediately without an additional chooser step. */
    data class Associated(
        val associationId: Int?,
        val deviceId: String?,
        val maskedMac: String,
    ) : PairingLaunchResult

    /** Companion association failed or was rejected. */
    data class Failed(val reason: String) : PairingLaunchResult

    /** [CompanionDeviceManager] is unavailable on this device. */
    data object Unsupported : PairingLaunchResult
}

/**
 * Manages [CompanionDeviceManager] pairing requests and device presence observation
 * across Android 12–17 (API 31–37) using public SDK APIs only.
 */
class CompanionPairingManager(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val companionDeviceManager: CompanionDeviceManager? =
        if (appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)) {
            appContext.getSystemService(CompanionDeviceManager::class.java)
        } else {
            null
        }

    /** `true` when [CompanionDeviceManager] is supported and available on this device. */
    val isSupported: Boolean
        get() = companionDeviceManager != null

    /** Returns `true` when [Manifest.permission.REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE] is granted. */
    fun hasObservePresencePermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE,
        ) == PackageManager.PERMISSION_GRANTED

    /**
     * Builds an [AssociationRequest] with optional [audioOnly] Classic/BLE filtering
     * and optional [namePattern] filtering.
     */
    fun buildAssociationRequest(
        namePattern: Pattern? = null,
        audioOnly: Boolean = true,
        singleDevice: Boolean = false,
    ): AssociationRequest {
        val builder = AssociationRequest.Builder()
            .setSingleDevice(singleDevice)

        if (audioOnly) {
            for (uuid in AUDIO_CLASSIC_FILTER_UUIDS) {
                val filterBuilder = BluetoothDeviceFilter.Builder()
                    .addServiceUuid(ParcelUuid.fromString(uuid), null)
                if (namePattern != null) {
                    filterBuilder.setNamePattern(namePattern)
                }
                builder.addDeviceFilter(filterBuilder.build())
            }

            for (uuid in AUDIO_LE_FILTER_UUIDS) {
                val scanFilter = ScanFilter.Builder()
                    .setServiceUuid(ParcelUuid.fromString(uuid))
                    .build()
                val leFilterBuilder = BluetoothLeDeviceFilter.Builder()
                    .setScanFilter(scanFilter)
                if (namePattern != null) {
                    leFilterBuilder.setNamePattern(namePattern)
                }
                builder.addDeviceFilter(leFilterBuilder.build())
            }
        } else {
            val classicFilter = BluetoothDeviceFilter.Builder().apply {
                if (namePattern != null) setNamePattern(namePattern)
            }.build()
            val leFilter = BluetoothLeDeviceFilter.Builder().apply {
                if (namePattern != null) setNamePattern(namePattern)
            }.build()
            builder.addDeviceFilter(classicFilter)
            builder.addDeviceFilter(leFilter)
        }

        return builder.build()
    }

    /**
     * Requests a companion device association and suspends until the system produces an
     * [IntentSender] for user consent, completes association, or reports failure.
     */
    suspend fun requestAssociation(
        namePattern: Pattern? = null,
        audioOnly: Boolean = true,
        singleDevice: Boolean = false,
    ): PairingLaunchResult {
        val manager = companionDeviceManager ?: return PairingLaunchResult.Unsupported
        val request = buildAssociationRequest(
            namePattern = namePattern,
            audioOnly = audioOnly,
            singleDevice = singleDevice,
        )

        return suspendCancellableCoroutine { continuation ->
            val resumed = AtomicBoolean(false)

            fun complete(result: PairingLaunchResult) {
                if (resumed.compareAndSet(false, true) && continuation.isActive) {
                    continuation.resume(result)
                }
            }

            val callback = object : CompanionDeviceManager.Callback() {
                override fun onAssociationPending(intentSender: IntentSender) {
                    complete(PairingLaunchResult.PendingUserConsent(intentSender))
                }

                override fun onAssociationCreated(associationInfo: AssociationInfo) {
                    val rawMac = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        associationInfo.deviceMacAddress?.toString()
                    } else {
                        null
                    }
                    val associationId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        associationInfo.id
                    } else {
                        null
                    }
                    complete(
                        PairingLaunchResult.Associated(
                            associationId = associationId,
                            deviceId = rawMac?.let(MacRedactor::stableDeviceId),
                            maskedMac = MacRedactor.maskAddress(rawMac),
                        ),
                    )
                }

                @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
                override fun onDeviceFound(intentSender: IntentSender) {
                    complete(PairingLaunchResult.PendingUserConsent(intentSender))
                }

                override fun onFailure(errorCode: Int, error: CharSequence?) {
                    val message = MacRedactor.redactLogs(
                        error?.toString()?.takeIf { it.isNotBlank() }
                            ?: "Companion association failed (code=$errorCode).",
                    )
                    complete(PairingLaunchResult.Failed(message))
                }

                override fun onFailure(error: CharSequence?) {
                    val message = MacRedactor.redactLogs(
                        error?.toString()?.takeIf { it.isNotBlank() }
                            ?: "Companion association failed.",
                    )
                    complete(PairingLaunchResult.Failed(message))
                }
            }

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    manager.associate(request, appContext.mainExecutor, callback)
                } else {
                    manager.associate(request, callback, Handler(Looper.getMainLooper()))
                }
            } catch (se: SecurityException) {
                complete(
                    PairingLaunchResult.Failed(
                        MacRedactor.redactLogs("Missing companion permission: ${se.message}"),
                    ),
                )
            } catch (re: RuntimeException) {
                complete(
                    PairingLaunchResult.Failed(
                        MacRedactor.redactLogs("Companion association error: ${re.message}"),
                    ),
                )
            }
        }
    }

    /**
     * Starts observing companion device presence for the associated MAC [address].
     * Returns `true` if observation was registered successfully.
     */
    fun startObservingPresence(address: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        if (!hasObservePresencePermission()) return false
        val manager = companionDeviceManager ?: return false

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                val association = findAssociationByAddress(manager, address) ?: return false
                val request = ObservingDevicePresenceRequest.Builder()
                    .setAssociationId(association.id)
                    .build()
                manager.startObservingDevicePresence(request)
                true
            } else {
                @Suppress("DEPRECATION")
                manager.startObservingDevicePresence(address)
                true
            }
        } catch (_: SecurityException) {
            false
        } catch (_: RuntimeException) {
            false
        }
    }

    /**
     * Stops observing companion device presence for the associated MAC [address].
     * Returns `true` if observation was stopped successfully.
     */
    fun stopObservingPresence(address: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        if (!hasObservePresencePermission()) return false
        val manager = companionDeviceManager ?: return false

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                val association = findAssociationByAddress(manager, address) ?: return false
                val request = ObservingDevicePresenceRequest.Builder()
                    .setAssociationId(association.id)
                    .build()
                manager.stopObservingDevicePresence(request)
                true
            } else {
                @Suppress("DEPRECATION")
                manager.stopObservingDevicePresence(address)
                true
            }
        } catch (_: SecurityException) {
            false
        } catch (_: RuntimeException) {
            false
        }
    }

    /**
     * Returns redacted stable device IDs for all currently associated companion devices.
     */
    fun getAssociatedDeviceIds(): Set<String> {
        val manager = companionDeviceManager ?: return emptySet()
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                manager.myAssociations
                    .mapNotNull { it.deviceMacAddress?.toString() }
                    .map(MacRedactor::stableDeviceId)
                    .toSet()
            } else {
                @Suppress("DEPRECATION")
                manager.associations
                    .map(MacRedactor::stableDeviceId)
                    .toSet()
            }
        } catch (_: RuntimeException) {
            emptySet()
        }
    }

    /**
     * Removes any companion association matching [address].
     */
    fun disassociate(address: String): Boolean {
        val manager = companionDeviceManager ?: return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val association = findAssociationByAddress(manager, address) ?: return false
                manager.disassociate(association.id)
                true
            } else {
                @Suppress("DEPRECATION")
                manager.disassociate(address)
                true
            }
        } catch (_: RuntimeException) {
            false
        }
    }

    private fun findAssociationByAddress(
        manager: CompanionDeviceManager,
        address: String,
    ): AssociationInfo? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val normalizedTarget = address.trim()
        return manager.myAssociations.firstOrNull { info ->
            info.deviceMacAddress?.toString()?.equals(normalizedTarget, ignoreCase = true) == true
        }
    }

    companion object {
        private val AUDIO_CLASSIC_FILTER_UUIDS = listOf(
            UuidDirectory.A2DP_SINK_UUID,
            UuidDirectory.HFP_UUID,
            UuidDirectory.HSP_UUID,
            UuidDirectory.ASHA_UUID,
        )

        private val AUDIO_LE_FILTER_UUIDS = listOf(
            UuidDirectory.LE_AUDIO_ASCS_UUID,
            UuidDirectory.LE_AUDIO_TMAP_UUID,
            UuidDirectory.ASHA_UUID,
            UuidDirectory.XIAOMI_FD2D_UUID,
            UuidDirectory.XIAOMI_MIWEAR_UUID,
        )
    }
}
