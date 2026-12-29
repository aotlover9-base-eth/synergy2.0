package io.github.aotlover9baseeth.synergy.designsystem.components

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.aotlover9baseeth.synergy.designsystem.icons.SynergyIcons
import io.github.aotlover9baseeth.synergy.designsystem.illustrations.DeviceIllustration
import io.github.aotlover9baseeth.synergy.designsystem.illustrations.DeviceIllustrationKind
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyColorSource
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyMotion
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyTheme
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyThemeMode
import io.github.aotlover9baseeth.synergy.designsystem.theme.cookieBackdropShape
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus

private const val LOW_BATTERY_THRESHOLD = 15
private const val FULL_CIRCLE_DEGREES = 360f
private const val RING_START_ANGLE = -90f
private const val CHARGING_HIGHLIGHT_SWEEP = 42f
private const val PENDING_ALPHA_MIN = 0.55f
private const val REDUCED_PENDING_ALPHA = 0.78f
private const val LOW_BATTERY_PULSE_SCALE = 1.08f
private const val DISABLED_CONTENT_ALPHA = 0.48f
private const val DISCONNECTED_ROW_ALPHA = 0.85f

/**
 * Expressive pill badge communicating the adapter's hardware verification status with both
 * color and an explicit icon + text label.
 */
@Composable
fun SupportBadge(
    status: SupportStatus,
    label: String,
    modifier: Modifier = Modifier,
) {
    val (containerColor, contentColor, iconRes) = when (status) {
        SupportStatus.VERIFIED -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            SynergyIcons.Check,
        )
        SupportStatus.BETA -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            SynergyIcons.Demo,
        )
        SupportStatus.PLANNED -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            SynergyIcons.Info,
        )
    }

    Surface(
        modifier = modifier,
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
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Animated circular battery ring displaying percentage (or `"--"` when unknown), optional
 * charging highlight, and a single non-looping pulse when battery drops to 15% or below.
 */
@Composable
fun BatteryRing(
    percent: Int?,
    label: String,
    isCharging: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    val clampedPercent = percent?.coerceIn(0, 100)
    val isLowBattery = clampedPercent != null && clampedPercent <= LOW_BATTERY_THRESHOLD && !isCharging
    val reducedMotion = SynergyMotion.isReducedMotion()

    val effectiveAccent = if (isLowBattery) {
        MaterialTheme.colorScheme.error
    } else {
        accentColor
    }
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val chargingHighlightColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)

    val targetSweep = if (clampedPercent != null) {
        (clampedPercent / 100f) * FULL_CIRCLE_DEGREES
    } else {
        0f
    }
    val animatedSweepState = animateFloatAsState(
        targetValue = targetSweep,
        animationSpec = SynergyMotion.spatialDefault(),
        label = "battery_sweep",
    )

    val lowBatteryPulse = remember { Animatable(1f) }
    LaunchedEffect(isLowBattery, reducedMotion) {
        if (isLowBattery && !reducedMotion) {
            lowBatteryPulse.snapTo(1f)
            lowBatteryPulse.animateTo(
                targetValue = LOW_BATTERY_PULSE_SCALE,
                animationSpec = tween(durationMillis = SynergyMotion.CONNECT_BURST_DURATION_MS / 2),
            )
            lowBatteryPulse.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = SynergyMotion.CONNECT_BURST_DURATION_MS / 2),
            )
        } else {
            lowBatteryPulse.snapTo(1f)
        }
    }

    val chargingHighlightAngleState = if (isCharging && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "battery_charging")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = FULL_CIRCLE_DEGREES,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = SynergyMotion.RADAR_SWEEP_DURATION_MS,
                    easing = LinearEasing,
                ),
                repeatMode = RepeatMode.Restart,
            ),
            label = "battery_charging_angle",
        )
    } else {
        null
    }

    val ringSize = SynergyTheme.spacing.minTouchTarget + SynergyTheme.spacing.xs
    val strokeWidthDp = SynergyTheme.spacing.xxs
    val percentText = clampedPercent?.let { "$it%" } ?: "--"
    val accessibilityDescription = buildString {
        append(label)
        append(' ')
        if (clampedPercent != null) {
            append("$clampedPercent percent")
        } else {
            append("not available")
        }
        if (isCharging) {
            append(", charging")
        } else if (isLowBattery) {
            append(", low battery")
        }
    }

    Column(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = accessibilityDescription
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
    ) {
        Box(
            modifier = Modifier
                .size(ringSize)
                .graphicsLayer {
                    scaleX = lowBatteryPulse.value
                    scaleY = lowBatteryPulse.value
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val animatedSweep = animatedSweepState.value
                val strokePx = strokeWidthDp.toPx()
                val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = FULL_CIRCLE_DEGREES,
                    useCenter = false,
                    style = stroke,
                )
                if (animatedSweep > 0f) {
                    drawArc(
                        color = effectiveAccent,
                        startAngle = RING_START_ANGLE,
                        sweepAngle = animatedSweep,
                        useCenter = false,
                        style = stroke,
                    )
                    if (isCharging && !reducedMotion && chargingHighlightAngleState != null) {
                        val highlightSweep = minOf(CHARGING_HIGHLIGHT_SWEEP, animatedSweep)
                        val maxTravel = (animatedSweep - highlightSweep).coerceAtLeast(0f)
                        val travelProgress = chargingHighlightAngleState.value / FULL_CIRCLE_DEGREES
                        drawArc(
                            color = chargingHighlightColor,
                            startAngle = RING_START_ANGLE + (maxTravel * travelProgress),
                            sweepAngle = highlightSweep,
                            useCenter = false,
                            style = stroke,
                        )
                    }
                }
            }
            Text(
                text = percentText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
        ) {
            if (isCharging) {
                Icon(
                    painter = painterResource(SynergyIcons.Bolt),
                    contentDescription = null,
                    tint = effectiveAccent,
                    modifier = Modifier.size(SynergyTheme.spacing.md),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Morphing 3-way (or 4-way when [NoiseMode.ADAPTIVE] is supported) noise control segmented
 * switch with spring thumb travel, corner radius morph, semantic color crossfade, and pending
 * command shimmer.
 */
@Composable
fun NoiseModeSwitch(
    supportedModes: List<NoiseMode>,
    selectedMode: NoiseMode?,
    pendingMode: NoiseMode? = null,
    enabled: Boolean = true,
    onSelect: (NoiseMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val modes = remember(supportedModes) { supportedModes.distinct() }
    if (modes.isEmpty()) return

    val activeMode = pendingMode ?: selectedMode
    val selectedIndex = modes.indexOf(activeMode)
    val hapticsEnabled = SynergyTheme.hapticsEnabled
    val haptic = LocalHapticFeedback.current
    val reducedMotion = SynergyMotion.isReducedMotion()
    val compactLabels = modes.size >= 4

    val (targetAccent, targetOnAccent) = noiseModePalette(activeMode)
    val thumbColorState = animateColorAsState(
        targetValue = if (enabled) targetAccent else MaterialTheme.colorScheme.surfaceContainerHighest,
        animationSpec = SynergyMotion.effectsFast(),
        label = "noise_thumb_color",
    )
    val animatedSelectedContentColor by animateColorAsState(
        targetValue = if (enabled) {
            targetOnAccent
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DISABLED_CONTENT_ALPHA)
        },
        animationSpec = SynergyMotion.effectsFast(),
        label = "noise_selected_content",
    )

    val pendingAlphaState = if (pendingMode != null && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "noise_pending_shimmer")
        transition.animateFloat(
            initialValue = 1f,
            targetValue = PENDING_ALPHA_MIN,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = SynergyMotion.PENDING_PULSE_DURATION_MS / 2),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "noise_pending_alpha",
        )
    } else {
        null
    }

    val thumbIndexState = animateFloatAsState(
        targetValue = selectedIndex.coerceAtLeast(0).toFloat(),
        animationSpec = SynergyMotion.spatialFast(),
        label = "noise_thumb_index",
    )
    val targetThumbCorner = when {
        pendingMode != null -> SynergyTheme.radii.segmentSelected
        activeMode == NoiseMode.NOISE_CANCELLING || activeMode == NoiseMode.ADAPTIVE ->
            SynergyTheme.radii.segmentSelected
        else -> SynergyTheme.radii.pillAnimated
    }
    val thumbCornerRadiusState = animateDpAsState(
        targetValue = targetThumbCorner,
        animationSpec = SynergyMotion.spatialFast(),
        label = "noise_thumb_corner",
    )
    val segmentCorner = SynergyTheme.radii.segmentSelected
    val segmentClipShape = remember(segmentCorner) {
        RoundedCornerShape(segmentCorner)
    }
    val isPendingActive = activeMode == pendingMode

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else DISABLED_CONTENT_ALPHA),
        shape = RoundedCornerShape(SynergyTheme.radii.pill),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SynergyTheme.spacing.xxs)
                .drawBehind {
                    if (selectedIndex >= 0 && modes.isNotEmpty()) {
                        val slotWidth = size.width / modes.size.toFloat()
                        val offsetX = (slotWidth * thumbIndexState.value)
                            .coerceIn(0f, (size.width - slotWidth).coerceAtLeast(0f))
                        val cornerPx = thumbCornerRadiusState.value
                            .coerceAtLeast(0.dp)
                            .toPx()
                            .coerceAtMost(size.height * 0.5f)
                        val thumbAlpha = when {
                            isPendingActive && reducedMotion -> REDUCED_PENDING_ALPHA
                            isPendingActive && pendingAlphaState != null -> pendingAlphaState.value
                            else -> 1f
                        }
                        drawRoundRect(
                            color = thumbColorState.value,
                            topLeft = Offset(offsetX, 0f),
                            size = Size(slotWidth, size.height),
                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                            alpha = thumbAlpha,
                        )
                    }
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                modes.forEach { mode ->
                    val isSelected = mode == activeMode
                    val isPendingSegment = mode == pendingMode
                    val (labelText, iconRes) = noiseModeDescriptor(mode, compact = compactLabels)
                    val contentColor = when {
                        isSelected -> animatedSelectedContentColor
                        enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(
                            alpha = DISABLED_CONTENT_ALPHA,
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget)
                            .clip(segmentClipShape)
                            .clickable(enabled = enabled) {
                                if (hapticsEnabled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                onSelect(mode)
                            }
                            .semantics {
                                role = Role.RadioButton
                                selected = isSelected
                                if (isPendingSegment) {
                                    stateDescription = "Updating"
                                }
                            }
                            .graphicsLayer {
                                alpha = when {
                                    isPendingSegment && reducedMotion -> REDUCED_PENDING_ALPHA
                                    isPendingSegment && pendingAlphaState != null -> pendingAlphaState.value
                                    else -> 1f
                                }
                            }
                            .padding(
                                horizontal = SynergyTheme.spacing.xxs,
                                vertical = SynergyTheme.spacing.xs,
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(
                            SynergyTheme.spacing.xxs,
                            Alignment.CenterVertically,
                        ),
                    ) {
                        Icon(
                            painter = painterResource(iconRes),
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(SynergyTheme.spacing.screenMargin),
                        )
                        Text(
                            text = labelText,
                            style = MaterialTheme.typography.labelSmall,
                            color = contentColor,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Expressive pill selector for discrete strength or ambient levels with `48.dp` minimum height,
 * spring corner morphing on selection, and tactile haptic feedback.
 */
@Composable
fun StrengthSelector(
    options: List<String>,
    selectedIndex: Int,
    enabled: Boolean = true,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return

    val hapticsEnabled = SynergyTheme.hapticsEnabled
    val haptic = LocalHapticFeedback.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .alpha(if (enabled) 1f else DISABLED_CONTENT_ALPHA),
        horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, option ->
            val isSelected = index == selectedIndex
            val interactionSource = remember { MutableInteractionSource() }
            val isPressed by interactionSource.collectIsPressedAsState()

            val targetCorner = when {
                isPressed -> SynergyTheme.radii.sm
                isSelected -> SynergyTheme.radii.segmentSelected
                else -> SynergyTheme.radii.pillAnimated
            }
            val cornerRadius by animateDpAsState(
                targetValue = targetCorner,
                animationSpec = SynergyMotion.spatialFast(),
                label = "strength_corner",
            )
            val safeCornerRadius = cornerRadius.coerceAtLeast(0.dp)
            val containerColor by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                animationSpec = SynergyMotion.effectsFast(),
                label = "strength_container",
            )
            val contentColor by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = SynergyMotion.effectsFast(),
                label = "strength_content",
            )

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = SynergyTheme.spacing.minTouchTarget)
                    .semantics {
                        role = Role.RadioButton
                        selected = isSelected
                    },
                onClick = {
                    if (hapticsEnabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onSelect(index)
                },
                enabled = enabled,
                interactionSource = interactionSource,
                shape = RoundedCornerShape(safeCornerRadius),
                color = containerColor,
                contentColor = contentColor,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = SynergyTheme.spacing.sm,
                            vertical = SynergyTheme.spacing.xs,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(
                        SynergyTheme.spacing.xxs,
                        Alignment.CenterHorizontally,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isSelected) {
                        Icon(
                            painter = painterResource(SynergyIcons.Check),
                            contentDescription = null,
                            modifier = Modifier.size(SynergyTheme.spacing.md),
                        )
                    }
                    Text(
                        text = option,
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Primary Material 3 Expressive hero card for the active device on Home, featuring a layered
 * vector illustration with semantic radial aura, battery rings, noise mode switch, and inline
 * rollback feedback.
 */
@Composable
fun HeroDeviceCard(
    title: String,
    supportStatus: SupportStatus,
    supportLabel: String,
    isConnected: Boolean,
    illustrationKind: DeviceIllustrationKind,
    noiseMode: NoiseMode?,
    pendingNoiseMode: NoiseMode?,
    supportedNoiseModes: List<NoiseMode>,
    activeStrengthLabel: String?,
    batterySingle: Int?,
    batteryLeft: Int?,
    batteryRight: Int?,
    batteryCase: Int?,
    isChargingLeft: Boolean,
    isChargingRight: Boolean,
    isChargingCase: Boolean,
    isChargingSingle: Boolean,
    rollbackMessage: String?,
    onDismissRollback: () -> Unit,
    onSelectNoiseMode: (NoiseMode) -> Unit,
    onClick: () -> Unit,
    cardModifier: Modifier = Modifier,
    illustrationModifier: Modifier = Modifier,
    titleModifier: Modifier = Modifier,
) {
    val activeMode = pendingNoiseMode ?: noiseMode
    val (modeAccent, _) = noiseModePalette(activeMode)
    val glowColorState = animateColorAsState(
        targetValue = if (isConnected) modeAccent else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = SynergyMotion.effectsDefault(),
        label = "hero_glow",
    )
    val glowBrushCache = remember { RadialGlowBrushCache() }

    val hasDualBatteries = batteryLeft != null || batteryRight != null || batteryCase != null
    val hasAnyBattery = hasDualBatteries || batterySingle != null

    Surface(
        modifier = cardModifier.fillMaxWidth(),
        onClick = onClick,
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
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = titleModifier,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                    ) {
                        ConnectionBadge(isConnected = isConnected)
                        SupportBadge(status = supportStatus, label = supportLabel)
                    }
                }
                Box(
                    modifier = Modifier.size(SynergyTheme.spacing.minTouchTarget),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(SynergyIcons.ChevronRight),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = SynergyTheme.spacing.xxs),
                contentAlignment = Alignment.Center,
            ) {
                DeviceIllustration(
                    kind = illustrationKind,
                    noiseMode = activeMode,
                    isConnected = isConnected,
                    modifier = illustrationModifier
                        .fillMaxWidth()
                        .height(SynergyTheme.spacing.xl * 6),
                )
            }

            if (hasAnyBattery || isConnected) {
                val batteryAccent = if (isConnected) modeAccent else MaterialTheme.colorScheme.primary
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
                ) {
                    if (hasDualBatteries) {
                        if (batteryLeft != null || batteryRight != null) {
                            BatteryTile(
                                percent = batteryLeft,
                                label = "Left",
                                isCharging = isChargingLeft,
                                accentColor = batteryAccent,
                                modifier = Modifier.weight(1f),
                            )
                            BatteryTile(
                                percent = batteryRight,
                                label = "Right",
                                isCharging = isChargingRight,
                                accentColor = batteryAccent,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (batteryCase != null) {
                            BatteryTile(
                                percent = batteryCase,
                                label = "Case",
                                isCharging = isChargingCase,
                                accentColor = SynergyTheme.semanticColors.transparency,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        BatteryTile(
                            percent = batterySingle,
                            label = "Battery",
                            isCharging = isChargingSingle,
                            accentColor = batteryAccent,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (supportedNoiseModes.isNotEmpty()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Noise mode",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (activeStrengthLabel != null) {
                            Surface(
                                shape = RoundedCornerShape(SynergyTheme.radii.pill),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ) {
                                Row(
                                    modifier = Modifier.padding(
                                        horizontal = SynergyTheme.spacing.sm,
                                        vertical = SynergyTheme.spacing.xxs,
                                    ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(
                                        SynergyTheme.spacing.xxs,
                                    ),
                                ) {
                                    Icon(
                                        painter = painterResource(SynergyIcons.Check),
                                        contentDescription = null,
                                        modifier = Modifier.size(SynergyTheme.spacing.md),
                                    )
                                    Text(
                                        text = activeStrengthLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }

                    NoiseModeSwitch(
                        supportedModes = supportedNoiseModes,
                        selectedMode = noiseMode,
                        pendingMode = pendingNoiseMode,
                        enabled = isConnected,
                        onSelect = onSelectNoiseMode,
                    )
                }
            }

            AnimatedVisibility(visible = rollbackMessage != null) {
                Surface(
                    shape = RoundedCornerShape(SynergyTheme.radii.sm),
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = SynergyTheme.spacing.sm,
                                top = SynergyTheme.spacing.xs,
                                end = SynergyTheme.spacing.xs,
                                bottom = SynergyTheme.spacing.xs,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                    ) {
                        Icon(
                            painter = painterResource(SynergyIcons.Warning),
                            contentDescription = null,
                            modifier = Modifier.size(SynergyTheme.spacing.screenMargin),
                        )
                        Text(
                            text = rollbackMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onDismissRollback,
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
}

/**
 * Compact interactive list row for secondary connected or paired devices.
 */
@Composable
fun DeviceRow(
    title: String,
    subtitle: String,
    kind: DeviceIllustrationKind,
    supportStatus: SupportStatus,
    supportLabel: String,
    isConnected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget)
            .alpha(if (isConnected) 1f else DISCONNECTED_ROW_ALPHA),
        onClick = onClick,
        shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SynergyTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
        ) {
            Surface(
                modifier = Modifier.size(SynergyTheme.spacing.minTouchTarget),
                shape = RoundedCornerShape(SynergyTheme.radii.segmentSelected),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                DeviceIllustration(
                    kind = kind,
                    noiseMode = null,
                    isConnected = isConnected,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(SynergyTheme.spacing.xxs),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SupportBadge(
                    status = supportStatus,
                    label = supportLabel,
                )
            }

            Icon(
                painter = painterResource(SynergyIcons.ChevronRight),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Tonal key-value tile for device telemetry, metadata, and interactive capability toggles.
 */
@Composable
fun InfoTile(
    label: String,
    value: String,
    @DrawableRes iconRes: Int? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val content: @Composable () -> Unit = {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = SynergyTheme.spacing.md,
                    vertical = SynergyTheme.spacing.sm,
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
            ) {
                if (iconRes != null) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(SynergyTheme.spacing.screenMargin),
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }

    if (onClick != null) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
            onClick = onClick,
            shape = RoundedCornerShape(SynergyTheme.radii.sm),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            content()
        }
    } else {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
            shape = RoundedCornerShape(SynergyTheme.radii.sm),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            content()
        }
    }
}

/**
 * Centered tonal empty-state card with an expressive scalloped icon container and optional CTA.
 */
@Composable
fun EmptyState(
    title: String,
    body: String,
    @DrawableRes iconRes: Int,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SynergyTheme.radii.cardXl),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SynergyTheme.spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
        ) {
            Surface(
                modifier = Modifier.size(SynergyTheme.spacing.xl * 2),
                shape = cookieBackdropShape(),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.primary,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(SynergyTheme.spacing.xl),
                    )
                }
            }

            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(SynergyTheme.spacing.xxs))
                Button(
                    onClick = onAction,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

/**
 * Sequential permission explanation card displaying icon, plain-language rationale, granted status
 * badge, and an action button when permission is not yet granted.
 */
@Composable
fun PermissionCard(
    title: String,
    rationale: String,
    @DrawableRes iconRes: Int,
    isGranted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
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
                horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    modifier = Modifier.size(SynergyTheme.spacing.minTouchTarget),
                    shape = RoundedCornerShape(SynergyTheme.radii.segmentSelected),
                    color = if (isGranted) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (isGranted) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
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
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (isGranted) {
                        Surface(
                            shape = RoundedCornerShape(SynergyTheme.radii.pill),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(
                                    horizontal = SynergyTheme.spacing.sm,
                                    vertical = SynergyTheme.spacing.xxs,
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(
                                    SynergyTheme.spacing.xxs,
                                ),
                            ) {
                                Icon(
                                    painter = painterResource(SynergyIcons.Check),
                                    contentDescription = null,
                                    modifier = Modifier.size(SynergyTheme.spacing.md),
                                )
                                Text(
                                    text = "Granted",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = rationale,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!isGranted) {
                Button(
                    onClick = onAction,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

/**
 * Material 3 Expressive morphing polygon loading indicator with optional descriptive label.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SynergyLoadingIndicator(
    label: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
    ) {
        LoadingIndicator(
            modifier = Modifier.size(SynergyTheme.spacing.minTouchTarget),
            color = MaterialTheme.colorScheme.primary,
        )
        if (label != null) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ConnectionBadge(isConnected: Boolean) {
    val containerColor = if (isConnected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (isConnected) {
        MaterialTheme.colorScheme.onPrimaryContainer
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

@Composable
private fun BatteryTile(
    percent: Int?,
    label: String,
    isCharging: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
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
private fun noiseModePalette(mode: NoiseMode?): Pair<Color, Color> {
    val semantic = SynergyTheme.semanticColors
    return when (mode) {
        NoiseMode.NOISE_CANCELLING -> semantic.anc to semantic.onAnc
        NoiseMode.OFF -> semantic.normal to semantic.onNormal
        NoiseMode.TRANSPARENCY -> semantic.transparency to semantic.onTransparency
        NoiseMode.ADAPTIVE -> semantic.adaptive to semantic.onAdaptive
        null -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    }
}

private fun noiseModeDescriptor(mode: NoiseMode, compact: Boolean): Pair<String, Int> = when (mode) {
    NoiseMode.NOISE_CANCELLING -> (if (compact) "ANC" else "Noise cancelling") to SynergyIcons.Anc
    NoiseMode.OFF -> "Normal" to SynergyIcons.Normal
    NoiseMode.TRANSPARENCY -> (if (compact) "Transp." else "Transparency") to SynergyIcons.Transparency
    NoiseMode.ADAPTIVE -> "Adaptive" to SynergyIcons.Adaptive
}

private class RadialGlowBrushCache {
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
                color.copy(alpha = 0.14f),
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
private fun DeviceComponentsPreviewContent() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(SynergyTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
    ) {
        HeroDeviceCard(
            title = "Redmi Buds 6",
            supportStatus = SupportStatus.VERIFIED,
            supportLabel = "Full control",
            isConnected = true,
            illustrationKind = DeviceIllustrationKind.EARBUDS,
            noiseMode = NoiseMode.NOISE_CANCELLING,
            pendingNoiseMode = null,
            supportedNoiseModes = listOf(
                NoiseMode.NOISE_CANCELLING,
                NoiseMode.OFF,
                NoiseMode.TRANSPARENCY,
                NoiseMode.ADAPTIVE,
            ),
            activeStrengthLabel = "ANC · Deep",
            batterySingle = null,
            batteryLeft = 82,
            batteryRight = 14,
            batteryCase = 54,
            isChargingLeft = false,
            isChargingRight = false,
            isChargingCase = true,
            isChargingSingle = false,
            rollbackMessage = "Earbuds didn't respond. Reverted.",
            onDismissRollback = {},
            onSelectNoiseMode = {},
            onClick = {},
        )

        StrengthSelector(
            options = listOf("Light", "Balanced", "Deep"),
            selectedIndex = 1,
            onSelect = {},
        )

        DeviceRow(
            title = "Living Room Speaker",
            subtitle = "Basic · Connected · 60%",
            kind = DeviceIllustrationKind.SPEAKER,
            supportStatus = SupportStatus.BETA,
            supportLabel = "Beta",
            isConnected = true,
            onClick = {},
        )

        InfoTile(
            label = "Bluetooth codec",
            value = "AAC · 256 kbps",
            iconRes = SynergyIcons.Info,
        )

        PermissionCard(
            title = "Allow Nearby Devices",
            rationale = "Synergy needs Bluetooth permission to read battery and control noise modes.",
            iconRes = SynergyIcons.Bluetooth,
            isGranted = false,
            actionLabel = "Grant permission",
            onAction = {},
        )

        EmptyState(
            title = "No audio devices yet",
            body = "Pair earbuds, headphones, or a speaker to see controls here.",
            iconRes = SynergyIcons.Headphones,
            actionLabel = "Pair new device",
            onAction = {},
        )

        SynergyLoadingIndicator(label = "Checking nearby audio…")
    }
}

@Preview(
    name = "Light",
    uiMode = Configuration.UI_MODE_NIGHT_NO,
    showBackground = true,
)
@Composable
private fun DeviceComponentsLightPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.LIGHT,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            DeviceComponentsPreviewContent()
        }
    }
}

@Preview(
    name = "Dark",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
)
@Composable
private fun DeviceComponentsDarkPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.DARK,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            DeviceComponentsPreviewContent()
        }
    }
}

@Preview(
    name = "200% Font Scale",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    fontScale = 2.0f,
    showBackground = true,
)
@Composable
private fun DeviceComponentsLargeFontPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.DARK,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            DeviceComponentsPreviewContent()
        }
    }
}
