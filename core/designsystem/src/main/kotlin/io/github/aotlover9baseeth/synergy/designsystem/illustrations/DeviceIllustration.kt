package io.github.aotlover9baseeth.synergy.designsystem.illustrations

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyColorSource
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyMotion
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergySpacing
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyTheme
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyThemeMode
import io.github.aotlover9baseeth.synergy.designsystem.theme.cookieBackdropShape
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private const val PI_F: Float = PI.toFloat()

/**
 * Supported device categories rendered by [DeviceIllustration].
 */
enum class DeviceIllustrationKind {
    EARBUDS,
    HEADPHONES,
    SPEAKER,
    NECKBAND,
    CAR,
    HEARING_AID,
    OTHER,
}

/**
 * Renders an expressive scalloped [cookieBackdropShape] backdrop, semantic noise-mode aura,
 * and multi-part geometric vector illustration for an audio device.
 */
@Composable
fun DeviceIllustration(
    kind: DeviceIllustrationKind,
    noiseMode: NoiseMode?,
    isConnected: Boolean,
    isAssembling: Boolean = false,
    lidOpenFraction: Float = 1f,
    budLiftFraction: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val semanticColors = SynergyTheme.semanticColors
    val reducedMotion = SynergyMotion.isReducedMotion()
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val isInspection = LocalInspectionMode.current

    val effectiveMode = if (isConnected) noiseMode else null
    val targetAuraColor = when (effectiveMode) {
        NoiseMode.NOISE_CANCELLING -> semanticColors.anc
        NoiseMode.OFF -> semanticColors.normal
        NoiseMode.TRANSPARENCY -> semanticColors.transparency
        NoiseMode.ADAPTIVE -> semanticColors.adaptive
        null -> colorScheme.outlineVariant
    }

    val auraColorState = animateColorAsState(
        targetValue = targetAuraColor,
        animationSpec = SynergyMotion.effectsFast(),
        label = "DeviceIllustrationAuraColor",
    )

    val animatedLidOpenState = animateFloatAsState(
        targetValue = lidOpenFraction.coerceIn(0f, 1f),
        animationSpec = SynergyMotion.spatialDefault(),
        label = "DeviceIllustrationLidOpen",
    )
    val animatedBudLiftState = animateFloatAsState(
        targetValue = budLiftFraction.coerceIn(0f, 1f),
        animationSpec = SynergyMotion.spatialDefault(),
        label = "DeviceIllustrationBudLift",
    )
    val animatedAssemblyState = animateFloatAsState(
        targetValue = if (isAssembling) 1f else 0f,
        animationSpec = SynergyMotion.spatialDefault(),
        label = "DeviceIllustrationAssembly",
    )

    val shouldAnimateAura = isConnected &&
        !reducedMotion &&
        !isInspection &&
        windowFocused &&
        (effectiveMode == NoiseMode.TRANSPARENCY || effectiveMode == NoiseMode.ADAPTIVE)

    val pulseAnimatable = remember { Animatable(0f) }
    LaunchedEffect(shouldAnimateAura, effectiveMode) {
        if (shouldAnimateAura) {
            pulseAnimatable.snapTo(0f)
            pulseAnimatable.animateTo(
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = SynergyMotion.RADAR_SWEEP_DURATION_MS,
                        easing = LinearEasing,
                    ),
                    repeatMode = RepeatMode.Restart,
                ),
            )
        } else {
            pulseAnimatable.snapTo(0f)
        }
    }

    val scratch = remember { IllustrationCanvasScratch() }
    val backdropShape = cookieBackdropShape()

    val backdropBaseColor = if (isConnected) {
        colorScheme.surfaceContainerHigh
    } else {
        colorScheme.surfaceContainer
    }

    val primaryInk = if (isConnected) colorScheme.onSurface else colorScheme.onSurfaceVariant
    val bodyFill = if (isConnected) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest
    val bodySecondaryFill = if (isConnected) colorScheme.surfaceContainerLowest else colorScheme.surfaceContainerLow
    val disconnectedAccent = colorScheme.outline
    val recessColor = colorScheme.onPrimaryContainer.copy(alpha = 0.18f)

    Box(
        modifier = modifier.size(112.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawSemanticAura(
                mode = effectiveMode,
                auraColor = auraColorState.value,
                pulseProgress = pulseAnimatable.value,
                isAnimating = shouldAnimateAura,
                scratch = scratch,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize(0.76f)
                .clip(backdropShape)
                .background(backdropBaseColor)
                .drawBehind {
                    if (isConnected) {
                        drawRect(color = auraColorState.value.copy(alpha = 0.10f))
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize(0.78f)) {
                val accentFill = if (isConnected) auraColorState.value else disconnectedAccent
                val animatedLidOpen = animatedLidOpenState.value
                val animatedBudLift = animatedBudLiftState.value
                val animatedAssembly = animatedAssemblyState.value

                when (kind) {
                    DeviceIllustrationKind.EARBUDS -> drawEarbuds(
                        lidOpen = animatedLidOpen,
                        budLift = animatedBudLift,
                        assemblyOffset = animatedAssembly,
                        isConnected = isConnected,
                        primaryInk = primaryInk,
                        bodyFill = bodyFill,
                        bodySecondaryFill = bodySecondaryFill,
                        accentFill = accentFill,
                        recessColor = recessColor,
                        ledMutedColor = colorScheme.outlineVariant,
                        scratch = scratch,
                    )

                    DeviceIllustrationKind.HEADPHONES -> drawHeadphones(
                        pulseProgress = pulseAnimatable.value,
                        isAnimating = shouldAnimateAura,
                        assemblyOffset = animatedAssembly,
                        primaryInk = primaryInk,
                        bodyFill = bodyFill,
                        bodySecondaryFill = bodySecondaryFill,
                        accentFill = accentFill,
                        scratch = scratch,
                    )

                    DeviceIllustrationKind.SPEAKER -> drawSpeaker(
                        pulseProgress = pulseAnimatable.value,
                        isAnimating = shouldAnimateAura,
                        primaryInk = primaryInk,
                        bodyFill = bodyFill,
                        bodySecondaryFill = bodySecondaryFill,
                        accentFill = accentFill,
                        scratch = scratch,
                    )

                    DeviceIllustrationKind.NECKBAND -> drawNeckband(
                        budLift = animatedBudLift,
                        assemblyOffset = animatedAssembly,
                        primaryInk = primaryInk,
                        bodyFill = bodyFill,
                        bodySecondaryFill = bodySecondaryFill,
                        accentFill = accentFill,
                        scratch = scratch,
                    )

                    DeviceIllustrationKind.CAR -> drawCarAudio(
                        pulseProgress = pulseAnimatable.value,
                        isAnimating = shouldAnimateAura,
                        primaryInk = primaryInk,
                        bodyFill = bodyFill,
                        bodySecondaryFill = bodySecondaryFill,
                        accentFill = accentFill,
                        scratch = scratch,
                    )

                    DeviceIllustrationKind.HEARING_AID -> drawHearingAid(
                        pulseProgress = pulseAnimatable.value,
                        isAnimating = shouldAnimateAura,
                        primaryInk = primaryInk,
                        bodyFill = bodyFill,
                        bodySecondaryFill = bodySecondaryFill,
                        accentFill = accentFill,
                        scratch = scratch,
                    )

                    DeviceIllustrationKind.OTHER -> drawOtherAudio(
                        pulseProgress = pulseAnimatable.value,
                        isAnimating = shouldAnimateAura,
                        isConnected = isConnected,
                        primaryInk = primaryInk,
                        bodyFill = bodyFill,
                        accentFill = accentFill,
                        scratch = scratch,
                    )
                }
            }
        }
    }
}

private class StrokeCache(
    private val cap: StrokeCap = StrokeCap.Round,
    private val join: StrokeJoin = StrokeJoin.Round,
) {
    private var cachedWidth: Float = -1f
    private var cachedStroke: Stroke = Stroke(width = 0f, cap = cap, join = join)

    fun forWidth(width: Float): Stroke {
        if (width != cachedWidth) {
            cachedWidth = width
            cachedStroke = Stroke(width = width, cap = cap, join = join)
        }
        return cachedStroke
    }
}

private class IllustrationCanvasScratch {
    val primaryPath: Path = Path()
    val secondaryPath: Path = Path()
    val primaryStroke: StrokeCache = StrokeCache()
    val secondaryStroke: StrokeCache = StrokeCache()
    val auraInnerStroke: StrokeCache = StrokeCache()
    val auraOuterStroke: StrokeCache = StrokeCache()
}

private fun DrawScope.drawSemanticAura(
    mode: NoiseMode?,
    auraColor: Color,
    pulseProgress: Float,
    isAnimating: Boolean,
    scratch: IllustrationCanvasScratch,
) {
    val u = min(size.width, size.height)
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val center = Offset(cx, cy)

    when (mode) {
        NoiseMode.NOISE_CANCELLING -> {
            drawCircle(
                color = auraColor.copy(alpha = 0.72f),
                radius = u * 0.415f,
                center = center,
                style = scratch.auraInnerStroke.forWidth(u * 0.022f),
            )
            drawCircle(
                color = auraColor.copy(alpha = 0.34f),
                radius = u * 0.455f,
                center = center,
                style = scratch.auraOuterStroke.forWidth(u * 0.014f),
            )
        }

        NoiseMode.OFF -> {
            drawCircle(
                color = auraColor.copy(alpha = 0.70f),
                radius = u * 0.435f,
                center = center,
                style = scratch.auraInnerStroke.forWidth(u * 0.020f),
            )
        }

        NoiseMode.TRANSPARENCY -> {
            val phase1 = if (isAnimating) pulseProgress else 0.28f
            val phase2 = if (isAnimating) (pulseProgress + 0.5f) % 1f else 0.68f
            val stroke1 = scratch.auraInnerStroke.forWidth(u * 0.018f)
            val stroke2 = scratch.auraOuterStroke.forWidth(u * 0.014f)

            val r1 = u * (0.475f - 0.080f * phase1)
            val a1 = sin(phase1 * PI_F) * 0.68f
            drawCircle(
                color = auraColor.copy(alpha = a1),
                radius = r1,
                center = center,
                style = stroke1,
            )

            val r2 = u * (0.475f - 0.080f * phase2)
            val a2 = sin(phase2 * PI_F) * 0.52f
            drawCircle(
                color = auraColor.copy(alpha = a2),
                radius = r2,
                center = center,
                style = stroke2,
            )
        }

        NoiseMode.ADAPTIVE -> {
            val breathe = if (isAnimating) {
                0.5f - 0.5f * cos(pulseProgress * 2f * PI_F)
            } else {
                0.5f
            }
            drawCircle(
                color = auraColor.copy(alpha = 0.48f + 0.24f * breathe),
                radius = u * (0.412f + 0.014f * breathe),
                center = center,
                style = scratch.auraInnerStroke.forWidth(u * 0.020f),
            )
            drawCircle(
                color = auraColor.copy(alpha = 0.26f + 0.22f * (1f - breathe)),
                radius = u * (0.464f - 0.010f * breathe),
                center = center,
                style = scratch.auraOuterStroke.forWidth(u * 0.015f),
            )
        }

        null -> {
            drawCircle(
                color = auraColor.copy(alpha = 0.65f),
                radius = u * 0.430f,
                center = center,
                style = scratch.auraInnerStroke.forWidth(u * 0.016f),
            )
        }
    }
}

private fun DrawScope.drawEarbuds(
    lidOpen: Float,
    budLift: Float,
    assemblyOffset: Float,
    isConnected: Boolean,
    primaryInk: Color,
    bodyFill: Color,
    bodySecondaryFill: Color,
    accentFill: Color,
    recessColor: Color,
    ledMutedColor: Color,
    scratch: IllustrationCanvasScratch,
) {
    val u = min(size.width, size.height)
    val cx = size.width * 0.5f
    val cy = size.height * 0.55f
    val stroke = scratch.primaryStroke.forWidth(u * 0.032f)
    val detailStroke = scratch.secondaryStroke.forWidth(u * 0.020f)

    val caseWidth = u * 0.64f
    val caseBaseHeight = u * 0.30f
    val caseLeft = cx - caseWidth * 0.5f
    val hingeY = cy + u * 0.03f
    val lidTop = cy - u * (0.14f + 0.21f * lidOpen)
    val lidBottom = hingeY - u * (0.17f * lidOpen)
    val lidHeight = (lidBottom - lidTop).coerceAtLeast(u * 0.14f)

    // Open lid behind earbuds when lidOpen > 0.35f
    if (lidOpen > 0.35f) {
        drawRoundRect(
            color = bodyFill,
            topLeft = Offset(caseLeft + u * 0.02f, lidTop),
            size = Size(caseWidth - u * 0.04f, lidHeight),
            cornerRadius = CornerRadius(u * 0.11f, u * 0.11f),
        )
        drawRoundRect(
            color = primaryInk,
            topLeft = Offset(caseLeft + u * 0.02f, lidTop),
            size = Size(caseWidth - u * 0.04f, lidHeight),
            cornerRadius = CornerRadius(u * 0.11f, u * 0.11f),
            style = stroke,
        )
        drawRoundRect(
            color = recessColor,
            topLeft = Offset(caseLeft + u * 0.08f, lidTop + u * 0.035f),
            size = Size(caseWidth - u * 0.16f, (lidHeight - u * 0.06f).coerceAtLeast(u * 0.04f)),
            cornerRadius = CornerRadius(u * 0.07f, u * 0.07f),
        )
    }

    // Left and right earbuds
    val liftY = (budLift * 0.16f + assemblyOffset * 0.11f) * u
    val spreadX = assemblyOffset * 0.035f * u
    val budAlpha = (0.35f + 0.65f * lidOpen).coerceIn(0f, 1f)

    drawSingleEarbud(
        centerX = cx - u * 0.135f - spreadX,
        centerY = cy - u * 0.04f - liftY,
        isLeft = true,
        u = u,
        alpha = budAlpha,
        primaryInk = primaryInk,
        bodySecondaryFill = bodySecondaryFill,
        accentFill = accentFill,
        stroke = detailStroke,
    )
    drawSingleEarbud(
        centerX = cx + u * 0.135f + spreadX,
        centerY = cy - u * 0.04f - liftY,
        isLeft = false,
        u = u,
        alpha = budAlpha,
        primaryInk = primaryInk,
        bodySecondaryFill = bodySecondaryFill,
        accentFill = accentFill,
        stroke = detailStroke,
    )

    // Case base (front)
    drawRoundRect(
        color = bodyFill,
        topLeft = Offset(caseLeft, hingeY),
        size = Size(caseWidth, caseBaseHeight),
        cornerRadius = CornerRadius(u * 0.11f, u * 0.11f),
    )
    drawRoundRect(
        color = primaryInk,
        topLeft = Offset(caseLeft, hingeY),
        size = Size(caseWidth, caseBaseHeight),
        cornerRadius = CornerRadius(u * 0.11f, u * 0.11f),
        style = stroke,
    )
    // Subtle lip accent on case base
    drawLine(
        color = recessColor,
        start = Offset(caseLeft + u * 0.10f, hingeY + u * 0.045f),
        end = Offset(caseLeft + caseWidth - u * 0.10f, hingeY + u * 0.045f),
        strokeWidth = u * 0.022f,
        cap = StrokeCap.Round,
    )

    // Closed / closing lid cap in front when lidOpen <= 0.35f
    if (lidOpen <= 0.35f) {
        drawRoundRect(
            color = bodyFill,
            topLeft = Offset(caseLeft, lidTop),
            size = Size(caseWidth, lidHeight),
            cornerRadius = CornerRadius(u * 0.11f, u * 0.11f),
        )
        drawRoundRect(
            color = primaryInk,
            topLeft = Offset(caseLeft, lidTop),
            size = Size(caseWidth, lidHeight),
            cornerRadius = CornerRadius(u * 0.11f, u * 0.11f),
            style = stroke,
        )
    }

    // Case LED
    val ledCenter = Offset(cx, hingeY + caseBaseHeight * 0.56f)
    if (isConnected) {
        drawCircle(
            color = accentFill.copy(alpha = 0.28f),
            radius = u * 0.044f,
            center = ledCenter,
        )
    }
    drawCircle(
        color = if (isConnected) accentFill else ledMutedColor,
        radius = u * 0.023f,
        center = ledCenter,
    )
}

private fun DrawScope.drawSingleEarbud(
    centerX: Float,
    centerY: Float,
    isLeft: Boolean,
    u: Float,
    alpha: Float,
    primaryInk: Color,
    bodySecondaryFill: Color,
    accentFill: Color,
    stroke: Stroke,
) {
    val tipDir = if (isLeft) 1f else -1f
    val stemWidth = u * 0.068f
    val stemHeight = u * 0.17f
    val stemLeft = centerX - stemWidth * 0.5f
    val stemTop = centerY - u * 0.02f

    // Stem
    drawRoundRect(
        color = bodySecondaryFill.copy(alpha = alpha),
        topLeft = Offset(stemLeft, stemTop),
        size = Size(stemWidth, stemHeight),
        cornerRadius = CornerRadius(stemWidth * 0.5f, stemWidth * 0.5f),
    )
    drawRoundRect(
        color = primaryInk.copy(alpha = alpha),
        topLeft = Offset(stemLeft, stemTop),
        size = Size(stemWidth, stemHeight),
        cornerRadius = CornerRadius(stemWidth * 0.5f, stemWidth * 0.5f),
        style = stroke,
    )

    // Eartip facing inward
    drawOval(
        color = accentFill.copy(alpha = alpha),
        topLeft = Offset(centerX + tipDir * u * 0.030f - u * 0.028f, centerY - u * 0.095f),
        size = Size(u * 0.056f, u * 0.068f),
    )

    // Acoustic head
    val headCenter = Offset(centerX, centerY - u * 0.060f)
    drawCircle(
        color = bodySecondaryFill.copy(alpha = alpha),
        radius = u * 0.068f,
        center = headCenter,
    )
    drawCircle(
        color = primaryInk.copy(alpha = alpha),
        radius = u * 0.068f,
        center = headCenter,
        style = stroke,
    )

    // Vent detail
    drawCircle(
        color = accentFill.copy(alpha = alpha),
        radius = u * 0.017f,
        center = Offset(centerX - tipDir * u * 0.012f, centerY - u * 0.062f),
    )
}

private fun DrawScope.drawHeadphones(
    pulseProgress: Float,
    isAnimating: Boolean,
    assemblyOffset: Float,
    primaryInk: Color,
    bodyFill: Color,
    bodySecondaryFill: Color,
    accentFill: Color,
    scratch: IllustrationCanvasScratch,
) {
    val u = min(size.width, size.height)
    val cx = size.width * 0.5f
    val cy = size.height * 0.52f
    val stroke = scratch.primaryStroke.forWidth(u * 0.032f)
    val bandOuterStroke = scratch.secondaryStroke.forWidth(u * 0.058f)

    val clampPulse = if (isAnimating) {
        sin(pulseProgress * 2f * PI_F) * u * 0.014f
    } else {
        0f
    }
    val cupShift = assemblyOffset * u * 0.045f - clampPulse

    // Headband arc
    val bandRadius = u * 0.28f
    val bandTopLeft = Offset(cx - bandRadius, cy - bandRadius - u * 0.04f)
    val bandSize = Size(bandRadius * 2f, bandRadius * 2f)
    drawArc(
        color = primaryInk,
        startAngle = 192f,
        sweepAngle = 156f,
        useCenter = false,
        topLeft = bandTopLeft,
        size = bandSize,
        style = bandOuterStroke,
    )
    drawArc(
        color = bodyFill,
        startAngle = 202f,
        sweepAngle = 136f,
        useCenter = false,
        topLeft = bandTopLeft,
        size = bandSize,
        style = stroke,
    )

    // Yoke connectors
    val cupTopY = cy + u * 0.01f
    val cupWidth = u * 0.145f
    val cupHeight = u * 0.27f
    val leftCupX = cx - u * 0.30f - cupShift
    val rightCupX = cx + u * 0.30f + cupShift - cupWidth

    drawLine(
        color = primaryInk,
        start = Offset(cx - bandRadius * 0.96f, cy - u * 0.08f),
        end = Offset(leftCupX + cupWidth * 0.45f, cupTopY + u * 0.02f),
        strokeWidth = u * 0.034f,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = primaryInk,
        start = Offset(cx + bandRadius * 0.96f, cy - u * 0.08f),
        end = Offset(rightCupX + cupWidth * 0.55f, cupTopY + u * 0.02f),
        strokeWidth = u * 0.034f,
        cap = StrokeCap.Round,
    )

    // Left earcup & cushion
    drawRoundRect(
        color = bodyFill,
        topLeft = Offset(leftCupX, cupTopY),
        size = Size(cupWidth, cupHeight),
        cornerRadius = CornerRadius(u * 0.072f, u * 0.072f),
    )
    drawRoundRect(
        color = primaryInk,
        topLeft = Offset(leftCupX, cupTopY),
        size = Size(cupWidth, cupHeight),
        cornerRadius = CornerRadius(u * 0.072f, u * 0.072f),
        style = stroke,
    )
    drawRoundRect(
        color = bodySecondaryFill,
        topLeft = Offset(leftCupX + cupWidth * 0.56f, cupTopY + u * 0.03f),
        size = Size(u * 0.068f, cupHeight - u * 0.06f),
        cornerRadius = CornerRadius(u * 0.034f, u * 0.034f),
    )
    drawRoundRect(
        color = primaryInk,
        topLeft = Offset(leftCupX + cupWidth * 0.56f, cupTopY + u * 0.03f),
        size = Size(u * 0.068f, cupHeight - u * 0.06f),
        cornerRadius = CornerRadius(u * 0.034f, u * 0.034f),
        style = scratch.auraInnerStroke.forWidth(u * 0.020f),
    )

    // Right earcup & cushion
    drawRoundRect(
        color = bodyFill,
        topLeft = Offset(rightCupX, cupTopY),
        size = Size(cupWidth, cupHeight),
        cornerRadius = CornerRadius(u * 0.072f, u * 0.072f),
    )
    drawRoundRect(
        color = primaryInk,
        topLeft = Offset(rightCupX, cupTopY),
        size = Size(cupWidth, cupHeight),
        cornerRadius = CornerRadius(u * 0.072f, u * 0.072f),
        style = stroke,
    )
    drawRoundRect(
        color = bodySecondaryFill,
        topLeft = Offset(rightCupX - u * 0.004f, cupTopY + u * 0.03f),
        size = Size(u * 0.068f, cupHeight - u * 0.06f),
        cornerRadius = CornerRadius(u * 0.034f, u * 0.034f),
    )
    drawRoundRect(
        color = primaryInk,
        topLeft = Offset(rightCupX - u * 0.004f, cupTopY + u * 0.03f),
        size = Size(u * 0.068f, cupHeight - u * 0.06f),
        cornerRadius = CornerRadius(u * 0.034f, u * 0.034f),
        style = scratch.auraInnerStroke.forWidth(u * 0.020f),
    )

    // Accent bars on outer earcups
    drawLine(
        color = accentFill,
        start = Offset(leftCupX + u * 0.042f, cupTopY + u * 0.08f),
        end = Offset(leftCupX + u * 0.042f, cupTopY + cupHeight - u * 0.08f),
        strokeWidth = u * 0.024f,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = accentFill,
        start = Offset(rightCupX + cupWidth - u * 0.042f, cupTopY + u * 0.08f),
        end = Offset(rightCupX + cupWidth - u * 0.042f, cupTopY + cupHeight - u * 0.08f),
        strokeWidth = u * 0.024f,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawSpeaker(
    pulseProgress: Float,
    isAnimating: Boolean,
    primaryInk: Color,
    bodyFill: Color,
    bodySecondaryFill: Color,
    accentFill: Color,
    scratch: IllustrationCanvasScratch,
) {
    val u = min(size.width, size.height)
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val stroke = scratch.primaryStroke.forWidth(u * 0.032f)
    val detailStroke = scratch.secondaryStroke.forWidth(u * 0.022f)

    val wavePulse = if (isAnimating) {
        0.5f - 0.5f * cos(pulseProgress * 2f * PI_F)
    } else {
        0.5f
    }

    // Speaker housing
    val boxW = u * 0.48f
    val boxH = u * 0.64f
    val boxLeft = cx - boxW * 0.5f
    val boxTop = cy - boxH * 0.5f
    drawRoundRect(
        color = bodyFill,
        topLeft = Offset(boxLeft, boxTop),
        size = Size(boxW, boxH),
        cornerRadius = CornerRadius(u * 0.14f, u * 0.14f),
    )
    drawRoundRect(
        color = primaryInk,
        topLeft = Offset(boxLeft, boxTop),
        size = Size(boxW, boxH),
        cornerRadius = CornerRadius(u * 0.14f, u * 0.14f),
        style = stroke,
    )

    // Top tweeter
    val tweeterCenter = Offset(cx, cy - u * 0.17f)
    drawCircle(
        color = bodySecondaryFill,
        radius = u * 0.062f,
        center = tweeterCenter,
    )
    drawCircle(
        color = primaryInk,
        radius = u * 0.062f,
        center = tweeterCenter,
        style = detailStroke,
    )
    drawCircle(
        color = accentFill,
        radius = u * 0.022f,
        center = tweeterCenter,
    )

    // Main woofer cone
    val wooferCenter = Offset(cx, cy + u * 0.09f)
    drawCircle(
        color = bodySecondaryFill,
        radius = u * 0.155f,
        center = wooferCenter,
    )
    drawCircle(
        color = primaryInk,
        radius = u * 0.155f,
        center = wooferCenter,
        style = stroke,
    )
    drawCircle(
        color = accentFill.copy(alpha = 0.72f),
        radius = u * (0.102f + 0.008f * wavePulse),
        center = wooferCenter,
        style = detailStroke,
    )
    drawCircle(
        color = accentFill,
        radius = u * 0.044f,
        center = wooferCenter,
    )

    // Concentric lateral sound arcs
    val innerR = u * (0.31f + 0.014f * wavePulse)
    val outerR = u * (0.38f + 0.020f * wavePulse)
    val arcStroke = scratch.auraInnerStroke.forWidth(u * 0.024f)
    val arcStrokeOuter = scratch.auraOuterStroke.forWidth(u * 0.018f)

    // Right arcs
    drawArc(
        color = accentFill.copy(alpha = 0.75f),
        startAngle = -32f,
        sweepAngle = 64f,
        useCenter = false,
        topLeft = Offset(cx - innerR, cy - innerR),
        size = Size(innerR * 2f, innerR * 2f),
        style = arcStroke,
    )
    drawArc(
        color = accentFill.copy(alpha = 0.42f),
        startAngle = -28f,
        sweepAngle = 56f,
        useCenter = false,
        topLeft = Offset(cx - outerR, cy - outerR),
        size = Size(outerR * 2f, outerR * 2f),
        style = arcStrokeOuter,
    )

    // Left arcs
    drawArc(
        color = accentFill.copy(alpha = 0.75f),
        startAngle = 148f,
        sweepAngle = 64f,
        useCenter = false,
        topLeft = Offset(cx - innerR, cy - innerR),
        size = Size(innerR * 2f, innerR * 2f),
        style = arcStroke,
    )
    drawArc(
        color = accentFill.copy(alpha = 0.42f),
        startAngle = 152f,
        sweepAngle = 56f,
        useCenter = false,
        topLeft = Offset(cx - outerR, cy - outerR),
        size = Size(outerR * 2f, outerR * 2f),
        style = arcStrokeOuter,
    )
}

private fun DrawScope.drawNeckband(
    budLift: Float,
    assemblyOffset: Float,
    primaryInk: Color,
    bodyFill: Color,
    bodySecondaryFill: Color,
    accentFill: Color,
    scratch: IllustrationCanvasScratch,
) {
    val u = min(size.width, size.height)
    val cx = size.width * 0.5f
    val cy = size.height * 0.48f
    val collarStroke = scratch.primaryStroke.forWidth(u * 0.068f)
    val innerStroke = scratch.secondaryStroke.forWidth(u * 0.028f)
    val podStroke = scratch.auraInnerStroke.forWidth(u * 0.024f)

    // Neckband horseshoe arc
    val collarR = u * 0.30f
    drawArc(
        color = primaryInk,
        startAngle = 140f,
        sweepAngle = 260f,
        useCenter = false,
        topLeft = Offset(cx - collarR, cy - collarR),
        size = Size(collarR * 2f, collarR * 2f),
        style = collarStroke,
    )
    drawArc(
        color = bodyFill,
        startAngle = 146f,
        sweepAngle = 248f,
        useCenter = false,
        topLeft = Offset(cx - collarR, cy - collarR),
        size = Size(collarR * 2f, collarR * 2f),
        style = innerStroke,
    )

    // Tethered cables using pre-allocated Path
    val budDrop = (budLift * 0.05f + assemblyOffset * 0.04f) * u
    val leftTipX = cx - u * 0.22f
    val rightTipX = cx + u * 0.22f
    val tipY = cy + u * 0.19f
    val leftBudX = cx - u * 0.11f
    val rightBudX = cx + u * 0.11f
    val budY = cy + u * 0.29f - budDrop

    val cablePath = scratch.primaryPath
    cablePath.reset()
    cablePath.moveTo(leftTipX, tipY)
    cablePath.cubicTo(
        leftTipX - u * 0.03f,
        tipY + u * 0.11f,
        leftBudX - u * 0.04f,
        budY + u * 0.07f,
        leftBudX,
        budY,
    )
    cablePath.moveTo(rightTipX, tipY)
    cablePath.cubicTo(
        rightTipX + u * 0.03f,
        tipY + u * 0.11f,
        rightBudX + u * 0.04f,
        budY + u * 0.07f,
        rightBudX,
        budY,
    )
    drawPath(
        path = cablePath,
        color = primaryInk,
        style = scratch.auraOuterStroke.forWidth(u * 0.022f),
    )

    // Left & right earbuds
    drawCircle(
        color = bodySecondaryFill,
        radius = u * 0.058f,
        center = Offset(leftBudX, budY),
    )
    drawCircle(
        color = primaryInk,
        radius = u * 0.058f,
        center = Offset(leftBudX, budY),
        style = podStroke,
    )
    drawCircle(
        color = accentFill,
        radius = u * 0.022f,
        center = Offset(leftBudX + u * 0.022f, budY - u * 0.012f),
    )

    drawCircle(
        color = bodySecondaryFill,
        radius = u * 0.058f,
        center = Offset(rightBudX, budY),
    )
    drawCircle(
        color = primaryInk,
        radius = u * 0.058f,
        center = Offset(rightBudX, budY),
        style = podStroke,
    )
    drawCircle(
        color = accentFill,
        radius = u * 0.022f,
        center = Offset(rightBudX - u * 0.022f, budY - u * 0.012f),
    )
}

private fun DrawScope.drawCarAudio(
    pulseProgress: Float,
    isAnimating: Boolean,
    primaryInk: Color,
    bodyFill: Color,
    bodySecondaryFill: Color,
    accentFill: Color,
    scratch: IllustrationCanvasScratch,
) {
    val u = min(size.width, size.height)
    val cx = size.width * 0.5f
    val cy = size.height * 0.56f
    val stroke = scratch.primaryStroke.forWidth(u * 0.030f)

    // Audio wave bars above cabin
    val waveShift = if (isAnimating) {
        sin(pulseProgress * 2f * PI_F) * u * 0.012f
    } else {
        0f
    }
    val waveStroke = scratch.secondaryStroke.forWidth(u * 0.024f)
    drawArc(
        color = accentFill.copy(alpha = 0.85f),
        startAngle = 228f,
        sweepAngle = 84f,
        useCenter = false,
        topLeft = Offset(cx - u * 0.14f, cy - u * 0.34f - waveShift),
        size = Size(u * 0.28f, u * 0.18f),
        style = waveStroke,
    )
    drawArc(
        color = accentFill.copy(alpha = 0.45f),
        startAngle = 232f,
        sweepAngle = 76f,
        useCenter = false,
        topLeft = Offset(cx - u * 0.21f, cy - u * 0.41f - waveShift),
        size = Size(u * 0.42f, u * 0.24f),
        style = waveStroke,
    )

    // Cabin / windshield silhouette using pre-allocated Path
    val cabinPath = scratch.primaryPath
    cabinPath.reset()
    cabinPath.moveTo(cx - u * 0.26f, cy - u * 0.02f)
    cabinPath.lineTo(cx - u * 0.19f, cy - u * 0.19f)
    cabinPath.quadraticTo(cx, cy - u * 0.23f, cx + u * 0.19f, cy - u * 0.19f)
    cabinPath.lineTo(cx + u * 0.26f, cy - u * 0.02f)
    cabinPath.close()

    drawPath(path = cabinPath, color = bodySecondaryFill)
    drawPath(path = cabinPath, color = primaryInk, style = stroke)

    // Wheels peeking under body
    val wheelW = u * 0.105f
    val wheelH = u * 0.10f
    drawRoundRect(
        color = primaryInk,
        topLeft = Offset(cx - u * 0.30f, cy + u * 0.14f),
        size = Size(wheelW, wheelH),
        cornerRadius = CornerRadius(u * 0.04f, u * 0.04f),
    )
    drawRoundRect(
        color = primaryInk,
        topLeft = Offset(cx + u * 0.30f - wheelW, cy + u * 0.14f),
        size = Size(wheelW, wheelH),
        cornerRadius = CornerRadius(u * 0.04f, u * 0.04f),
    )

    // Hood / lower body
    val bodyW = u * 0.68f
    val bodyH = u * 0.20f
    val bodyLeft = cx - bodyW * 0.5f
    val bodyTop = cy - u * 0.02f
    drawRoundRect(
        color = bodyFill,
        topLeft = Offset(bodyLeft, bodyTop),
        size = Size(bodyW, bodyH),
        cornerRadius = CornerRadius(u * 0.085f, u * 0.085f),
    )
    drawRoundRect(
        color = primaryInk,
        topLeft = Offset(bodyLeft, bodyTop),
        size = Size(bodyW, bodyH),
        cornerRadius = CornerRadius(u * 0.085f, u * 0.085f),
        style = stroke,
    )

    // Headlights
    drawCircle(
        color = accentFill,
        radius = u * 0.036f,
        center = Offset(cx - u * 0.23f, bodyTop + bodyH * 0.48f),
    )
    drawCircle(
        color = accentFill,
        radius = u * 0.036f,
        center = Offset(cx + u * 0.23f, bodyTop + bodyH * 0.48f),
    )

    // Center grille bars
    val grilleTop = bodyTop + u * 0.055f
    val grilleBottom = bodyTop + bodyH - u * 0.055f
    val grilleStroke = u * 0.022f
    for (i in -1..1) {
        val gx = cx + i * u * 0.055f
        drawLine(
            color = primaryInk,
            start = Offset(gx, grilleTop),
            end = Offset(gx, grilleBottom),
            strokeWidth = grilleStroke,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawHearingAid(
    pulseProgress: Float,
    isAnimating: Boolean,
    primaryInk: Color,
    bodyFill: Color,
    bodySecondaryFill: Color,
    accentFill: Color,
    scratch: IllustrationCanvasScratch,
) {
    val u = min(size.width, size.height)
    val cx = size.width * 0.5f
    val cy = size.height * 0.52f
    val stroke = scratch.primaryStroke.forWidth(u * 0.030f)
    val tubeStroke = scratch.secondaryStroke.forWidth(u * 0.026f)

    // Thin acoustic tube curving from top of BTE shell to ear dome
    val tubePath = scratch.secondaryPath
    tubePath.reset()
    tubePath.moveTo(cx - u * 0.06f, cy - u * 0.22f)
    tubePath.cubicTo(
        cx + u * 0.04f,
        cy - u * 0.34f,
        cx + u * 0.20f,
        cy - u * 0.22f,
        cx + u * 0.14f,
        cy + u * 0.05f,
    )
    drawPath(path = tubePath, color = primaryInk, style = tubeStroke)

    // BTE shell (curved ergonomic bean silhouette)
    val shellPath = scratch.primaryPath
    shellPath.reset()
    shellPath.moveTo(cx - u * 0.06f, cy - u * 0.23f)
    shellPath.cubicTo(
        cx - u * 0.28f,
        cy - u * 0.16f,
        cx - u * 0.29f,
        cy + u * 0.20f,
        cx - u * 0.07f,
        cy + u * 0.26f,
    )
    shellPath.cubicTo(
        cx - u * 0.01f,
        cy + u * 0.28f,
        cx + u * 0.03f,
        cy + u * 0.20f,
        cx - u * 0.04f,
        cy + u * 0.14f,
    )
    shellPath.cubicTo(
        cx - u * 0.14f,
        cy + u * 0.06f,
        cx - u * 0.14f,
        cy - u * 0.09f,
        cx - u * 0.03f,
        cy - u * 0.16f,
    )
    shellPath.cubicTo(
        cx + u * 0.01f,
        cy - u * 0.19f,
        cx - u * 0.01f,
        cy - u * 0.25f,
        cx - u * 0.06f,
        cy - u * 0.23f,
    )
    shellPath.close()

    drawPath(path = shellPath, color = bodyFill)
    drawPath(path = shellPath, color = primaryInk, style = stroke)

    // Control button detail on BTE spine
    drawLine(
        color = accentFill,
        start = Offset(cx - u * 0.185f, cy - u * 0.04f),
        end = Offset(cx - u * 0.185f, cy + u * 0.06f),
        strokeWidth = u * 0.024f,
        cap = StrokeCap.Round,
    )

    // Ear dome
    val domeCenter = Offset(cx + u * 0.13f, cy + u * 0.09f)
    drawOval(
        color = bodySecondaryFill,
        topLeft = Offset(domeCenter.x - u * 0.085f, domeCenter.y - u * 0.068f),
        size = Size(u * 0.17f, u * 0.136f),
    )
    drawOval(
        color = primaryInk,
        topLeft = Offset(domeCenter.x - u * 0.085f, domeCenter.y - u * 0.068f),
        size = Size(u * 0.17f, u * 0.136f),
        style = stroke,
    )
    drawCircle(
        color = accentFill,
        radius = u * 0.026f,
        center = domeCenter,
    )

    // Subtle acoustic aura arcs
    val wavePulse = if (isAnimating) {
        0.5f - 0.5f * cos(pulseProgress * 2f * PI_F)
    } else {
        0.5f
    }
    val waveStroke = scratch.auraInnerStroke.forWidth(u * 0.020f)
    val r1 = u * (0.14f + 0.012f * wavePulse)
    val r2 = u * (0.21f + 0.016f * wavePulse)
    drawArc(
        color = accentFill.copy(alpha = 0.72f),
        startAngle = -35f,
        sweepAngle = 70f,
        useCenter = false,
        topLeft = Offset(domeCenter.x - r1, domeCenter.y - r1),
        size = Size(r1 * 2f, r1 * 2f),
        style = waveStroke,
    )
    drawArc(
        color = accentFill.copy(alpha = 0.40f),
        startAngle = -30f,
        sweepAngle = 60f,
        useCenter = false,
        topLeft = Offset(domeCenter.x - r2, domeCenter.y - r2),
        size = Size(r2 * 2f, r2 * 2f),
        style = waveStroke,
    )
}

private fun DrawScope.drawOtherAudio(
    pulseProgress: Float,
    isAnimating: Boolean,
    isConnected: Boolean,
    primaryInk: Color,
    bodyFill: Color,
    accentFill: Color,
    scratch: IllustrationCanvasScratch,
) {
    val u = min(size.width, size.height)
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val stroke = scratch.primaryStroke.forWidth(u * 0.032f)

    // Rounded squircle badge
    val badgeW = u * 0.66f
    val badgeH = u * 0.54f
    val badgeLeft = cx - badgeW * 0.5f
    val badgeTop = cy - badgeH * 0.5f
    drawRoundRect(
        color = bodyFill,
        topLeft = Offset(badgeLeft, badgeTop),
        size = Size(badgeW, badgeH),
        cornerRadius = CornerRadius(u * 0.16f, u * 0.16f),
    )
    drawRoundRect(
        color = primaryInk,
        topLeft = Offset(badgeLeft, badgeTop),
        size = Size(badgeW, badgeH),
        cornerRadius = CornerRadius(u * 0.16f, u * 0.16f),
        style = stroke,
    )

    // 5 balanced audio waveform bars
    val barWidth = u * 0.044f
    val barGap = u * 0.090f
    for (index in 0..4) {
        val baseFraction = when (index) {
            0, 4 -> 0.13f
            1, 3 -> 0.25f
            else -> 0.34f
        }
        val animDelta = if (isAnimating) {
            sin((pulseProgress * 2f * PI_F) + index * 0.85f) * 0.035f
        } else {
            0f
        }
        val halfH = u * (baseFraction + animDelta) * 0.5f
        val bx = cx + (index - 2) * barGap
        val barColor = if (isConnected && index in 1..3) accentFill else primaryInk
        drawLine(
            color = barColor,
            start = Offset(bx, cy - halfH),
            end = Offset(bx, cy + halfH),
            strokeWidth = barWidth,
            cap = StrokeCap.Round,
        )
    }
}

@Preview(name = "DeviceIllustration Light", showBackground = true)
@Composable
private fun DeviceIllustrationLightPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.LIGHT,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        DeviceIllustrationPreviewContent()
    }
}

@Preview(name = "DeviceIllustration Dark", showBackground = true)
@Composable
private fun DeviceIllustrationDarkPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.DARK,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        DeviceIllustrationPreviewContent()
    }
}

@Preview(name = "DeviceIllustration Large Font", fontScale = 2.0f, showBackground = true)
@Composable
private fun DeviceIllustrationLargeFontPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.LIGHT,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        DeviceIllustrationPreviewContent()
    }
}

@Composable
private fun DeviceIllustrationPreviewContent() {
    Surface(color = MaterialTheme.colorScheme.background) {
        Row(
            modifier = Modifier.padding(SynergySpacing.md),
            horizontalArrangement = Arrangement.spacedBy(SynergySpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(SynergySpacing.xs),
            ) {
                DeviceIllustration(
                    kind = DeviceIllustrationKind.EARBUDS,
                    noiseMode = NoiseMode.NOISE_CANCELLING,
                    isConnected = true,
                    lidOpenFraction = 1f,
                    budLiftFraction = 0.25f,
                )
                Text(
                    text = "Earbuds · ANC",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(SynergySpacing.xs),
            ) {
                DeviceIllustration(
                    kind = DeviceIllustrationKind.SPEAKER,
                    noiseMode = NoiseMode.TRANSPARENCY,
                    isConnected = true,
                )
                Text(
                    text = "Speaker · Transp.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}
