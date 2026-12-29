package io.github.aotlover9baseeth.synergy.system

import io.github.aotlover9baseeth.synergy.audio.EqBuiltInPresets
import io.github.aotlover9baseeth.synergy.audio.EqPreset
import io.github.aotlover9baseeth.synergy.audio.PhoneEqEngine
import io.github.aotlover9baseeth.synergy.audio.PhoneEqParameters
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.data.AppSettingsState
import io.github.aotlover9baseeth.synergy.protocol.Capability
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Snapshot input consumed by [AutoEqCoordinator] so per-device EQ auto-application can be
 * tested deterministically on JVM as well as in production.
 */
data class AutoEqPreferencesInput(
    val autoApplyEq: Boolean,
    val customPresets: List<EqPreset>,
    val perDevicePresetIds: Map<String, String>,
)

/**
 * Automatically applies saved per-device phone EQ profiles when a Bluetooth audio device connects
 * and `autoApplyEq` is enabled (§7.8 #4).
 */
class AutoEqCoordinator(
    private val managedDevicesFlow: Flow<List<ManagedDevice>>,
    private val preferencesFlow: Flow<AutoEqPreferencesInput>,
    private val phoneEqEngine: PhoneEqEngine,
    private val onDiagnosticNote: (deviceId: String, message: String) -> Unit = { _, _ -> },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private var collectorJob: Job? = null
    private var previouslyConnectedIds: Set<String> = emptySet()
    private var previouslyAutoApplyEnabled: Boolean = false

    /** Starts observing connected devices and preference changes idempotently. */
    fun start() {
        if (collectorJob != null) return
        collectorJob = scope.launch {
            combine(managedDevicesFlow, preferencesFlow) { devices, prefs ->
                devices to prefs
            }.collect { (devices, prefs) ->
                handleSnapshot(devices, prefs)
            }
        }
    }

    /** Stops observing without closing [phoneEqEngine]. */
    fun stop() {
        collectorJob?.cancel()
        collectorJob = null
    }

    internal fun handleSnapshot(
        devices: List<ManagedDevice>,
        prefs: AutoEqPreferencesInput,
    ) {
        val connectedDevices = devices.filter { it.isConnected }
        val connectedIds = connectedDevices.mapTo(mutableSetOf()) { it.id }

        if (!prefs.autoApplyEq) {
            previouslyConnectedIds = connectedIds
            previouslyAutoApplyEnabled = false
            return
        }

        val newlyAutoEnabled = !previouslyAutoApplyEnabled
        val targetDevices = if (newlyAutoEnabled) {
            connectedDevices
        } else {
            connectedDevices.filter { it.id !in previouslyConnectedIds }
        }

        for (device in targetDevices) {
            val savedPresetId = prefs.perDevicePresetIds[device.id] ?: continue
            val preset = (EqBuiltInPresets.all + prefs.customPresets)
                .firstOrNull { it.id == savedPresetId }
                ?: continue

            val preamp = EqBuiltInPresets.computeAutoHeadroomDb(preset.gainsDb)
            phoneEqEngine.updateParameters(
                PhoneEqParameters(
                    gainsDb = preset.gainsDb,
                    preampDb = preamp,
                    bypassed = false,
                ),
            )

            val hasDeviceEq = Capability.DEVICE_EQ_PRESETS in device.capabilities ||
                Capability.DEVICE_EQ_CUSTOM in device.capabilities
            if (hasDeviceEq) {
                onDiagnosticNote(
                    device.id,
                    "Auto-applied phone EQ preset '${preset.name}'. Note: device also supports onboard EQ.",
                )
            } else {
                onDiagnosticNote(
                    device.id,
                    "Auto-applied phone EQ preset '${preset.name}'.",
                )
            }
        }

        previouslyConnectedIds = connectedIds
        previouslyAutoApplyEnabled = true
    }

    companion object {
        /** Projects [AppSettingsState], custom presets, and per-device IDs into [AutoEqPreferencesInput]. */
        fun projectInput(
            settings: AppSettingsState,
            customPresets: List<EqPreset>,
            perDevicePresetIds: Map<String, String>,
        ): AutoEqPreferencesInput = AutoEqPreferencesInput(
            autoApplyEq = settings.autoApplyEq,
            customPresets = customPresets,
            perDevicePresetIds = perDevicePresetIds,
        )
    }
}
