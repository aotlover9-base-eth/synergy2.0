package io.github.aotlover9baseeth.synergy.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.glance.Button
import androidx.glance.ButtonDefaults
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import io.github.aotlover9baseeth.synergy.MainActivity
import io.github.aotlover9baseeth.synergy.SynergyApplication
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergySpacing
import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.system.DeviceSummaryFormatter

/**
 * Resizable Material 3 dynamic-color home screen widget displaying the active Bluetooth audio
 * device battery summary, noise control state, quick ANC/Normal/Transparency toggles, and a
 * clear disconnected state (§7.8 #2).
 */
class SynergyGlanceWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val device = SynergyApplication.containerFrom(context).repository.activeDevice.value
        provideContent {
            GlanceTheme {
                SynergyWidgetContent(context = context, device = device)
            }
        }
    }

    companion object {
        val PARAM_DEVICE_ID: ActionParameters.Key<String> = ActionParameters.Key("device_id")
        val PARAM_NOISE_MODE: ActionParameters.Key<String> = ActionParameters.Key("noise_mode")
    }
}

/**
 * Glance [ActionCallback] handling widget clicks on ANC / Normal / Transparency buttons.
 */
class SetWidgetNoiseModeAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val deviceId = parameters[SynergyGlanceWidget.PARAM_DEVICE_ID] ?: return
        val modeName = parameters[SynergyGlanceWidget.PARAM_NOISE_MODE] ?: return
        val mode = try {
            NoiseMode.valueOf(modeName)
        } catch (_: IllegalArgumentException) {
            return
        }

        val repo = SynergyApplication.containerFrom(context).repository
        repo.setNoiseMode(deviceId, mode)
        SynergyGlanceWidget().updateAll(context)
    }
}

@Composable
private fun SynergyWidgetContent(
    context: Context,
    device: ManagedDevice?,
) {
    val openAppIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(SynergySpacing.lg)
            .clickable(actionStartActivity(openAppIntent))
            .padding(SynergySpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (device == null || !device.isConnected) {
            Text(
                text = "Synergy",
                style = TextStyle(
                    color = GlanceTheme.colors.primary,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(modifier = GlanceModifier.height(SynergySpacing.xs))
            Text(
                text = "Disconnected · No active Bluetooth audio",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                ),
            )
        } else {
            val deviceName = device.name?.takeIf { it.isNotBlank() } ?: "Connected device"
            val batteryText = DeviceSummaryFormatter.formatBatterySummary(device)
            val supportsNoise = Capability.NOISE_CONTROL in device.capabilities

            Text(
                text = deviceName,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.height(SynergySpacing.xxs))
            Text(
                text = if (supportsNoise) {
                    "$batteryText · ${DeviceSummaryFormatter.formatNoiseMode(device.noiseMode)}"
                } else {
                    batteryText
                },
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                ),
                maxLines = 2,
            )

            if (supportsNoise) {
                Spacer(modifier = GlanceModifier.height(SynergySpacing.sm))
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WidgetNoiseModeButton(
                        label = "ANC",
                        mode = NoiseMode.NOISE_CANCELLING,
                        selected = device.noiseMode == NoiseMode.NOISE_CANCELLING,
                        deviceId = device.id,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                    Spacer(modifier = GlanceModifier.width(SynergySpacing.xs))
                    WidgetNoiseModeButton(
                        label = "Normal",
                        mode = NoiseMode.OFF,
                        selected = device.noiseMode == NoiseMode.OFF,
                        deviceId = device.id,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                    Spacer(modifier = GlanceModifier.width(SynergySpacing.xs))
                    WidgetNoiseModeButton(
                        label = "Ambient",
                        mode = NoiseMode.TRANSPARENCY,
                        selected = device.noiseMode == NoiseMode.TRANSPARENCY,
                        deviceId = device.id,
                        modifier = GlanceModifier.defaultWeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetNoiseModeButton(
    label: String,
    mode: NoiseMode,
    selected: Boolean,
    deviceId: String,
    modifier: GlanceModifier = GlanceModifier,
) {
    val colors = if (selected) {
        ButtonDefaults.buttonColors(
            backgroundColor = GlanceTheme.colors.primary,
            contentColor = GlanceTheme.colors.onPrimary,
        )
    } else {
        ButtonDefaults.buttonColors(
            backgroundColor = GlanceTheme.colors.secondaryContainer,
            contentColor = GlanceTheme.colors.onSecondaryContainer,
        )
    }

    Button(
        text = label,
        onClick = actionRunCallback<SetWidgetNoiseModeAction>(
            actionParametersOf(
                SynergyGlanceWidget.PARAM_DEVICE_ID to deviceId,
                SynergyGlanceWidget.PARAM_NOISE_MODE to mode.name,
            ),
        ),
        colors = colors,
        maxLines = 1,
        modifier = modifier,
    )
}
