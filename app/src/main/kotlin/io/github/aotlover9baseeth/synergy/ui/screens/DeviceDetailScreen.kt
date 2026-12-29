package io.github.aotlover9baseeth.synergy.ui.screens

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import io.github.aotlover9baseeth.synergy.audio.EqBuiltInPresets
import io.github.aotlover9baseeth.synergy.bluetooth.BatteryStatus
import io.github.aotlover9baseeth.synergy.bluetooth.BluetoothTransportType
import io.github.aotlover9baseeth.synergy.bluetooth.ConnectionProfile
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceKind
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.designsystem.components.BatteryRing
import io.github.aotlover9baseeth.synergy.designsystem.components.EmptyState
import io.github.aotlover9baseeth.synergy.designsystem.components.EqCurveEditor
import io.github.aotlover9baseeth.synergy.designsystem.components.InfoTile
import io.github.aotlover9baseeth.synergy.designsystem.components.NoiseModeSwitch
import io.github.aotlover9baseeth.synergy.designsystem.components.StrengthSelector
import io.github.aotlover9baseeth.synergy.designsystem.components.SupportBadge
import io.github.aotlover9baseeth.synergy.designsystem.icons.SynergyIcons
import io.github.aotlover9baseeth.synergy.designsystem.illustrations.DeviceIllustration
import io.github.aotlover9baseeth.synergy.designsystem.illustrations.DeviceIllustrationKind
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyColorSource
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyMotion
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyTheme
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyThemeMode
import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import io.github.aotlover9baseeth.synergy.ui.state.DeviceDetailUiState

private const val DISABLED_CONTROL_ALPHA = 0.52f

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DeviceDetailScreen(
    uiState: DeviceDetailUiState,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onBack: () -> Unit,
    onSelectNoiseMode: (NoiseMode) -> Unit,
    onSelectStrength: (Int) -> Unit,
    onToggleTouchLock: (Boolean) -> Unit,
    onToggleWearDetection: (Boolean) -> Unit,
    onRequestFindDevice: () -> Unit,
    onConfirmFindDevice: () -> Unit,
    onStopFindDevice: () -> Unit,
    onDismissFindDialog: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onRenameAlias: (String?) -> Unit,
    onOverrideKind: (DeviceKind) -> Unit,
    onToggleInfoExpanded: () -> Unit,
    onToggleMoreDetails: () -> Unit,
    onToggleRevealMac: () -> Unit,
    onCopyRedactedReport: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
    onRetryControlConnection: () -> Unit = {},
) {
    val device = uiState.device
    if (device == null) {
        MissingDeviceScaffold(
            onBack = onBack,
            modifier = modifier,
        )
        return
    }

    var showRenameDialog by rememberSaveable(device.id) { mutableStateOf(false) }
    var aliasDraft by rememberSaveable(device.id) { mutableStateOf(uiState.localAlias) }
    var showKindSheet by rememberSaveable(device.id) { mutableStateOf(false) }
    var showWhySheet by rememberSaveable(device.id) { mutableStateOf(false) }
    var isInfoExpanded by rememberSaveable(device.id) { mutableStateOf(false) }

    val displayName = device.name?.takeIf { it.isNotBlank() } ?: "Unnamed device"
    val effectiveMode = uiState.pendingNoiseMode ?: device.noiseMode
    val supportsNoiseControl = Capability.NOISE_CONTROL in device.capabilities

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            DeviceDetailTopBar(
                deviceId = device.id,
                title = displayName,
                supportStatus = device.supportStatus,
                isConnected = device.isConnected,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                onBack = onBack,
                onEditAlias = {
                    aliasDraft = uiState.localAlias.ifBlank { device.name.orEmpty() }
                    showRenameDialog = true
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = SynergyTheme.spacing.screenMargin,
                    vertical = SynergyTheme.spacing.sm,
                )
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
        ) {
            if (!supportsNoiseControl) {
                val showRetry = shouldShowRetryConnection(device, uiState.errorMessage)
                AnimatedVisibility(visible = uiState.errorMessage != null) {
                    ErrorBanner(
                        message = uiState.errorMessage.orEmpty(),
                        onDismiss = onDismissError,
                        onRetryConnection = if (showRetry) onRetryControlConnection else null,
                    )
                }
            }

            HeroIllustrationCard(
                device = device,
                activeNoiseMode = effectiveMode,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
            )

            BatterySection(device = device)

            NoiseControlSection(
                device = device,
                pendingNoiseMode = uiState.pendingNoiseMode,
                errorMessage = uiState.errorMessage,
                onSelectNoiseMode = onSelectNoiseMode,
                onSelectStrength = onSelectStrength,
                onDismissError = onDismissError,
                onRetryControlConnection = onRetryControlConnection,
                onOpenWhySheet = { showWhySheet = true },
            )

            SoundCard(
                device = device,
                onOpenEqualizer = onOpenEqualizer,
            )

            ExtrasSection(
                device = device,
                isFindingDevice = uiState.isFindingDevice,
                onRequestFindDevice = onRequestFindDevice,
                onStopFindDevice = onStopFindDevice,
                onToggleTouchLock = onToggleTouchLock,
                onToggleWearDetection = onToggleWearDetection,
            )

            DeviceInfoSection(
                device = device,
                originalName = uiState.originalName,
                isExpanded = isInfoExpanded,
                isMoreDetailsExpanded = uiState.isMoreDetailsExpanded,
                isMacRevealed = uiState.isMacRevealed,
                maskedMacAddress = uiState.maskedMacAddress,
                onToggleExpanded = {
                    isInfoExpanded = !isInfoExpanded
                    onToggleInfoExpanded()
                },
                onOpenKindOverride = { showKindSheet = true },
                onToggleMoreDetails = onToggleMoreDetails,
                onToggleRevealMac = onToggleRevealMac,
                onCopyRedactedReport = onCopyRedactedReport,
            )

            Spacer(modifier = Modifier.height(SynergyTheme.spacing.md))
        }
    }

    if (showRenameDialog) {
        RenameAliasDialog(
            aliasDraft = aliasDraft,
            originalName = uiState.originalName ?: device.name,
            hasCustomAlias = uiState.localAlias.isNotBlank(),
            onDraftChange = { aliasDraft = it },
            onSave = {
                val cleaned = aliasDraft.trim().takeIf { it.isNotEmpty() }
                onRenameAlias(cleaned)
                showRenameDialog = false
            },
            onReset = {
                onRenameAlias(null)
                showRenameDialog = false
            },
            onDismiss = { showRenameDialog = false },
        )
    }

    if (uiState.showFindDeviceSafetyConfirmation) {
        FindDeviceSafetyDialog(
            deviceName = displayName,
            onConfirm = onConfirmFindDevice,
            onDismiss = onDismissFindDialog,
        )
    }

    if (uiState.isFindingDevice) {
        ActiveRingingSheet(
            deviceName = displayName,
            onStopRinging = onStopFindDevice,
        )
    }

    if (showKindSheet) {
        KindOverrideSheet(
            selectedKind = device.kind,
            onSelectKind = { kind ->
                onOverrideKind(kind)
                showKindSheet = false
            },
            onDismiss = { showKindSheet = false },
        )
    }

    if (showWhySheet) {
        NoiseControlWhySheet(
            supportStatus = device.supportStatus,
            deviceName = displayName,
            onDismiss = { showWhySheet = false },
        )
    }
}

