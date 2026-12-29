package io.github.aotlover9baseeth.synergy.system

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.aotlover9baseeth.synergy.MainActivity
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceKind
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.data.AppSettingsState
import io.github.aotlover9baseeth.synergy.designsystem.illustrations.DeviceIllustrationKind
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyTheme
import io.github.aotlover9baseeth.synergy.ui.screens.ConnectPopupCard

/**
 * Pure connection-edge detector deciding which newly connected [ManagedDevice] should trigger a
 * Connect Pop-up after initial baseline hydration (§7.8 #5).
 */
class ConnectPopupEdgeDetector {
    private var initialized = false
    private var previouslyConnectedIds: Set<String> = emptySet()

    /**
     * Evaluates a device snapshot emission and returns the first newly connected device, if any.
     * Initial hydration seeds known connected IDs without firing a spurious pop-up on cold start.
     */
    fun onDevicesUpdated(devices: List<ManagedDevice>): ManagedDevice? {
        val connectedDevices = devices.filter { it.isConnected }
        val connectedIds = connectedDevices.mapTo(mutableSetOf()) { it.id }

        if (!initialized) {
            initialized = true
            previouslyConnectedIds = connectedIds
            return null
        }

        val newlyConnected = connectedDevices.firstOrNull { it.id !in previouslyConnectedIds }
        previouslyConnectedIds = connectedIds
        return newlyConnected
    }
}

/**
 * Manages the Connect Pop-up card using `WindowManager` `TYPE_APPLICATION_OVERLAY` when
 * `SYSTEM_ALERT_WINDOW` is granted, falling back to a heads-up notification otherwise (§7.8 #5).
 */
class ConnectPopupOverlayManager(
    context: Context,
    private val notificationHelper: SynergyNotificationHelper,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager: WindowManager? =
        appContext.getSystemService(WindowManager::class.java)

    private var activeView: ComposeView? = null
    private var activeLifecycleOwner: OverlayLifecycleOwner? = null
    private var activeDismissRunnable: Runnable? = null

    /** Returns `true` when "Display over other apps" overlay permission is granted. */
    fun canDrawOverlay(): Boolean = Settings.canDrawOverlays(appContext)

    /** Displays the Connect Pop-up for [device] with current appearance [settings]. */
    fun showConnectPopup(device: ManagedDevice, settings: AppSettingsState) {
        if (!settings.connectPopupEnabled) return
        if (!canDrawOverlay() || windowManager == null) {
            notificationHelper.postConnectFallbackNotification(device)
            return
        }
        mainHandler.post {
            showOverlayOnMainThread(device, settings)
        }
    }

    /** Dismisses any active overlay window cleanly. */
    fun dismissOverlay() {
        mainHandler.post {
            dismissOverlayOnMainThread()
        }
    }

    private fun showOverlayOnMainThread(device: ManagedDevice, settings: AppSettingsState) {
        dismissOverlayOnMainThread()
        val wm = windowManager ?: return

        val owner = OverlayLifecycleOwner()
        val visibleState = mutableStateOf(true)
        val deviceName = device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth Audio"
        val illustrationKind = mapDeviceKindToIllustration(device.kind)
        val batterySummary = DeviceSummaryFormatter.formatBatterySummary(device)

        val composeView = ComposeView(appContext).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                SynergyTheme(
                    themeMode = settings.themeMode,
                    colorSource = settings.colorSource,
                    reduceMotion = settings.reduceMotion,
                    hapticsEnabled = settings.hapticsEnabled,
                ) {
                    ConnectPopupCard(
                        deviceName = deviceName,
                        kind = illustrationKind,
                        noiseMode = device.noiseMode,
                        batterySummary = batterySummary,
                        visible = visibleState.value,
                        onOpenDevice = {
                            dismissOverlayOnMainThread()
                            val openIntent = Intent(appContext, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                putExtra(SynergyNotificationHelper.EXTRA_DEVICE_ID, device.id)
                            }
                            try {
                                appContext.startActivity(openIntent)
                            } catch (_: RuntimeException) {
                                // Ignore if background activity launch is restricted.
                            }
                        },
                        onDismiss = {
                            visibleState.value = false
                            dismissOverlayOnMainThread()
                        },
                    )
                }
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }

        try {
            owner.handleEvent(Lifecycle.Event.ON_START)
            owner.handleEvent(Lifecycle.Event.ON_RESUME)
            wm.addView(composeView, params)
            activeView = composeView
            activeLifecycleOwner = owner

            val timeoutRunnable = Runnable {
                visibleState.value = false
                dismissOverlayOnMainThread()
            }
            activeDismissRunnable = timeoutRunnable
            mainHandler.postDelayed(timeoutRunnable, OVERLAY_FAILSAFE_TIMEOUT_MS)
        } catch (_: RuntimeException) {
            owner.handleEvent(Lifecycle.Event.ON_PAUSE)
            owner.handleEvent(Lifecycle.Event.ON_STOP)
            owner.handleEvent(Lifecycle.Event.ON_DESTROY)
            notificationHelper.postConnectFallbackNotification(device)
        }
    }

    private fun dismissOverlayOnMainThread() {
        activeDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        activeDismissRunnable = null

        val owner = activeLifecycleOwner
        activeLifecycleOwner = null
        owner?.handleEvent(Lifecycle.Event.ON_PAUSE)
        owner?.handleEvent(Lifecycle.Event.ON_STOP)
        owner?.handleEvent(Lifecycle.Event.ON_DESTROY)

        val view = activeView
        activeView = null
        if (view != null) {
            try {
                windowManager?.removeViewImmediate(view)
            } catch (_: RuntimeException) {
                // View already detached from window manager.
            }
        }
    }

    private fun mapDeviceKindToIllustration(kind: DeviceKind): DeviceIllustrationKind =
        when (kind) {
            DeviceKind.EARBUDS -> DeviceIllustrationKind.EARBUDS
            DeviceKind.HEADPHONES -> DeviceIllustrationKind.HEADPHONES
            DeviceKind.SPEAKER -> DeviceIllustrationKind.SPEAKER
            DeviceKind.NECKBAND -> DeviceIllustrationKind.NECKBAND
            DeviceKind.CAR -> DeviceIllustrationKind.CAR
            DeviceKind.HEARING_AID -> DeviceIllustrationKind.HEARING_AID
            DeviceKind.OTHER -> DeviceIllustrationKind.OTHER
        }

    private class OverlayLifecycleOwner : SavedStateRegistryOwner {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateController = SavedStateRegistryController.create(this)

        init {
            savedStateController.performRestore(null)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        }

        override val lifecycle: Lifecycle
            get() = lifecycleRegistry

        override val savedStateRegistry: SavedStateRegistry
            get() = savedStateController.savedStateRegistry

        fun handleEvent(event: Lifecycle.Event) {
            lifecycleRegistry.handleLifecycleEvent(event)
        }
    }

    private companion object {
        const val OVERLAY_FAILSAFE_TIMEOUT_MS = 6_500L
    }
}
