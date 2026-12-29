package io.github.aotlover9baseeth.synergy.system

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import io.github.aotlover9baseeth.synergy.bluetooth.AndroidBluetoothInventory
import io.github.aotlover9baseeth.synergy.bluetooth.SynergyCompanionService
import io.github.aotlover9baseeth.synergy.data.HybridDeviceRepository
import io.github.aotlover9baseeth.synergy.data.SynergyPreferencesStore
import io.github.aotlover9baseeth.synergy.service.SynergyConnectionService
import io.github.aotlover9baseeth.synergy.tile.SynergyQuickSettingsTileService
import io.github.aotlover9baseeth.synergy.widget.SynergyGlanceWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * App-scoped coordinator bridging reactive [HybridDeviceRepository] and [SynergyPreferencesStore]
 * state to M4 system entry points:
 * - [SynergyCompanionService] presence wakes -> inventory refresh
 * - [SynergyConnectionService] ongoing foreground service lifecycle
 * - [ConnectPopupOverlayManager] + heads-up fallback notifications on newly connected devices
 * - [SynergyQuickSettingsTileService] & [SynergyGlanceWidget] live refreshes
 */
class BackgroundExtrasCoordinator(
    context: Context,
    private val inventory: AndroidBluetoothInventory,
    private val repository: HybridDeviceRepository,
    private val preferencesStore: SynergyPreferencesStore,
    private val connectPopupManager: ConnectPopupOverlayManager,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val appContext = context.applicationContext
    private val connectEdgeDetector = ConnectPopupEdgeDetector()
    private val widget = SynergyGlanceWidget()

    private var jobs = mutableListOf<Job>()
    private var started = false
    private var isForegroundServiceRequested = false

    /** Starts observing presence events, device state transitions, and system surface updates. */
    fun start() {
        if (started) return
        started = true

        jobs += scope.launch {
            SynergyCompanionService.presenceEvents.collect {
                inventory.refresh()
            }
        }

        jobs += scope.launch {
            combine(
                repository.managedDevices,
                preferencesStore.state,
            ) { devices, settings ->
                devices to settings
            }.collect { (devices, settings) ->
                val newlyConnected = connectEdgeDetector.onDevicesUpdated(devices)
                if (newlyConnected != null && settings.connectPopupEnabled) {
                    connectPopupManager.showConnectPopup(newlyConnected, settings)
                }

                val supported = SynergyConnectionService.resolveSupportedConnectedDevice(devices)
                val shouldRunForeground = settings.ongoingNotificationEnabled && supported != null
                if (shouldRunForeground && !isForegroundServiceRequested) {
                    isForegroundServiceRequested = true
                    try {
                        ContextCompat.startForegroundService(
                            appContext,
                            SynergyConnectionService.createSyncIntent(appContext),
                        )
                    } catch (_: RuntimeException) {
                        isForegroundServiceRequested = false
                    }
                } else if (!shouldRunForeground && isForegroundServiceRequested) {
                    isForegroundServiceRequested = false
                }
            }
        }

        jobs += scope.launch {
            repository.activeDevice.collect {
                try {
                    TileService.requestListeningState(
                        appContext,
                        ComponentName(appContext, SynergyQuickSettingsTileService::class.java),
                    )
                } catch (_: RuntimeException) {
                    // System QS tile listener unavailable in current environment.
                }
                try {
                    widget.updateAll(appContext)
                } catch (_: RuntimeException) {
                    // AppWidgetManager unavailable or no widgets placed.
                }
            }
        }
    }

    /** Stops background observation jobs. */
    fun stop() {
        started = false
        jobs.forEach { it.cancel() }
        jobs.clear()
        connectPopupManager.dismissOverlay()
    }
}