@Composable
private fun MissingDeviceScaffold(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier
                        .statusBarsPadding()
                        .fillMaxWidth()
                        .padding(
                            horizontal = SynergyTheme.spacing.xs,
                            vertical = SynergyTheme.spacing.xs,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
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
                    Text(
                        text = "Device details",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(SynergyTheme.spacing.screenMargin),
            contentAlignment = Alignment.Center,
        ) {
            EmptyState(
                title = "Device not available",
                body = "This device could not be found in your current inventory.",
                iconRes = SynergyIcons.BluetoothDisabled,
                actionLabel = "Go back",
                onAction = onBack,
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun DeviceDetailTopBar(
    deviceId: String,
    title: String,
    supportStatus: SupportStatus,
    isConnected: Boolean,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onBack: () -> Unit,
    onEditAlias: () -> Unit,
) {
    val sharedBoundsSpec = SynergyMotion.spatialDefault<Rect>()
    val sharedBoundsTransform = remember(sharedBoundsSpec) {
        BoundsTransform { _, _ -> sharedBoundsSpec }
    }

    Surface(color = MaterialTheme.colorScheme.background) {
        Row(
            modifier = Modifier
                .statusBarsPadding()
                .fillMaxWidth()
                .padding(
                    horizontal = SynergyTheme.spacing.xs,
                    vertical = SynergyTheme.spacing.xs,
                ),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
        ) {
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
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = SynergyTheme.spacing.xxs),
                verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
            ) {
                with(sharedTransitionScope) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.sharedBounds(
                            sharedContentState = rememberSharedContentState(key = "device_title_$deviceId"),
                            animatedVisibilityScope = animatedVisibilityScope,
                            boundsTransform = sharedBoundsTransform,
                        ),
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
                ) {
                    SupportBadge(
                        status = supportStatus,
                        label = supportStatusLabel(supportStatus),
                    )
                    ConnectionStatusPill(isConnected = isConnected)
                }
            }

            IconButton(
                onClick = onEditAlias,
                modifier = Modifier.defaultMinSize(
                    minWidth = SynergyTheme.spacing.minTouchTarget,
                    minHeight = SynergyTheme.spacing.minTouchTarget,
                ),
            ) {
                Icon(
                    painter = painterResource(SynergyIcons.Edit),
                    contentDescription = "Rename device",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ConnectionStatusPill(isConnected: Boolean) {
    val containerColor = if (isConnected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (isConnected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val iconRes = if (isConnected) {
        SynergyIcons.BluetoothConnected
    } else {
        SynergyIcons.BluetoothDisabled
    }

    Surface(
        shape = RoundedCornerShape(SynergyTheme.radii.pill),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = SynergyTheme.spacing.sm,
                vertical = SynergyTheme.spacing.xxs,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(SynergyTheme.spacing.md),
            )
            Text(
                text = if (isConnected) "Connected" else "Not connected",
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun HeroIllustrationCard(
    device: ManagedDevice,
    activeNoiseMode: NoiseMode?,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val auraColorTarget = if (device.isConnected) {
        semanticAccentForMode(activeNoiseMode)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val glowColorState = animateColorAsState(
        targetValue = auraColorTarget,
        animationSpec = SynergyMotion.effectsDefault(),
        label = "detail_hero_glow",
    )
    val glowBrushCache = remember { DetailGlowBrushCache() }
    val sharedBoundsSpec = SynergyMotion.spatialDefault<Rect>()
    val sharedBoundsTransform = remember(sharedBoundsSpec) {
        BoundsTransform { _, _ -> sharedBoundsSpec }
    }

    with(sharedTransitionScope) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .sharedBounds(
                    sharedContentState = rememberSharedContentState(key = "device_card_${device.id}"),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = sharedBoundsTransform,
                ),
            shape = RoundedCornerShape(SynergyTheme.radii.cardXl),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        drawRect(
                            brush = glowBrushCache.getOrCreate(
                                color = glowColorState.value,
                                radius = size.maxDimension * 0.65f,
                            ),
                        )
                    }
                    .padding(SynergyTheme.spacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
            ) {
                DeviceIllustration(
                    kind = device.kind.toIllustrationKind(),
                    noiseMode = activeNoiseMode,
                    isConnected = device.isConnected,
                    modifier = Modifier
                        .size(SynergyTheme.spacing.xl * 5)
                        .sharedElement(
                            sharedContentState = rememberSharedContentState(key = "device_art_${device.id}"),
                            animatedVisibilityScope = animatedVisibilityScope,
                            boundsTransform = sharedBoundsTransform,
                        ),
                )

                Text(
                    text = when {
                        !device.isConnected -> "Disconnected · Connect via system Bluetooth to sync live controls"
                        activeNoiseMode != null -> "${noiseModeLabel(activeNoiseMode)} active"
                        else -> deviceKindLabel(device.kind)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private class DetailGlowBrushCache {
    private var lastColor: Color = Color.Unspecified
    private var lastRadius: Float = -1f
    private var cachedBrush: Brush? = null

    fun getOrCreate(color: Color, radius: Float): Brush {
        val safeRadius = radius.coerceAtLeast(1f)
        val existing = cachedBrush
        if (existing != null && lastColor == color && lastRadius == safeRadius) {
            return existing
        }
        val created = Brush.radialGradient(
            colors = listOf(
                color.copy(alpha = 0.16f),
                color.copy(alpha = 0.03f),
                Color.Transparent,
            ),
            radius = safeRadius,
        )
        lastColor = color
        lastRadius = safeRadius
        cachedBrush = created
        return created
    }
}

@Composable
private fun BatterySection(device: ManagedDevice) {
    val supportsLeftRight = Capability.BATTERY_LEFT_RIGHT in device.capabilities
    val supportsSingle = Capability.BATTERY_SINGLE in device.capabilities
    val supportsCase = Capability.BATTERY_CASE in device.capabilities ||
        device.battery.casePercent != null
    val batteryAccent = if (device.isConnected) {
        semanticAccentForMode(device.noiseMode)
    } else {
        MaterialTheme.colorScheme.primary
    }

    if (!supportsLeftRight && !supportsSingle) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(SynergyTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
            ) {
                Text(
                    text = "Battery",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                InfoTile(
                    label = "Battery level",
                    value = "Not available",
                    iconRes = SynergyIcons.Bolt,
                )
            }
        }
        return
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SynergyTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
        ) {
            Text(
                text = "Battery",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (supportsLeftRight) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
                ) {
                    BatteryTileBox(
                        percent = device.battery.leftPercent,
                        label = "Left",
                        isCharging = device.battery.isChargingLeft == true,
                        accentColor = batteryAccent,
                        modifier = Modifier.weight(1f),
                    )
                    BatteryTileBox(
                        percent = device.battery.rightPercent,
                        label = "Right",
                        isCharging = device.battery.isChargingRight == true,
                        accentColor = batteryAccent,
                        modifier = Modifier.weight(1f),
                    )
                    if (supportsCase) {
                        BatteryTileBox(
                            percent = device.battery.casePercent,
                            label = "Case",
                            isCharging = device.battery.isChargingCase == true,
                            accentColor = SynergyTheme.semanticColors.transparency,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            } else {
                BatteryTileBox(
                    percent = device.battery.singlePercent,
                    label = if (device.battery.isChargingSingle == true) "Battery · Charging" else "Battery",
                    isCharging = device.battery.isChargingSingle == true,
                    accentColor = batteryAccent,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun BatteryTileBox(
    percent: Int?,
    label: String,
    isCharging: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(SynergyTheme.radii.segmentSelected),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        BatteryRing(
            percent = percent,
            label = label,
            isCharging = isCharging,
            accentColor = accentColor,
            modifier = Modifier
                .fillMaxWidth()
                .padding(SynergyTheme.spacing.sm),
        )
    }
}

@Composable
private fun NoiseControlSection(
    device: ManagedDevice,
    pendingNoiseMode: NoiseMode?,
    errorMessage: String?,
    onSelectNoiseMode: (NoiseMode) -> Unit,
    onSelectStrength: (Int) -> Unit,
    onDismissError: () -> Unit,
    onRetryControlConnection: () -> Unit,
    onOpenWhySheet: () -> Unit,
) {
    val supportsNoiseControl = Capability.NOISE_CONTROL in device.capabilities

    if (!supportsNoiseControl) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(SynergyTheme.radii.cardXl),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(SynergyTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Noise control",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        shape = RoundedCornerShape(SynergyTheme.radii.pill),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ) {
                        Text(
                            text = "Unavailable",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(
                                horizontal = SynergyTheme.spacing.sm,
                                vertical = SynergyTheme.spacing.xxs,
                            ),
                        )
                    }
                }

                Text(
                    text = "Synergy can't control noise modes on this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (device.isConnected && device.supportStatus != SupportStatus.PLANNED) {
                        FilledTonalButton(
                            onClick = onRetryControlConnection,
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(
                                minHeight = SynergyTheme.spacing.minTouchTarget,
                            ),
                        ) {
                            Text(
                                text = "Retry connection",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenWhySheet,
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                    ) {
                        Icon(
                            painter = painterResource(SynergyIcons.Info),
                            contentDescription = null,
                            modifier = Modifier.size(SynergyTheme.spacing.md),
                        )
                        Spacer(modifier = Modifier.size(SynergyTheme.spacing.xs))
                        Text(
                            text = "Why?",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
        return
    }

    val activeMode = pendingNoiseMode ?: device.noiseMode
    val supportedModes = remember(device.noiseMode) {
        buildList {
            add(NoiseMode.NOISE_CANCELLING)
            add(NoiseMode.OFF)
            add(NoiseMode.TRANSPARENCY)
            if (device.noiseMode == NoiseMode.ADAPTIVE) {
                add(NoiseMode.ADAPTIVE)
            }
        }
    }

    val strengthUi = resolveStrengthControl(device, activeMode)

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
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Noise control",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = when {
                        pendingNoiseMode != null -> "Updating…"
                        !device.isConnected -> "Not connected"
                        activeMode != null -> noiseModeLabel(activeMode)
                        else -> "Not available"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            NoiseModeSwitch(
                supportedModes = supportedModes,
                selectedMode = device.noiseMode,
                pendingMode = pendingNoiseMode,
                enabled = device.isConnected,
                onSelect = onSelectNoiseMode,
            )

            AnimatedVisibility(visible = strengthUi != null) {
                if (strengthUi != null) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                    ) {
                        Text(
                            text = strengthUi.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        StrengthSelector(
                            options = strengthUi.options,
                            selectedIndex = strengthUi.selectedIndex,
                            enabled = device.isConnected,
                            onSelect = { index ->
                                onSelectStrength(strengthUi.values[index])
                            },
                        )
                    }
                }
            }

            val showRetry = shouldShowRetryConnection(device, errorMessage)
            AnimatedVisibility(visible = errorMessage != null) {
                ErrorBanner(
                    message = errorMessage.orEmpty(),
                    onDismiss = onDismissError,
                    onRetryConnection = if (showRetry) onRetryControlConnection else null,
                )
            }
        }
    }
}

private fun shouldShowRetryConnection(
    device: ManagedDevice,
    errorMessage: String?,
): Boolean {
    val supportsNoiseControl = Capability.NOISE_CONTROL in device.capabilities
    if (device.isConnected && !supportsNoiseControl && device.supportStatus != SupportStatus.PLANNED) {
        return true
    }
    if (errorMessage.isNullOrBlank()) return false
    return errorMessage.contains("control channel", ignoreCase = true) ||
        errorMessage.contains("Wearable", ignoreCase = true) ||
        errorMessage.contains("Xiaomi", ignoreCase = true) ||
        errorMessage.contains("Not connected", ignoreCase = true)
}

@Composable
private fun ErrorBanner(
    message: String,
    onDismiss: () -> Unit,
    onRetryConnection: (() -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(SynergyTheme.radii.sm),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = SynergyTheme.spacing.sm,
                    top = SynergyTheme.spacing.xs,
                    end = SynergyTheme.spacing.xs,
                    bottom = SynergyTheme.spacing.xs,
                ),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
            ) {
                Icon(
                    painter = painterResource(SynergyIcons.Warning),
                    contentDescription = null,
                    modifier = Modifier.size(SynergyTheme.spacing.screenMargin),
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                if (onRetryConnection == null) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                    ) {
                        Text(
                            text = "Dismiss",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }

            if (onRetryConnection != null) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        SynergyTheme.spacing.xs,
                        Alignment.End,
                    ),
                    verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalButton(
                        onClick = onRetryConnection,
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier.defaultMinSize(
                            minHeight = SynergyTheme.spacing.minTouchTarget,
                        ),
                    ) {
                        Text(
                            text = "Retry connection",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(
                            minHeight = SynergyTheme.spacing.minTouchTarget,
                        ),
                    ) {
                        Text(
                            text = "Dismiss",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SoundCard(
    device: ManagedDevice,
    onOpenEqualizer: () -> Unit,
) {
    val supportsDeviceEq = Capability.DEVICE_EQ_PRESETS in device.capabilities ||
        Capability.DEVICE_EQ_CUSTOM in device.capabilities
    val targetSummary = if (supportsDeviceEq) {
        "Device & Phone equalizer"
    } else {
        "Phone equalizer"
    }
    val previewGains = remember { List(EqBuiltInPresets.bandsHz.size) { 0f } }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        onClick = onOpenEqualizer,
        shape = RoundedCornerShape(SynergyTheme.radii.cardXl),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SynergyTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
            ) {
                Surface(
                    modifier = Modifier.size(SynergyTheme.spacing.minTouchTarget),
                    shape = RoundedCornerShape(SynergyTheme.radii.segmentSelected),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(SynergyIcons.Equalizer),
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
                        text = "Sound · Flat",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = targetSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Icon(
                    painter = painterResource(SynergyIcons.ChevronRight),
                    contentDescription = "Open equalizer",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            EqCurveEditor(
                bandsHz = EqBuiltInPresets.bandsHz,
                gainsDb = previewGains,
                interactive = false,
                onBandChange = { _, _ -> },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SynergyTheme.spacing.xl * 5),
            )
        }
    }
}

@Composable
private fun ExtrasSection(
    device: ManagedDevice,
    isFindingDevice: Boolean,
    onRequestFindDevice: () -> Unit,
    onStopFindDevice: () -> Unit,
    onToggleTouchLock: (Boolean) -> Unit,
    onToggleWearDetection: (Boolean) -> Unit,
) {
    val supportsFind = Capability.FIND_DEVICE in device.capabilities
    val supportsTouchLock = Capability.TOUCH_LOCK in device.capabilities
    val supportsWearDetection = Capability.WEAR_DETECTION in device.capabilities

    if (!supportsFind && !supportsTouchLock && !supportsWearDetection) return

    val hapticsEnabled = SynergyTheme.hapticsEnabled
    val haptic = LocalHapticFeedback.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SynergyTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
        ) {
            Text(
                text = "Extras",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (supportsFind) {
                val findLabel = if (device.kind == DeviceKind.EARBUDS) {
                    "Find my earbuds"
                } else {
                    "Find my device"
                }
                val findState = when {
                    isFindingDevice -> "Ringing…"
                    device.isConnected -> "Tap to ring"
                    else -> "Not connected"
                }
                ExtraActionTile(
                    label = findLabel,
                    stateText = findState,
                    iconRes = SynergyIcons.Find,
                    isActive = isFindingDevice,
                    enabled = device.isConnected,
                    onClick = {
                        if (hapticsEnabled) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        if (isFindingDevice) {
                            onStopFindDevice()
                        } else {
                            onRequestFindDevice()
                        }
                    },
                )
                AnimatedVisibility(visible = device.isConnected && isFindingDevice) {
                    Button(
                        onClick = {
                            if (hapticsEnabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            onStopFindDevice()
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                    ) {
                        Icon(
                            painter = painterResource(SynergyIcons.Close),
                            contentDescription = null,
                            modifier = Modifier.size(SynergyTheme.spacing.md),
                        )
                        Spacer(modifier = Modifier.size(SynergyTheme.spacing.xs))
                        Text(
                            text = "Stop ringing",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            if (supportsTouchLock) {
                val touchValue = when (device.touchLocked) {
                    true -> "On"
                    false -> "Off"
                    null -> "Not available"
                }
                ExtraActionTile(
                    label = "Touch lock",
                    stateText = touchValue,
                    iconRes = SynergyIcons.Touch,
                    isActive = device.touchLocked == true,
                    enabled = device.isConnected,
                    onClick = {
                        if (hapticsEnabled) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        onToggleTouchLock(!(device.touchLocked == true))
                    },
                )
            }

            if (supportsWearDetection) {
                val wearValue = when (device.wearDetected) {
                    true -> "On"
                    false -> "Off"
                    null -> "Not available"
                }
                ExtraActionTile(
                    label = "Wear detection",
                    stateText = wearValue,
                    iconRes = SynergyIcons.Wear,
                    isActive = device.wearDetected == true,
                    enabled = device.isConnected,
                    onClick = {
                        if (hapticsEnabled) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        onToggleWearDetection(!(device.wearDetected == true))
                    },
                )
            }
        }
    }
}

@Composable
private fun ExtraActionTile(
    label: String,
    stateText: String,
    @DrawableRes iconRes: Int,
    isActive: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val containerColor = if (isActive && enabled) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (isActive && enabled) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val secondaryColor = if (isActive && enabled) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget)
            .alpha(if (enabled) 1f else DISABLED_CONTROL_ALPHA),
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(SynergyTheme.radii.sm),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = SynergyTheme.spacing.md,
                    vertical = SynergyTheme.spacing.sm,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = if (isActive && enabled) contentColor else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(SynergyTheme.spacing.screenMargin),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stateText,
                style = MaterialTheme.typography.labelLarge,
                color = secondaryColor,
            )
        }
    }
}

@Composable
private fun DeviceInfoSection(
    device: ManagedDevice,
    originalName: String?,
    isExpanded: Boolean,
    isMoreDetailsExpanded: Boolean,
    isMacRevealed: Boolean,
    maskedMacAddress: String,
    onToggleExpanded: () -> Unit,
    onOpenKindOverride: () -> Unit,
    onToggleMoreDetails: () -> Unit,
    onToggleRevealMac: () -> Unit,
    onCopyRedactedReport: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                onClick = onToggleExpanded,
                shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(SynergyTheme.spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
                ) {
                    Icon(
                        painter = painterResource(SynergyIcons.Info),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(SynergyTheme.spacing.screenMargin),
                    )
                    Text(
                        text = "Device info",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        painter = painterResource(
                            if (isExpanded) SynergyIcons.ExpandLess else SynergyIcons.ExpandMore,
                        ),
                        contentDescription = if (isExpanded) "Collapse device info" else "Expand device info",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = SynergyTheme.spacing.md,
                            end = SynergyTheme.spacing.md,
                            bottom = SynergyTheme.spacing.md,
                        ),
                    verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                ) {
                    InfoTile(
                        label = "Kind",
                        value = "${deviceKindLabel(device.kind)} · Change",
                        iconRes = deviceKindIcon(device.kind),
                        onClick = onOpenKindOverride,
                    )
                    InfoTile(
                        label = "Brand & model",
                        value = originalName?.takeIf { it.isNotBlank() }
                            ?: device.name?.takeIf { it.isNotBlank() }
                            ?: "Not available",
                    )
                    InfoTile(
                        label = "Profiles",
                        value = formatProfiles(device.connectionProfile),
                    )
                    InfoTile(
                        label = "Bluetooth type",
                        value = formatTransportType(device.connectionProfile.transportType),
                    )
                    InfoTile(
                        label = "Battery",
                        value = formatBatterySummary(device.battery),
                    )
                    InfoTile(
                        label = "Firmware",
                        value = device.firmwareVersion?.takeIf { it.isNotBlank() } ?: "Not available",
                    )
                    InfoTile(
                        label = "Active codec",
                        value = formatActiveCodec(device.connectionProfile),
                    )

                    Spacer(modifier = Modifier.height(SynergyTheme.spacing.xxs))

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                        onClick = onToggleMoreDetails,
                        shape = RoundedCornerShape(SynergyTheme.radii.sm),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = SynergyTheme.spacing.md,
                                    vertical = SynergyTheme.spacing.sm,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "More details",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Icon(
                                painter = painterResource(
                                    if (isMoreDetailsExpanded) {
                                        SynergyIcons.ExpandLess
                                    } else {
                                        SynergyIcons.ExpandMore
                                    },
                                ),
                                contentDescription = if (isMoreDetailsExpanded) {
                                    "Hide technical details"
                                } else {
                                    "Show technical details"
                                },
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    AnimatedVisibility(visible = isMoreDetailsExpanded) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                        ) {
                            InfoTile(
                                label = "MAC address",
                                value = if (isMacRevealed) {
                                    maskedMacAddress.ifBlank { "Not available" }
                                } else {
                                    "Tap to reveal"
                                },
                                onClick = onToggleRevealMac,
                            )
                            InfoTile(
                                label = "Device class",
                                value = formatDeviceClass(device.kind),
                            )
                            InfoTile(
                                label = "Service UUIDs",
                                value = if (device.serviceUuids.isEmpty()) {
                                    "Not available"
                                } else {
                                    device.serviceUuids.joinToString(separator = ", ")
                                },
                            )
                            InfoTile(
                                label = "Bond state",
                                value = if (device.isConnected) "Bonded · Connected" else "Bonded",
                            )
                            FilledTonalButton(
                                onClick = onCopyRedactedReport,
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                            ) {
                                Icon(
                                    painter = painterResource(SynergyIcons.Copy),
                                    contentDescription = null,
                                    modifier = Modifier.size(SynergyTheme.spacing.md),
                                )
                                Spacer(modifier = Modifier.size(SynergyTheme.spacing.xs))
                                Text(
                                    text = "Copy redacted report",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RenameAliasDialog(
    aliasDraft: String,
    originalName: String?,
    hasCustomAlias: Boolean,
    onDraftChange: (String) -> Unit,
    onSave: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = "Rename device",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm)) {
                Text(
                    text = "Sets a local display name inside Synergy without changing the Bluetooth device name.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = aliasDraft,
                    onValueChange = onDraftChange,
                    singleLine = true,
                    label = { Text("Local name") },
                    placeholder = { Text(originalName ?: "Device name") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onSave,
                shape = CircleShape,
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs)) {
                if (hasCustomAlias) {
                    TextButton(onClick = onReset) {
                        Text("Reset")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )
}

@Composable
private fun FindDeviceSafetyDialog(
    deviceName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Icon(
                painter = painterResource(SynergyIcons.Warning),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
        },
        title = {
            Text(
                text = "Take earbuds out first",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Text(
                text = "$deviceName appears to be worn right now. Playing the locate tone while earbuds are in your ears may be loud enough to cause discomfort.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text("Ring anyway")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActiveRingingSheet(
    deviceName: String,
    onStopRinging: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val reducedMotion = SynergyMotion.isReducedMotion()
    val pulseProgress = if (reducedMotion) {
        0.5f
    } else {
        val transition = rememberInfiniteTransition(label = "find_ring_pulse")
        val progress by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = SynergyMotion.ringPulseSpec(),
            label = "find_ring_progress",
        )
        progress
    }
    val ringColor = MaterialTheme.colorScheme.primary

    ModalBottomSheet(
        onDismissRequest = onStopRinging,
        sheetState = sheetState,
        shape = RoundedCornerShape(
            topStart = SynergyTheme.radii.cardXl,
            topEnd = SynergyTheme.radii.cardXl,
        ),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = SynergyTheme.spacing.lg,
                    vertical = SynergyTheme.spacing.md,
                )
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
        ) {
            Box(
                modifier = Modifier.size(SynergyTheme.spacing.xl * 4),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val maxRadius = size.minDimension * 0.48f
                    val strokeWidth = size.minDimension * 0.03f
                    val phase1 = pulseProgress
                    val phase2 = (pulseProgress + 0.5f) % 1f
                    drawCircle(
                        color = ringColor.copy(alpha = (1f - phase1) * 0.65f),
                        radius = maxRadius * (0.35f + 0.65f * phase1),
                        style = Stroke(width = strokeWidth),
                    )
                    drawCircle(
                        color = ringColor.copy(alpha = (1f - phase2) * 0.45f),
                        radius = maxRadius * (0.35f + 0.65f * phase2),
                        style = Stroke(width = strokeWidth),
                    )
                }
                Surface(
                    modifier = Modifier.size(SynergyTheme.spacing.xl * 2),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(SynergyIcons.Volume),
                            contentDescription = null,
                            modifier = Modifier.size(SynergyTheme.spacing.xl),
                        )
                    }
                }
            }

            Text(
                text = "Ringing $deviceName…",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Playing a locate tone on your device. Tap Stop ringing once you locate it.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Button(
                onClick = onStopRinging,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
            ) {
                Text(
                    text = "Stop ringing",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KindOverrideSheet(
    selectedKind: DeviceKind,
    onSelectKind: (DeviceKind) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(
            topStart = SynergyTheme.radii.cardXl,
            topEnd = SynergyTheme.radii.cardXl,
        ),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = SynergyTheme.spacing.lg,
                    vertical = SynergyTheme.spacing.md,
                )
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
        ) {
            Text(
                text = "Change device type",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Pick the closest form factor for illustrations and labels inside Synergy.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            DeviceKind.entries.forEach { kind ->
                val isSelected = kind == selectedKind
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                    onClick = { onSelectKind(kind) },
                    shape = RoundedCornerShape(SynergyTheme.radii.sm),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = SynergyTheme.spacing.md,
                                vertical = SynergyTheme.spacing.sm,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
                    ) {
                        Icon(
                            painter = painterResource(deviceKindIcon(kind)),
                            contentDescription = null,
                            modifier = Modifier.size(SynergyTheme.spacing.screenMargin),
                        )
                        Text(
                            text = deviceKindLabel(kind),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        if (isSelected) {
                            Icon(
                                painter = painterResource(SynergyIcons.Check),
                                contentDescription = "Selected",
                                modifier = Modifier.size(SynergyTheme.spacing.screenMargin),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoiseControlWhySheet(
    supportStatus: SupportStatus,
    deviceName: String,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(
            topStart = SynergyTheme.radii.cardXl,
            topEnd = SynergyTheme.radii.cardXl,
        ),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = SynergyTheme.spacing.lg,
                    vertical = SynergyTheme.spacing.md,
                )
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
        ) {
            Text(
                text = "Why noise control is unavailable",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Text(
                text = "$deviceName is currently using ${supportStatusLabel(supportStatus)} support. Standard Bluetooth audio profiles carry audio and basic battery metadata, but do not include a universal command for ANC or transparency modes.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            InfoTile(
                label = "Full control (Tier A)",
                value = "Hardware-verified protocol",
                iconRes = SynergyIcons.Check,
            )
            InfoTile(
                label = "Beta (Tier B)",
                value = "Spec-based · Partial testing",
                iconRes = SynergyIcons.Demo,
            )
            InfoTile(
                label = "Basic (Tier C)",
                value = "Standard BT + Phone EQ",
                iconRes = SynergyIcons.Info,
            )

            Spacer(modifier = Modifier.height(SynergyTheme.spacing.xxs))

            Button(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
            ) {
                Text(
                    text = "Got it",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

private data class StrengthControlUi(
    val label: String,
    val options: List<String>,
    val values: List<Int>,
    val selectedIndex: Int,
)

private fun resolveStrengthControl(
    device: ManagedDevice,
    activeMode: NoiseMode?,
): StrengthControlUi? = when (activeMode) {
    NoiseMode.NOISE_CANCELLING -> {
        if (Capability.ANC_STRENGTH in device.capabilities) {
            StrengthControlUi(
                label = "ANC strength",
                options = listOf("Light", "Balanced", "Deep"),
                values = listOf(1, 2, 3),
                selectedIndex = device.ancStrength?.let { (it - 1).coerceIn(0, 2) } ?: -1,
            )
        } else {
            null
        }
    }

    NoiseMode.TRANSPARENCY -> when {
        Capability.TRANSPARENCY_STRENGTH in device.capabilities -> StrengthControlUi(
            label = "Transparency strength",
            options = listOf("Light", "Balanced", "Deep"),
            values = listOf(1, 2, 3),
            selectedIndex = device.transparencyStrength?.let { (it - 1).coerceIn(0, 2) } ?: -1,
        )

        Capability.AMBIENT_VOLUME in device.capabilities -> StrengthControlUi(
            label = "Ambient volume",
            options = listOf("25%", "50%", "75%", "100%"),
            values = listOf(25, 50, 75, 100),
            selectedIndex = device.ambientVolume?.let { ((it / 25) - 1).coerceIn(0, 3) } ?: -1,
        )

        else -> null
    }

    else -> null
}

@Composable
private fun semanticAccentForMode(mode: NoiseMode?): Color {
    val semantic = SynergyTheme.semanticColors
    return when (mode) {
        NoiseMode.NOISE_CANCELLING -> semantic.anc
        NoiseMode.OFF -> semantic.normal
        NoiseMode.TRANSPARENCY -> semantic.transparency
        NoiseMode.ADAPTIVE -> semantic.adaptive
        null -> MaterialTheme.colorScheme.primary
    }
}

private fun supportStatusLabel(status: SupportStatus): String = when (status) {
    SupportStatus.VERIFIED -> "Full control"
    SupportStatus.BETA -> "Beta"
    SupportStatus.PLANNED -> "Basic"
}

private fun noiseModeLabel(mode: NoiseMode): String = when (mode) {
    NoiseMode.NOISE_CANCELLING -> "Noise cancelling"
    NoiseMode.OFF -> "Normal"
    NoiseMode.TRANSPARENCY -> "Transparency"
    NoiseMode.ADAPTIVE -> "Adaptive"
}

private fun DeviceKind.toIllustrationKind(): DeviceIllustrationKind = when (this) {
    DeviceKind.EARBUDS -> DeviceIllustrationKind.EARBUDS
    DeviceKind.HEADPHONES -> DeviceIllustrationKind.HEADPHONES
    DeviceKind.SPEAKER -> DeviceIllustrationKind.SPEAKER
    DeviceKind.NECKBAND -> DeviceIllustrationKind.NECKBAND
    DeviceKind.CAR -> DeviceIllustrationKind.CAR
    DeviceKind.HEARING_AID -> DeviceIllustrationKind.HEARING_AID
    DeviceKind.OTHER -> DeviceIllustrationKind.OTHER
}

private fun deviceKindLabel(kind: DeviceKind): String = when (kind) {
    DeviceKind.EARBUDS -> "Earbuds"
    DeviceKind.HEADPHONES -> "Headphones"
    DeviceKind.SPEAKER -> "Speaker"
    DeviceKind.NECKBAND -> "Neckband"
    DeviceKind.CAR -> "Car audio"
    DeviceKind.HEARING_AID -> "Hearing aid"
    DeviceKind.OTHER -> "Audio device"
}

@DrawableRes
private fun deviceKindIcon(kind: DeviceKind): Int = when (kind) {
    DeviceKind.EARBUDS -> SynergyIcons.Earbuds
    DeviceKind.HEADPHONES -> SynergyIcons.Headphones
    DeviceKind.SPEAKER -> SynergyIcons.Speaker
    DeviceKind.NECKBAND -> SynergyIcons.Headphones
    DeviceKind.CAR -> SynergyIcons.Car
    DeviceKind.HEARING_AID -> SynergyIcons.Wear
    DeviceKind.OTHER -> SynergyIcons.Bluetooth
}

private fun formatProfiles(profile: ConnectionProfile): String {
    val active = buildList {
        if (profile.isA2dpConnected) add("Media (A2DP)")
        if (profile.isHfpConnected) add("Calls (HFP)")
        if (profile.isBleConnected) add("Control (BLE)")
    }
    return if (active.isEmpty()) "Not available" else active.joinToString(separator = " · ")
}

private fun formatTransportType(type: BluetoothTransportType): String = when (type) {
    BluetoothTransportType.CLASSIC -> "Classic (BR/EDR)"
    BluetoothTransportType.BLE -> "Bluetooth LE"
    BluetoothTransportType.DUAL -> "Dual (Classic + LE)"
    BluetoothTransportType.UNKNOWN -> "Not available"
}

private fun formatBatterySummary(battery: BatteryStatus): String {
    val hasEarbuds = battery.leftPercent != null ||
        battery.rightPercent != null ||
        battery.casePercent != null
    if (hasEarbuds) {
        return buildList {
            battery.leftPercent?.let { add("L $it%") }
            battery.rightPercent?.let { add("R $it%") }
            battery.casePercent?.let { add("Case $it%") }
        }.joinToString(separator = " · ")
    }
    battery.singlePercent?.let { pct ->
        return if (battery.isChargingSingle == true) "$pct% (Charging)" else "$pct%"
    }
    return "Not available"
}

private fun formatActiveCodec(profile: ConnectionProfile): String {
    val codec = profile.activeCodec?.takeIf { it.isNotBlank() } ?: return "Not available"
    val details = buildList {
        add(codec)
        profile.sampleRateHz?.let { add("${it / 1000.0} kHz") }
        profile.bitDepth?.let { add("${it}-bit") }
    }
    return details.joinToString(separator = " · ")
}

private fun formatDeviceClass(kind: DeviceKind): String = when (kind) {
    DeviceKind.EARBUDS,
    DeviceKind.HEADPHONES,
    DeviceKind.NECKBAND,
    -> "Audio / Video · Headphones"
    DeviceKind.SPEAKER -> "Audio / Video · Loudspeaker"
    DeviceKind.CAR -> "Audio / Video · Car Audio"
    DeviceKind.HEARING_AID -> "Audio / Video · Hearing Aid"
    DeviceKind.OTHER -> "Not available"
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun DeviceDetailPreviewContent(uiState: DeviceDetailUiState) {
    SharedTransitionLayout {
        AnimatedVisibility(visible = true) {
            DeviceDetailScreen(
                uiState = uiState,
                sharedTransitionScope = this@SharedTransitionLayout,
                animatedVisibilityScope = this,
                onBack = {},
                onSelectNoiseMode = {},
                onSelectStrength = {},
                onToggleTouchLock = {},
                onToggleWearDetection = {},
                onRequestFindDevice = {},
                onConfirmFindDevice = {},
                onStopFindDevice = {},
                onDismissFindDialog = {},
                onOpenEqualizer = {},
                onRenameAlias = {},
                onOverrideKind = {},
                onToggleInfoExpanded = {},
                onToggleMoreDetails = {},
                onToggleRevealMac = {},
                onCopyRedactedReport = {},
                onDismissError = {},
            )
        }
    }
}

@Preview(
    name = "Light - Tier A Earbuds",
    uiMode = Configuration.UI_MODE_NIGHT_NO,
    showBackground = true,
)
@Composable
private fun DeviceDetailTierALightPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.LIGHT,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        DeviceDetailPreviewContent(
            uiState = DeviceDetailUiState(
                device = ManagedDevice(
                    id = "demo-redmi-buds-6",
                    name = "Redmi Buds 6",
                    kind = DeviceKind.EARBUDS,
                    supportStatus = SupportStatus.BETA,
                    isConnected = true,
                    connectionProfile = ConnectionProfile(
                        transportType = BluetoothTransportType.DUAL,
                        isA2dpConnected = true,
                        isHfpConnected = true,
                        isBleConnected = true,
                        activeCodec = null,
                    ),
                    battery = BatteryStatus(
                        leftPercent = 82,
                        rightPercent = 78,
                        casePercent = 54,
                        isChargingCase = true,
                    ),
                    noiseMode = NoiseMode.NOISE_CANCELLING,
                    ancStrength = 3,
                    transparencyStrength = 2,
                    wearDetected = true,
                    touchLocked = false,
                    firmwareVersion = "Demo-1.0",
                    capabilities = setOf(
                        Capability.BATTERY_LEFT_RIGHT,
                        Capability.BATTERY_CASE,
                        Capability.CHARGING_STATE,
                        Capability.NOISE_CONTROL,
                        Capability.ANC_STRENGTH,
                        Capability.TRANSPARENCY_STRENGTH,
                        Capability.DEVICE_EQ_PRESETS,
                        Capability.DEVICE_EQ_CUSTOM,
                        Capability.WEAR_DETECTION,
                        Capability.TOUCH_LOCK,
                        Capability.FIND_DEVICE,
                        Capability.FIRMWARE_VERSION,
                    ),
                ),
                originalName = "Redmi Buds 6",
                maskedMacAddress = "XX:XX:XX:XX:A1:4B",
            ),
        )
    }
}

@Preview(
    name = "Dark - Tier C Speaker",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
)
@Composable
private fun DeviceDetailTierCDarkPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.DARK,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        DeviceDetailPreviewContent(
            uiState = DeviceDetailUiState(
                device = ManagedDevice(
                    id = "demo-speaker",
                    name = "Living Room Speaker",
                    kind = DeviceKind.SPEAKER,
                    supportStatus = SupportStatus.PLANNED,
                    isConnected = true,
                    connectionProfile = ConnectionProfile(
                        transportType = BluetoothTransportType.CLASSIC,
                        isA2dpConnected = true,
                    ),
                    battery = BatteryStatus(singlePercent = 60),
                    capabilities = setOf(Capability.BATTERY_SINGLE),
                ),
                originalName = "Living Room Speaker",
                maskedMacAddress = "XX:XX:XX:XX:04:19",
            ),
        )
    }
}
