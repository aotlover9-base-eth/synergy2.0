package io.github.aotlover9baseeth.synergy.ui.screens

import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import io.github.aotlover9baseeth.synergy.data.AppSettingsState
import io.github.aotlover9baseeth.synergy.designsystem.icons.SynergyIcons
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyColorSource
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyMotion
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyTheme
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyThemeMode
import io.github.aotlover9baseeth.synergy.ui.state.SettingsUiState

/**
 * Application Settings screen organized into grouped tonal cards for Appearance, Experience,
 * Extras (including OEM battery optimization guide and Connect Pop-up preview), Testing,
 * Credits & Licenses, and the long-press Diagnostics entry on the Version row.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onBack: () -> Unit,
    onSelectThemeMode: (SynergyThemeMode) -> Unit,
    onSelectColorSource: (SynergyColorSource) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onToggleReduceMotion: (Boolean) -> Unit,
    onToggleConnectPopup: (Boolean) -> Unit,
    onToggleOngoingNotification: (Boolean) -> Unit,
    onToggleAutoApplyEq: (Boolean) -> Unit,
    onToggleDemoMode: (Boolean) -> Unit,
    onPreviewConnectPopup: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = SynergyTheme.hapticsEnabled

    val appVersionName = remember(context) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                ).versionName
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }
        }.getOrNull() ?: "Not available"
    }

    var showBatteryHelpSheet by remember { mutableStateOf(false) }
    var showCreditsSheet by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.defaultMinSize(
                            minWidth = SynergyTheme.spacing.minTouchTarget,
                            minHeight = SynergyTheme.spacing.minTouchTarget,
                        ),
                    ) {
                        Icon(
                            painter = painterResource(SynergyIcons.Back),
                            contentDescription = "Back",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                horizontal = SynergyTheme.spacing.screenMargin,
                vertical = SynergyTheme.spacing.md,
            ),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
        ) {
            item(key = "appearance") {
                SettingsGroupCard(title = "Appearance") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                    ) {
                        Text(
                            text = "Theme",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                        ) {
                            ThemeModeOptionChip(
                                label = "System",
                                selected = uiState.settings.themeMode == SynergyThemeMode.SYSTEM,
                                onClick = { onSelectThemeMode(SynergyThemeMode.SYSTEM) },
                            )
                            ThemeModeOptionChip(
                                label = "Light",
                                selected = uiState.settings.themeMode == SynergyThemeMode.LIGHT,
                                onClick = { onSelectThemeMode(SynergyThemeMode.LIGHT) },
                            )
                            ThemeModeOptionChip(
                                label = "Dark",
                                selected = uiState.settings.themeMode == SynergyThemeMode.DARK,
                                onClick = { onSelectThemeMode(SynergyThemeMode.DARK) },
                            )
                            ThemeModeOptionChip(
                                label = "AMOLED",
                                selected = uiState.settings.themeMode == SynergyThemeMode.AMOLED,
                                onClick = { onSelectThemeMode(SynergyThemeMode.AMOLED) },
                            )
                        }
                    }

                    SettingsGroupDivider()

                    Column(
                        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                    ) {
                        Text(
                            text = "Color source",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                        ) {
                            ThemeModeOptionChip(
                                label = "Dynamic",
                                selected = uiState.settings.colorSource == SynergyColorSource.DYNAMIC,
                                onClick = { onSelectColorSource(SynergyColorSource.DYNAMIC) },
                            )
                            ThemeModeOptionChip(
                                label = "Synergy",
                                selected = uiState.settings.colorSource == SynergyColorSource.SYNERGY_PALETTE,
                                onClick = { onSelectColorSource(SynergyColorSource.SYNERGY_PALETTE) },
                            )
                        }
                        Text(
                            text = "Dynamic adapts to your system wallpaper on Android 12+.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item(key = "experience") {
                SettingsGroupCard(title = "Experience") {
                    SettingsSwitchRow(
                        title = "Haptic feedback",
                        subtitle = "Tactile ticks on noise mode, strength, and EQ controls",
                        checked = uiState.settings.hapticsEnabled,
                        onCheckedChange = onToggleHaptics,
                    )
                    SettingsGroupDivider()
                    SettingsSwitchRow(
                        title = "Reduce motion",
                        subtitle = "Collapse spring bounces, radar sweeps, and liquid waves",
                        checked = uiState.settings.reduceMotion,
                        onCheckedChange = onToggleReduceMotion,
                    )
                }
            }

            item(key = "extras") {
                SettingsGroupCard(title = "Extras") {
                    SettingsSwitchRow(
                        title = "Connect pop-up",
                        subtitle = "Show an animated bottom card when a supported device connects",
                        checked = uiState.settings.connectPopupEnabled,
                        onCheckedChange = onToggleConnectPopup,
                    )
                    SettingsGroupDivider()
                    SettingsSwitchRow(
                        title = "Ongoing notification",
                        subtitle = "Keep quick noise mode actions in the notification shade",
                        checked = uiState.settings.ongoingNotificationEnabled,
                        onCheckedChange = onToggleOngoingNotification,
                    )
                    SettingsGroupDivider()
                    SettingsSwitchRow(
                        title = "Auto-apply EQ",
                        subtitle = "Restore each device's saved equalizer profile on connect",
                        checked = uiState.settings.autoApplyEq,
                        onCheckedChange = onToggleAutoApplyEq,
                    )
                    SettingsGroupDivider()
                    FilledTonalButton(
                        onClick = onPreviewConnectPopup,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                    ) {
                        Icon(
                            painter = painterResource(SynergyIcons.Earbuds),
                            contentDescription = null,
                            modifier = Modifier.size(SynergyTheme.spacing.screenMargin),
                        )
                        Spacer(modifier = Modifier.size(SynergyTheme.spacing.xs))
                        Text(
                            text = "Preview Connect Pop-up",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    SettingsGroupDivider()
                    SettingsNavigationRow(
                        title = "Battery optimization help",
                        subtitle = "Keep pop-ups and controls reliable on Samsung, Xiaomi, Oppo, OnePlus, realme, and vivo",
                        iconRes = SynergyIcons.Bolt,
                        onClick = { showBatteryHelpSheet = true },
                    )
                }
            }

            item(key = "testing") {
                SettingsGroupCard(title = "Testing") {
                    SettingsSwitchRow(
                        title = "Demo mode",
                        subtitle = "Simulate devices, battery rings, and protocol responses offline",
                        checked = uiState.settings.demoModeEnabled,
                        onCheckedChange = onToggleDemoMode,
                    )
                }
            }

            item(key = "about") {
                SettingsGroupCard(title = "About") {
                    SettingsNavigationRow(
                        title = "Credits & Licenses",
                        subtitle = "Open-source protocol references, fonts, and unofficial disclaimer",
                        iconRes = SynergyIcons.Info,
                        onClick = { showCreditsSheet = true },
                    )
                    SettingsGroupDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget)
                            .clip(RoundedCornerShape(SynergyTheme.radii.sm))
                            .combinedClickable(
                                onClick = {},
                                onLongClick = {
                                    if (hapticsEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                    onOpenDiagnostics()
                                },
                                onLongClickLabel = "Open diagnostics",
                            )
                            .padding(vertical = SynergyTheme.spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
                        ) {
                            Text(
                                text = "Version",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Long-press for diagnostics",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = appVersionName,
                            style = SynergyTheme.textStyles.monoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (showBatteryHelpSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showBatteryHelpSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(
                topStart = SynergyTheme.radii.cardXl,
                topEnd = SynergyTheme.radii.cardXl,
            ),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            OemBatteryHelpSheetContent()
        }
    }

    if (showCreditsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCreditsSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(
                topStart = SynergyTheme.radii.cardXl,
                topEnd = SynergyTheme.radii.cardXl,
            ),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            CreditsAndLicensesSheetContent()
        }
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = SynergyTheme.spacing.xs),
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(SynergyTheme.radii.cardXl),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(SynergyTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
                content = content,
            )
        }
    }
}

@Composable
private fun SettingsGroupDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}

@Composable
private fun ThemeModeOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val hapticsEnabled = SynergyTheme.hapticsEnabled
    val haptic = LocalHapticFeedback.current
    val cornerRadius by animateDpAsState(
        targetValue = if (selected) {
            SynergyTheme.radii.segmentSelected
        } else {
            SynergyTheme.radii.pillAnimated
        },
        animationSpec = SynergyMotion.spatialFast(),
        label = "settingsOptionCorner",
    )
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = SynergyMotion.effectsFast(),
        label = "settingsOptionBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = SynergyMotion.effectsFast(),
        label = "settingsOptionFg",
    )

    Surface(
        onClick = {
            if (hapticsEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onClick()
        },
        shape = RoundedCornerShape(cornerRadius.coerceAtLeast(SynergyTheme.radii.zero)),
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier
            .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget)
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            },
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = SynergyTheme.spacing.md,
                vertical = SynergyTheme.spacing.xs,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
        ) {
            if (selected) {
                Icon(
                    painter = painterResource(SynergyIcons.Check),
                    contentDescription = null,
                    modifier = Modifier.size(SynergyTheme.spacing.md),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget)
            .clip(RoundedCornerShape(SynergyTheme.radii.sm))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = SynergyTheme.spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}

@Composable
private fun SettingsNavigationRow(
    title: String,
    subtitle: String,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget)
            .clip(RoundedCornerShape(SynergyTheme.radii.sm))
            .clickable(onClick = onClick)
            .padding(vertical = SynergyTheme.spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
    ) {
        Surface(
            modifier = Modifier.size(SynergyTheme.spacing.minTouchTarget),
            shape = RoundedCornerShape(SynergyTheme.radii.segmentSelected),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.primary,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(SynergyTheme.spacing.lg),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            painter = painterResource(SynergyIcons.ChevronRight),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun OemBatteryHelpSheetContent() {
    val guidance = remember {
        listOf(
            "Samsung" to "Settings -> Apps -> Synergy -> Battery -> Unrestricted. Ensure Synergy is excluded from Sleeping and Deep sleeping apps.",
            "Xiaomi (MIUI / HyperOS)" to "Settings -> Apps -> Manage apps -> Synergy -> Battery saver -> No restrictions. Enable Autostart if you use Connect Pop-up.",
            "Oppo (ColorOS)" to "Settings -> Battery -> App battery management -> Synergy -> Allow foreground & background activity, and enable Auto-launch.",
            "OnePlus (OxygenOS)" to "Settings -> Battery -> Battery optimization -> Synergy -> Don't optimize, and allow background activity.",
            "realme (realme UI)" to "Settings -> App management -> Synergy -> Battery usage -> Allow background activity and Auto-launch.",
            "vivo (Funtouch / OriginOS)" to "Settings -> Battery -> Background power consumption management -> Synergy -> High background power usage.",
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(
                horizontal = SynergyTheme.spacing.screenMargin,
                vertical = SynergyTheme.spacing.sm,
            ),
        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
    ) {
        Text(
            text = "Background & battery optimization",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Some Android devices restrict background Bluetooth listeners or overlays after reboot. Follow the steps for your device:",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        guidance.forEach { (oem, steps) ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(SynergyTheme.spacing.md),
                    verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
                ) {
                    Text(
                        text = oem,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = steps,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(SynergyTheme.spacing.md))
    }
}

@Composable
private fun CreditsAndLicensesSheetContent() {
    val credits = remember {
        listOf(
            "GalaxyBudsClient (GPL-3.0)" to "Samsung Galaxy Buds protocol structure, telemetry parsing, and control references.",
            "Gadgetbridge (AGPL-3.0)" to "Open Bluetooth accessory architecture and multi-vendor protocol research.",
            "redmi-buds-bar (AGPL-3.0)" to "Xiaomi / Redmi Buds battery and noise-control protocol insights.",
            "Typography (SIL OFL-1.1)" to "Plus Jakarta Sans, DM Sans, and Red Hat Mono bundled locally offline.",
            "Synergy (AGPL-3.0-or-later)" to "Zero internet permission, zero analytics, and zero cloud telemetry.",
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(
                horizontal = SynergyTheme.spacing.screenMargin,
                vertical = SynergyTheme.spacing.sm,
            ),
        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
    ) {
        Text(
            text = "Credits & Licenses",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        credits.forEach { (title, summary) ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(SynergyTheme.spacing.md),
                    verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(SynergyTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
            ) {
                Text(
                    text = "Unofficial project disclaimer",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Synergy is an independent, unofficial open-source project and is not affiliated with, endorsed by, or sponsored by Samsung, Xiaomi, Redmi, Google, Apple, Sony, or any other hardware manufacturer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.height(SynergyTheme.spacing.md))
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "200% Font", fontScale = 2.0f, showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.DARK,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        SettingsScreen(
            uiState = SettingsUiState(
                settings = AppSettingsState(),
            ),
            onBack = {},
            onSelectThemeMode = {},
            onSelectColorSource = {},
            onToggleHaptics = {},
            onToggleReduceMotion = {},
            onToggleConnectPopup = {},
            onToggleOngoingNotification = {},
            onToggleAutoApplyEq = {},
            onToggleDemoMode = {},
            onPreviewConnectPopup = {},
            onOpenDiagnostics = {},
        )
    }
}
