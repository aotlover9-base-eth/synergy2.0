package io.github.aotlover9baseeth.synergy.system

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.aotlover9baseeth.synergy.MainActivity
import io.github.aotlover9baseeth.synergy.R
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.service.SynergyConnectionService

/**
 * Pure Kotlin helper for cycling noise control modes on supported [ManagedDevice] instances.
 */
object NoiseModeCycleHelper {

    /**
     * Returns the next [NoiseMode] when cycling from [device]'s current mode, or `null` if
     * [Capability.NOISE_CONTROL] is unsupported or the device is disconnected.
     */
    fun nextMode(device: ManagedDevice?): NoiseMode? {
        if (device == null || !device.isConnected) return null
        if (Capability.NOISE_CONTROL !in device.capabilities) return null
        return when (device.noiseMode) {
            NoiseMode.OFF -> NoiseMode.NOISE_CANCELLING
            NoiseMode.NOISE_CANCELLING -> NoiseMode.TRANSPARENCY
            NoiseMode.TRANSPARENCY -> NoiseMode.OFF
            NoiseMode.ADAPTIVE -> NoiseMode.OFF
            null -> NoiseMode.NOISE_CANCELLING
        }
    }
}

/**
 * Formats honest battery and noise-mode summaries for ongoing notifications, QS tiles, and widgets.
 */
object DeviceSummaryFormatter {

    /** Formats a compact battery summary string without guessing missing readings. */
    fun formatBatterySummary(device: ManagedDevice): String {
        val battery = device.battery
        if (!battery.hasAnyReading) {
            return "Battery not available"
        }
        val parts = buildList {
            battery.leftPercent?.let { pct ->
                val charging = if (battery.isChargingLeft == true) "+" else ""
                add("L $pct%$charging")
            }
            battery.rightPercent?.let { pct ->
                val charging = if (battery.isChargingRight == true) "+" else ""
                add("R $pct%$charging")
            }
            battery.casePercent?.let { pct ->
                val charging = if (battery.isChargingCase == true) "+" else ""
                add("Case $pct%$charging")
            }
            if (isEmpty()) {
                battery.singlePercent?.let { pct ->
                    val suffix = if (battery.isChargingSingle == true) " (Charging)" else ""
                    add("$pct%$suffix")
                }
            }
        }
        return if (parts.isEmpty()) "Battery not available" else parts.joinToString(" · ")
    }

    /** Formats a human-readable label for [mode]. */
    fun formatNoiseMode(mode: NoiseMode?): String = when (mode) {
        NoiseMode.OFF -> "Normal"
        NoiseMode.NOISE_CANCELLING -> "Noise cancelling"
        NoiseMode.TRANSPARENCY -> "Transparency"
        NoiseMode.ADAPTIVE -> "Adaptive"
        null -> "Not available"
    }
}

/**
 * Builds and dispatches Synergy notification channels, ongoing connected-device controls,
 * and heads-up fallback connect alerts when overlay permission is absent.
 */
