package io.github.aotlover9baseeth.synergy.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import io.github.aotlover9baseeth.synergy.SynergyApplication
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.system.SynergyNotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Foreground service maintaining connected-device presence and rendering the ongoing notification
 * with quick ANC / Normal / Transparency controls while supported hardware is connected (§7.8 #3).
 *
 * Automatically stops itself when no supported device remains connected or when the ongoing
 * notification preference is turned off (zero wakelocks, zero polling loops).
 */
class SynergyConnectionService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notificationHelper: SynergyNotificationHelper
    private var stateObserverJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        notificationHelper = SynergyNotificationHelper(this)
        notificationHelper.ensureChannels()
        startObservingActiveState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SET_NOISE_MODE -> {
                val deviceId = intent.getStringExtra(EXTRA_DEVICE_ID)
                val modeName = intent.getStringExtra(EXTRA_NOISE_MODE)
                val mode = modeName?.let { runCatching { NoiseMode.valueOf(it) }.getOrNull() }
                if (!deviceId.isNullOrBlank() && mode != null) {
                    val container = SynergyApplication.containerFrom(this)
                    serviceScope.launch {
                        container.repository.setNoiseMode(deviceId, mode)
                    }
                }
            }

            ACTION_STOP -> {
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
        }

        val container = SynergyApplication.containerFrom(this)
        val settings = container.preferencesStore.state.value
        val targetDevice = resolveSupportedConnectedDevice(container.repository.managedDevices.value)
        if (!settings.ongoingNotificationEnabled || targetDevice == null) {
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        promoteToForeground(targetDevice)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stateObserverJob?.cancel()
        stateObserverJob = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startObservingActiveState() {
        if (stateObserverJob != null) return
        val container = SynergyApplication.containerFrom(this)
        stateObserverJob = serviceScope.launch {
            combine(
                container.repository.managedDevices,
                container.preferencesStore.state,
            ) { devices, settings ->
                devices to settings
            }.collect { (devices, settings) ->
                val targetDevice = resolveSupportedConnectedDevice(devices)
                if (!settings.ongoingNotificationEnabled || targetDevice == null) {
                    stopForegroundAndSelf()
                } else {
                    promoteToForeground(targetDevice)
                }
            }
        }
    }

    private fun promoteToForeground(device: ManagedDevice) {
        val notification = notificationHelper.buildOngoingNotification(device)
        try {
            ServiceCompat.startForeground(
                this,
                SynergyNotificationHelper.ONGOING_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
        } catch (_: SecurityException) {
            stopSelf()
        } catch (_: RuntimeException) {
            stopSelf()
        }
    }

    private fun stopForegroundAndSelf() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        notificationHelper.cancelOngoing()
        stopSelf()
    }

    companion object {
        const val ACTION_SYNC: String = "io.github.aotlover9baseeth.synergy.action.SYNC_SERVICE"
        const val ACTION_SET_NOISE_MODE: String =
            "io.github.aotlover9baseeth.synergy.action.SET_NOISE_MODE"
        const val ACTION_STOP: String = "io.github.aotlover9baseeth.synergy.action.STOP_SERVICE"
        const val EXTRA_DEVICE_ID: String = "extra_device_id"
        const val EXTRA_NOISE_MODE: String = "extra_noise_mode"

        /**
         * Selects the connected device eligible for the ongoing control notification
         * (only while a supported device with noise control or vendor control is connected).
         */
        fun resolveSupportedConnectedDevice(devices: List<ManagedDevice>): ManagedDevice? =
            devices.firstOrNull { device ->
                device.isConnected && Capability.NOISE_CONTROL in device.capabilities
            }

        /** Builds an [Intent] that starts/updates [SynergyConnectionService]. */
        fun createSyncIntent(context: Context): Intent =
            Intent(context, SynergyConnectionService::class.java).apply {
                action = ACTION_SYNC
            }

        /** Builds a service [Intent] that switches noise control mode on [deviceId]. */
        fun createSetNoiseModeIntent(
            context: Context,
            deviceId: String,
            mode: NoiseMode,
        ): Intent = Intent(context, SynergyConnectionService::class.java).apply {
            action = ACTION_SET_NOISE_MODE
            putExtra(EXTRA_DEVICE_ID, deviceId)
            putExtra(EXTRA_NOISE_MODE, mode.name)
        }
    }
}