class SynergyNotificationHelper(
    private val context: Context,
) {
    private val appContext = context.applicationContext

    /** Registers notification channels idempotently. */
    fun ensureChannels() {
        val manager = appContext.getSystemService(NotificationManager::class.java) ?: return
        val ongoingChannel = NotificationChannel(
            CHANNEL_CONNECTION_ID,
            appContext.getString(R.string.channel_connection_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = appContext.getString(R.string.channel_connection_description)
            setShowBadge(false)
        }
        val popupChannel = NotificationChannel(
            CHANNEL_CONNECT_POPUP_ID,
            appContext.getString(R.string.channel_popup_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = appContext.getString(R.string.channel_popup_description)
        }
        manager.createNotificationChannel(ongoingChannel)
        manager.createNotificationChannel(popupChannel)
    }

    /** Returns `true` when notification posting is allowed on the current Android API level. */
    fun hasPostNotificationsPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED

    /** Builds the ongoing connected-device notification with ANC/Normal/Transparency quick actions. */
    fun buildOngoingNotification(device: ManagedDevice): Notification {
        ensureChannels()
        val deviceName = device.name?.takeIf { it.isNotBlank() } ?: "Connected audio device"
        val batterySummary = DeviceSummaryFormatter.formatBatterySummary(device)
        val contentText = if (Capability.NOISE_CONTROL in device.capabilities) {
            "$batterySummary · ${DeviceSummaryFormatter.formatNoiseMode(device.noiseMode)}"
        } else {
            batterySummary
        }

        val openAppIntent = createOpenDevicePendingIntent(device.id, REQUEST_OPEN_ONGOING)
        val builder = NotificationCompat.Builder(appContext, CHANNEL_CONNECTION_ID)
            .setSmallIcon(R.drawable.ic_synergy_tile)
            .setContentTitle(deviceName)
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent)

        if (Capability.NOISE_CONTROL in device.capabilities) {
            builder.addAction(
                R.drawable.ic_synergy_tile,
                "ANC",
                createModeActionIntent(device.id, NoiseMode.NOISE_CANCELLING, REQUEST_ACTION_ANC),
            )
            builder.addAction(
                R.drawable.ic_synergy_tile,
                "Normal",
                createModeActionIntent(device.id, NoiseMode.OFF, REQUEST_ACTION_OFF),
            )
            builder.addAction(
                R.drawable.ic_synergy_tile,
                "Transparency",
                createModeActionIntent(device.id, NoiseMode.TRANSPARENCY, REQUEST_ACTION_TRANSPARENCY),
            )
        }

        return builder.build()
    }

    /**
     * Posts or refreshes the ongoing notification if permission is granted.
     */
    @SuppressLint("MissingPermission")
    fun notifyOngoing(device: ManagedDevice) {
        if (!hasPostNotificationsPermission()) return
        val notification = buildOngoingNotification(device)
        try {
            NotificationManagerCompat.from(appContext)
                .notify(ONGOING_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently; ignore cleanly.
        }
    }

    /** Cancels the ongoing device notification. */
    fun cancelOngoing() {
        NotificationManagerCompat.from(appContext).cancel(ONGOING_NOTIFICATION_ID)
    }

    /**
     * Posts the heads-up fallback notification when a newly connected device triggers a connect
     * alert without `SYSTEM_ALERT_WINDOW` permission.
     */
    @SuppressLint("MissingPermission")
    fun postConnectFallbackNotification(device: ManagedDevice) {
        if (!hasPostNotificationsPermission()) return
        ensureChannels()
        val deviceName = device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth audio connected"
        val summary = buildString {
            append(DeviceSummaryFormatter.formatBatterySummary(device))
            if (Capability.NOISE_CONTROL in device.capabilities) {
                append(" · ")
                append(DeviceSummaryFormatter.formatNoiseMode(device.noiseMode))
            }
        }
        val notification = NotificationCompat.Builder(appContext, CHANNEL_CONNECT_POPUP_ID)
            .setSmallIcon(R.drawable.ic_synergy_tile)
            .setContentTitle(deviceName)
            .setContentText(summary)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setAutoCancel(true)
            .setTimeoutAfter(CONNECT_ALERT_TIMEOUT_MS)
            .setContentIntent(createOpenDevicePendingIntent(device.id, REQUEST_OPEN_POPUP))
            .build()

        try {
            NotificationManagerCompat.from(appContext)
                .notify(CONNECT_POPUP_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Notification permission revoked concurrently; ignore cleanly.
        }
    }

    private fun createOpenDevicePendingIntent(deviceId: String, requestCode: Int): PendingIntent {
        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_DEVICE_ID, deviceId)
        }
        return PendingIntent.getActivity(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createModeActionIntent(
        deviceId: String,
        mode: NoiseMode,
        requestCode: Int,
    ): PendingIntent {
        val intent = SynergyConnectionService.createSetNoiseModeIntent(
            context = appContext,
            deviceId = deviceId,
            mode = mode,
        )
        return PendingIntent.getService(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_CONNECTION_ID: String = "synergy_connection_status"
        const val CHANNEL_CONNECT_POPUP_ID: String = "synergy_connect_popup"
        const val ONGOING_NOTIFICATION_ID: Int = 4101
        const val CONNECT_POPUP_NOTIFICATION_ID: Int = 4102
        const val EXTRA_DEVICE_ID: String = "io.github.aotlover9baseeth.synergy.extra.DEVICE_ID"

        private const val CONNECT_ALERT_TIMEOUT_MS: Long = 6_000L
        private const val REQUEST_OPEN_ONGOING: Int = 100
        private const val REQUEST_OPEN_POPUP: Int = 101
        private const val REQUEST_ACTION_ANC: Int = 201
        private const val REQUEST_ACTION_OFF: Int = 202
        private const val REQUEST_ACTION_TRANSPARENCY: Int = 203
    }
}
