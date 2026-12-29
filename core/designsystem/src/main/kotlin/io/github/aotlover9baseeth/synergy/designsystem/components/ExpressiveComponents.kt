package io.github.aotlover9baseeth.synergy.designsystem.components

import android.content.res.Configuration
import android.graphics.Matrix as AndroidMatrix
import android.graphics.Path as AndroidPath
import android.graphics.RectF as AndroidRectF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.toPath
import io.github.aotlover9baseeth.synergy.designsystem.icons.SynergyIcons
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyColorSource
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyMotion
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyRadii
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergySpacing
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyTheme
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyThemeMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.isActive

private const val EQ_NEIGHBOR_YIELD_FACTOR = 0.15f
private const val EQ_WAVE_SAMPLE_COUNT = 48
private const val RADAR_RING_COUNT = 3
private const val BURST_PARTICLE_COUNT = 12
private const val FULL_CIRCLE_DEGREES = 360f
private const val TWO_PI = (2.0 * PI).toFloat()

private class EqPlotMetrics {
    var left: Float = 0f
    var top: Float = 0f
    var right: Float = 0f
    var bottom: Float = 0f

    val width: Float get() = (right - left).coerceAtLeast(1f)
    val height: Float get() = (bottom - top).coerceAtLeast(1f)
}

@Composable
fun EqCurveEditor(
    bandsHz: List<Int>,
    gainsDb: List<Float>,
    rangeDb: ClosedFloatingPointRange<Float> = -12f..12f,
    interactive: Boolean = true,
    bypassed: Boolean = false,
    isAudioPlaying: Boolean = false,
    useRealSpectrum: Boolean = false,
    spectrumLevels: List<Float> = emptyList(),
    onBandChange: (Int, Float) -> Unit,
    onDragFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val safeMinDb = rangeDb.start
    val safeMaxDb = if (rangeDb.endInclusive > safeMinDb) rangeDb.endInclusive else safeMinDb + 1f
    val midDb = (safeMinDb + safeMaxDb) / 2f
    val bandCount = min(bandsHz.size, gainsDb.size)

    val isReducedMotion = SynergyMotion.isReducedMotion()
    val hapticsEnabled = SynergyTheme.hapticsEnabled
    val hapticFeedback = LocalHapticFeedback.current
    val density = LocalDensity.current
    val fontScale = density.fontScale

    val colorScheme = MaterialTheme.colorScheme
    val monoStyle = SynergyTheme.textStyles.monoSmall
    val textMeasurer = rememberTextMeasurer()

    val fullDbTicks = remember(safeMinDb, midDb, safeMaxDb) {
        listOf(
            safeMaxDb,
            (safeMaxDb + midDb) / 2f,
            midDb,
            (safeMinDb + midDb) / 2f,
            safeMinDb,
        )
    }
    val compactDbTicks = remember(safeMinDb, midDb, safeMaxDb) {
        listOf(safeMaxDb, midDb, safeMinDb)
    }
    val activeDbTicks = if (fontScale > 1.4f) compactDbTicks else fullDbTicks

    val labelColor = colorScheme.onSurfaceVariant
    val dbLabelLayouts = remember(activeDbTicks, monoStyle, labelColor, density, fontScale) {
        activeDbTicks.map { value ->
            textMeasurer.measure(
                text = formatDbTick(value),
                style = monoStyle.copy(color = labelColor),
                maxLines = 1,
                softWrap = false,
            )
        }
    }

    val freqLabelLayouts = remember(bandsHz, bandCount, monoStyle, labelColor, density, fontScale) {
        List(bandCount) { index ->
            textMeasurer.measure(
                text = formatFrequencyLabel(
                    hz = bandsHz[index],
                    includeUnit = index == 0 || index == bandCount - 1,
                ),
                style = monoStyle.copy(color = labelColor),
                maxLines = 1,
                softWrap = false,
            )
        }
    }

    var activeBandIndex by remember { mutableStateOf<Int?>(null) }
    var dragDeltaDb by remember { mutableFloatStateOf(0f) }

    val gainSpatialSpec = SynergyMotion.spatialFast<Float>()
    val animatedGainStates: List<State<Float>> = key(bandCount) {
        List(bandCount) { index ->
            val baseGain = gainsDb[index].coerceIn(safeMinDb, safeMaxDb)
            val draggingIndex = activeBandIndex
            val yieldOffset = if (draggingIndex != null && abs(index - draggingIndex) == 1) {
                dragDeltaDb * EQ_NEIGHBOR_YIELD_FACTOR
            } else {
                0f
            }
            val targetGain = (baseGain + yieldOffset).coerceIn(safeMinDb, safeMaxDb)
            animateFloatAsState(
                targetValue = targetGain,
                animationSpec = gainSpatialSpec,
                label = "eqBandGain_$index",
            )
        }
    }

    val wavePhaseState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isAudioPlaying, bypassed, isReducedMotion) {
        if (isAudioPlaying && !bypassed && !isReducedMotion) {
            var lastFrameMs = -1L
            val radiansPerMs = TWO_PI / SynergyMotion.RADAR_SWEEP_DURATION_MS.toFloat()
            while (isActive) {
                withInfiniteAnimationFrameMillis { frameMs ->
                    if (lastFrameMs >= 0L) {
                        val deltaMs = (frameMs - lastFrameMs).coerceIn(0L, 100L)
                        wavePhaseState.floatValue = (wavePhaseState.floatValue + deltaMs * radiansPerMs) % TWO_PI
                    }
                    lastFrameMs = frameMs
                }
            }
        }
    }

    val isInspection = LocalInspectionMode.current
    val waveActivityState = animateFloatAsState(
        targetValue = when {
            bypassed -> 0f
            isAudioPlaying && isReducedMotion -> 0.45f
            isAudioPlaying -> 1f
            isInspection -> 0f
            else -> 0f
        },
        animationSpec = SynergyMotion.effectsSlow(),
        label = "eqWaveActivity",
    )

    val curveColorState = animateColorAsState(
        targetValue = if (bypassed) colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else colorScheme.primary,
        animationSpec = SynergyMotion.effectsFast(),
        label = "eqCurveColor",
    )
    val curveFillColor = if (bypassed) {
        colorScheme.onSurfaceVariant.copy(alpha = 0.10f)
    } else {
        colorScheme.primary.copy(alpha = 0.24f)
    }
    val wavePrimaryColor = if (bypassed) colorScheme.outlineVariant else colorScheme.primary
    val waveSecondaryColor = if (bypassed) colorScheme.outlineVariant else colorScheme.secondary
    val gridColor = colorScheme.outlineVariant.copy(alpha = 0.45f)
    val zeroGridColor = colorScheme.outline.copy(alpha = 0.65f)
    val nodeInnerColor = colorScheme.surfaceContainer

    val plotMetrics = remember { EqPlotMetrics() }
    val wavePath = remember { Path() }
    val waveSecondaryPath = remember { Path() }
    val eqCurvePath = remember { Path() }
    val eqFillPath = remember { Path() }
    val pointX = remember(bandCount) { FloatArray(bandCount) }
    val pointY = remember(bandCount) { FloatArray(bandCount) }
    val dashedEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) }

    val latestGains by rememberUpdatedState(gainsDb)
    val latestOnBandChange by rememberUpdatedState(onBandChange)
    val latestOnDragFinished by rememberUpdatedState(onDragFinished)
    val latestHapticsEnabled by rememberUpdatedState(hapticsEnabled)
    val latestMinDb by rememberUpdatedState(safeMinDb)
    val latestMaxDb by rememberUpdatedState(safeMaxDb)
    val latestSpectrumLevels by rememberUpdatedState(spectrumLevels)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 220.dp)
            .semantics {
                contentDescription = if (bypassed) "Equalizer curve bypassed" else "Equalizer curve"
            },
        shape = RoundedCornerShape(SynergyRadii.cardLg),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 220.dp)
                .padding(horizontal = SynergySpacing.md, vertical = SynergySpacing.sm)
                .pointerInput(interactive, bandCount) {
                    if (!interactive || bandCount <= 0) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val mLeft = plotMetrics.left
                        val mWidth = plotMetrics.width
                        val mTop = plotMetrics.top
                        val mHeight = plotMetrics.height

                        val nearestIndex = if (bandCount == 1) {
                            0
                        } else {
                            val normalizedX = ((down.position.x - mLeft) / mWidth).coerceIn(0f, 1f)
                            (normalizedX * (bandCount - 1)).roundToInt().coerceIn(0, bandCount - 1)
                        }

                        val startGain = latestGains.getOrElse(nearestIndex) { midDb }
                            .coerceIn(latestMinDb, latestMaxDb)
                        activeBandIndex = nearestIndex

                        fun yToDb(y: Float): Float {
                            val fraction = 1f - ((y - mTop) / mHeight).coerceIn(0f, 1f)
                            val rawDb = latestMinDb + fraction * (latestMaxDb - latestMinDb)
                            return ((rawDb * 10f).roundToInt() / 10f).coerceIn(latestMinDb, latestMaxDb)
                        }

                        var currentGain = yToDb(down.position.y)
                        var lastHapticStep = currentGain.roundToInt()
                        dragDeltaDb = currentGain - startGain
                        latestOnBandChange(nearestIndex, currentGain)

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                change.consume()

                                currentGain = yToDb(change.position.y)
                                dragDeltaDb = currentGain - startGain
                                val step = currentGain.roundToInt()
                                if (step != lastHapticStep) {
                                    lastHapticStep = step
                                    if (latestHapticsEnabled) {
                                        hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                                latestOnBandChange(nearestIndex, currentGain)
                            }
                        } finally {
                            activeBandIndex = null
                            dragDeltaDb = 0f
                            latestOnDragFinished()
                        }
                    }
                }
                .drawWithCache {
                    val maxDbWidth = (dbLabelLayouts.maxOfOrNull { it.size.width } ?: 0).toFloat()
                    val maxDbHeight = (dbLabelLayouts.maxOfOrNull { it.size.height } ?: 0).toFloat()
                    val maxFreqHeight = (freqLabelLayouts.maxOfOrNull { it.size.height } ?: 0).toFloat()

                    val axisGapPx = SynergySpacing.xs.toPx()
                    val handleRadiusPx = 6.dp.toPx()
                    val activeHaloRadiusPx = 12.dp.toPx()
                    val curveStrokePx = 3.dp.toPx()
                    val gridStrokePx = 1.dp.toPx()

                    val plotLeft = maxDbWidth + axisGapPx + handleRadiusPx
                    val plotRight = (size.width - handleRadiusPx).coerceAtLeast(plotLeft + 1f)
                    val plotTop = max(maxDbHeight / 2f, activeHaloRadiusPx)
                    val plotBottom = (size.height - maxFreqHeight - axisGapPx - handleRadiusPx)
                        .coerceAtLeast(plotTop + 1f)

                    plotMetrics.left = plotLeft
                    plotMetrics.top = plotTop
                    plotMetrics.right = plotRight
                    plotMetrics.bottom = plotBottom

                    val plotHeight = plotBottom - plotTop
                    val plotWidth = plotRight - plotLeft
                    val dbSpan = safeMaxDb - safeMinDb
                    val zeroY = plotTop + (1f - ((0f.coerceIn(safeMinDb, safeMaxDb) - safeMinDb) / dbSpan)) * plotHeight

                    val wavePrimaryBrush = Brush.verticalGradient(
                        colors = listOf(
                            wavePrimaryColor.copy(alpha = 0.28f),
                            wavePrimaryColor.copy(alpha = 0.02f),
                        ),
                        startY = plotTop,
                        endY = plotBottom,
                    )
                    val waveSecondaryBrush = Brush.verticalGradient(
                        colors = listOf(
                            waveSecondaryColor.copy(alpha = 0.18f),
                            waveSecondaryColor.copy(alpha = 0.01f),
                        ),
                        startY = plotTop,
                        endY = plotBottom,
                    )
                    val curveFillBrush = Brush.verticalGradient(
                        colors = listOf(
                            curveFillColor,
                            curveFillColor.copy(alpha = 0.02f),
                        ),
                        startY = plotTop,
                        endY = plotBottom,
                    )

                    onDrawBehind {
                        // 1. Liquid decorative wave behind the EQ grid and spline
                        val waveActivity = waveActivityState.value
                        if (waveActivity > 0.005f) {
                            val phase = wavePhaseState.floatValue
                            val maxWaveAmp = plotHeight * 0.26f * waveActivity
                            val spectrum = latestSpectrumLevels

                            wavePath.reset()
                            waveSecondaryPath.reset()

                            for (s in 0..EQ_WAVE_SAMPLE_COUNT) {
                                val u = s.toFloat() / EQ_WAVE_SAMPLE_COUNT.toFloat()
                                val x = plotLeft + u * plotWidth
                                val edgeFade = sin(u * PI.toFloat())
                                val spectrumScale = if (useRealSpectrum && spectrum.isNotEmpty()) {
                                    val scaledIdx = u * spectrum.lastIndex.toFloat()
                                    val idx0 = scaledIdx.toInt().coerceIn(0, spectrum.lastIndex)
                                    val idx1 = (idx0 + 1).coerceAtMost(spectrum.lastIndex)
                                    val frac = scaledIdx - idx0
                                    val l0 = spectrum[idx0].coerceIn(0f, 1f)
                                    val l1 = spectrum[idx1].coerceIn(0f, 1f)
                                    0.25f + 0.95f * (l0 + (l1 - l0) * frac)
                                } else {
                                    1f
                                }

                                val primaryWave = (
                                    sin(u * TWO_PI * 2.1f + phase) +
                                        0.45f * cos(u * TWO_PI * 3.6f - phase * 1.35f)
                                    ) * maxWaveAmp * edgeFade * spectrumScale
                                val secondaryWave = (
                                    cos(u * TWO_PI * 1.7f - phase * 0.85f) +
                                        0.4f * sin(u * TWO_PI * 3.1f + phase * 1.15f)
                                    ) * maxWaveAmp * 0.8f * edgeFade * spectrumScale

                                val y1 = (zeroY - primaryWave).coerceIn(plotTop, plotBottom)
                                val y2 = (zeroY - secondaryWave).coerceIn(plotTop, plotBottom)

                                if (s == 0) {
                                    wavePath.moveTo(x, y1)
                                    waveSecondaryPath.moveTo(x, y2)
                                } else {
                                    wavePath.lineTo(x, y1)
                                    waveSecondaryPath.lineTo(x, y2)
                                }
                            }

                            wavePath.lineTo(plotRight, plotBottom)
                            wavePath.lineTo(plotLeft, plotBottom)
                            wavePath.close()

                            waveSecondaryPath.lineTo(plotRight, plotBottom)
                            waveSecondaryPath.lineTo(plotLeft, plotBottom)
                            waveSecondaryPath.close()

                            drawPath(path = waveSecondaryPath, brush = waveSecondaryBrush)
                            drawPath(path = wavePath, brush = wavePrimaryBrush)
                        }

                        // 2. dB grid lines and Y-axis labels
                        for (i in activeDbTicks.indices) {
                            val db = activeDbTicks[i]
                            val y = plotTop + (1f - ((db - safeMinDb) / dbSpan)) * plotHeight
                            val isZero = abs(db) < 0.05f
                            drawLine(
                                color = if (isZero) zeroGridColor else gridColor,
                                start = Offset(plotLeft, y),
                                end = Offset(plotRight, y),
                                strokeWidth = if (isZero) gridStrokePx * 1.3f else gridStrokePx,
                                pathEffect = if (isZero && !bypassed) null else dashedEffect,
                            )

                            val layout: TextLayoutResult = dbLabelLayouts[i]
                            val labelX = (maxDbWidth - layout.size.width.toFloat()).coerceAtLeast(0f)
                            val labelY = (y - layout.size.height / 2f).coerceIn(0f, size.height - layout.size.height)
                            drawText(
                                textLayoutResult = layout,
                                topLeft = Offset(labelX, labelY),
                            )
                        }

                        // 3. Frequency axis labels (non-overlapping)
                        val freqLabelY = plotBottom + axisGapPx
                        var lastDrawnRight = Float.NEGATIVE_INFINITY
                        val lastLayoutWidth = freqLabelLayouts.lastOrNull()?.size?.width?.toFloat() ?: 0f
                        val lastLabelLeft = plotRight - lastLayoutWidth
                        for (i in 0 until bandCount) {
                            val bandX = if (bandCount == 1) {
                                plotLeft + plotWidth / 2f
                            } else {
                                plotLeft + (i.toFloat() / (bandCount - 1).toFloat()) * plotWidth
                            }
                            pointX[i] = bandX

                            val layout = freqLabelLayouts[i]
                            val desiredLeft = when (i) {
                                0 -> plotLeft
                                bandCount - 1 -> plotRight - layout.size.width.toFloat()
                                else -> bandX - layout.size.width / 2f
                            }.coerceIn(plotLeft, (size.width - layout.size.width).coerceAtLeast(plotLeft))

                            val fitsBeforeLast = i == bandCount - 1 ||
                                (desiredLeft + layout.size.width + axisGapPx) <= lastLabelLeft
                            if (desiredLeft >= lastDrawnRight + axisGapPx && fitsBeforeLast) {
                                drawText(
                                    textLayoutResult = layout,
                                    topLeft = Offset(desiredLeft, freqLabelY),
                                )
                                lastDrawnRight = desiredLeft + layout.size.width
                            } else if (i == bandCount - 1 && desiredLeft >= lastDrawnRight + axisGapPx * 0.5f) {
                                drawText(
                                    textLayoutResult = layout,
                                    topLeft = Offset(desiredLeft, freqLabelY),
                                )
                            }
                        }

                        // 4. Smooth Catmull-Rom cubic spline through the bands
                        if (bandCount > 0) {
                            for (i in 0 until bandCount) {
                                val gain = animatedGainStates[i].value.coerceIn(safeMinDb, safeMaxDb)
                                pointY[i] = plotTop + (1f - ((gain - safeMinDb) / dbSpan)) * plotHeight
                            }

                            eqCurvePath.reset()
                            eqFillPath.reset()
                            eqCurvePath.moveTo(pointX[0], pointY[0])
                            eqFillPath.moveTo(pointX[0], pointY[0])

                            for (i in 0 until bandCount - 1) {
                                val p0 = (i - 1).coerceAtLeast(0)
                                val p1 = i
                                val p2 = i + 1
                                val p3 = (i + 2).coerceAtMost(bandCount - 1)

                                val cp1x = pointX[p1] + (pointX[p2] - pointX[p0]) / 6f
                                val cp1y = (pointY[p1] + (pointY[p2] - pointY[p0]) / 6f).coerceIn(plotTop, plotBottom)
                                val cp2x = pointX[p2] - (pointX[p3] - pointX[p1]) / 6f
                                val cp2y = (pointY[p2] - (pointY[p3] - pointY[p1]) / 6f).coerceIn(plotTop, plotBottom)

                                eqCurvePath.cubicTo(cp1x, cp1y, cp2x, cp2y, pointX[p2], pointY[p2])
                                eqFillPath.cubicTo(cp1x, cp1y, cp2x, cp2y, pointX[p2], pointY[p2])
                            }

                            eqFillPath.lineTo(pointX[bandCount - 1], zeroY)
                            eqFillPath.lineTo(pointX[0], zeroY)
                            eqFillPath.close()

                            val curveColor = curveColorState.value
                            drawPath(path = eqFillPath, brush = curveFillBrush)
                            drawPath(
                                path = eqCurvePath,
                                color = curveColor,
                                style = Stroke(
                                    width = curveStrokePx,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )

                            // 5. Draggable band handles
                            val draggingIndex = activeBandIndex
                            for (i in 0 until bandCount) {
                                val center = Offset(pointX[i], pointY[i])
                                val isDraggingThis = draggingIndex == i
                                if (isDraggingThis) {
                                    drawCircle(
                                        color = curveColor.copy(alpha = 0.22f),
                                        radius = activeHaloRadiusPx,
                                        center = center,
                                    )
                                }
                                drawCircle(
                                    color = curveColor,
                                    radius = if (isDraggingThis) handleRadiusPx * 1.25f else handleRadiusPx,
                                    center = center,
                                )
                                drawCircle(
                                    color = nodeInnerColor,
                                    radius = if (isDraggingThis) handleRadiusPx * 0.55f else handleRadiusPx * 0.45f,
                                    center = center,
                                )
                            }
                        }
                    }
                },
        )
    }
}

@Composable
fun PresetChips(
    presets: List<String>,
    selectedPreset: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isReducedMotion = SynergyMotion.isReducedMotion()
    val colorScheme = MaterialTheme.colorScheme
    val spatialFastSpec = SynergyMotion.spatialFast<Float>()
    val dpSpatialFastSpec = SynergyMotion.spatialFast<Dp>()
    val colorSpec = SynergyMotion.effectsFast<Color>()

    LazyRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(SynergySpacing.xs),
        contentPadding = PaddingValues(horizontal = SynergySpacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(items = presets, key = { it }) { preset ->
            val isSelected = preset == selectedPreset
            val interactionSource = remember { MutableInteractionSource() }
            val isPressed by interactionSource.collectIsPressedAsState()

            val cornerRadius by animateDpAsState(
                targetValue = when {
                    isPressed -> SynergyRadii.sm
                    isSelected -> SynergyRadii.segmentSelected
                    else -> SynergyRadii.cardLg
                },
                animationSpec = dpSpatialFastSpec,
                label = "presetCorner_$preset",
            )
            val scaleXState = animateFloatAsState(
                targetValue = when {
                    isPressed -> 0.95f
                    isSelected -> 1.03f
                    else -> 1f
                },
                animationSpec = spatialFastSpec,
                label = "presetScaleX_$preset",
            )
            val scaleYState = animateFloatAsState(
                targetValue = if (isPressed) 0.97f else 1f,
                animationSpec = spatialFastSpec,
                label = "presetScaleY_$preset",
            )
            val containerColor by animateColorAsState(
                targetValue = if (isSelected) {
                    colorScheme.primaryContainer
                } else {
                    colorScheme.surfaceContainerHigh
                },
                animationSpec = colorSpec,
                label = "presetBg_$preset",
            )
            val contentColor by animateColorAsState(
                targetValue = if (isSelected) {
                    colorScheme.onPrimaryContainer
                } else {
                    colorScheme.onSurfaceVariant
                },
                animationSpec = colorSpec,
                label = "presetFg_$preset",
            )
            val borderColor by animateColorAsState(
                targetValue = if (isSelected) {
                    colorScheme.primary.copy(alpha = 0.55f)
                } else {
                    colorScheme.outlineVariant.copy(alpha = 0.55f)
                },
                animationSpec = colorSpec,
                label = "presetBorder_$preset",
            )

            val shape = RoundedCornerShape(cornerRadius.coerceAtLeast(0.dp))
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = SynergySpacing.minTouchTarget)
                    .graphicsLayer {
                        if (!isReducedMotion) {
                            scaleX = scaleXState.value
                            scaleY = scaleYState.value
                        }
                    }
                    .clip(shape)
                    .background(color = containerColor, shape = shape)
                    .border(width = 1.dp, color = borderColor, shape = shape)
                    .semantics {
                        selected = isSelected
                    }
                    .selectable(
                        selected = isSelected,
                        interactionSource = interactionSource,
                        indication = ripple(),
                        role = Role.Tab,
                        onClick = { onSelect(preset) },
                    )
                    .padding(horizontal = SynergySpacing.md, vertical = SynergySpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SynergySpacing.xs),
            ) {
                AnimatedVisibility(
                    visible = isSelected,
                    enter = scaleIn(animationSpec = SynergyMotion.spatialFast()) +
                        fadeIn(animationSpec = SynergyMotion.effectsFast()),
                    exit = scaleOut(animationSpec = SynergyMotion.spatialFast()) +
                        fadeOut(animationSpec = SynergyMotion.effectsFast()),
                ) {
                    Icon(
                        painter = painterResource(id = SynergyIcons.Check),
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = preset,
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Immutable
data class RadarBlip(
    val id: String,
    val label: String,
    val angleDegrees: Float,
    val distanceFraction: Float,
)

@Composable
fun ScanRadar(
    blips: List<RadarBlip>,
    isScanning: Boolean,
    modifier: Modifier = Modifier,
) {
    val isReducedMotion = SynergyMotion.isReducedMotion()
    val isInspection = LocalInspectionMode.current
    val colorScheme = MaterialTheme.colorScheme

    val sweepAngleState = remember { mutableFloatStateOf(if (isInspection) 315f else 0f) }
    LaunchedEffect(isScanning, isReducedMotion) {
        if (isScanning && !isReducedMotion) {
            var lastFrameMs = -1L
            val degreesPerMs = FULL_CIRCLE_DEGREES / SynergyMotion.RADAR_SWEEP_DURATION_MS.toFloat()
            while (isActive) {
                withInfiniteAnimationFrameMillis { frameMs ->
                    if (lastFrameMs >= 0L) {
                        val deltaMs = (frameMs - lastFrameMs).coerceIn(0L, 100L)
                        sweepAngleState.floatValue = (sweepAngleState.floatValue + deltaMs * degreesPerMs) %
                            FULL_CIRCLE_DEGREES
                    }
                    lastFrameMs = frameMs
                }
            }
        }
    }

    val sweepAlphaState = animateFloatAsState(
        targetValue = if (isScanning) 1f else 0f,
        animationSpec = SynergyMotion.effectsDefault(),
        label = "radarSweepAlpha",
    )

    val ringColor = colorScheme.outlineVariant.copy(alpha = 0.6f)
    val emitterColor = colorScheme.primary
    val surfaceColor = colorScheme.surfaceContainer

    BoxWithConstraints(
        modifier = modifier
            .defaultMinSize(minWidth = 220.dp, minHeight = 220.dp)
            .semantics {
                contentDescription = if (isScanning) "Scanning radar active" else "Scanning radar idle"
            },
        contentAlignment = Alignment.Center,
    ) {
        val density = LocalDensity.current
        val fallbackDiameterPx = with(density) { 220.dp.toPx() }
        val widthPx = if (constraints.hasBoundedWidth) {
            constraints.maxWidth.toFloat()
        } else {
            fallbackDiameterPx
        }
        val heightPx = if (constraints.hasBoundedHeight) {
            constraints.maxHeight.toFloat()
        } else {
            widthPx
        }
        val radarDiameterPx = min(widthPx, heightPx).coerceAtLeast(1f)
        val radarDiameterDp = with(density) { radarDiameterPx.toDp() }

        Box(
            modifier = Modifier
                .size(radarDiameterDp)
                .drawWithCache {
                    val radius = size.minDimension / 2f * 0.92f
                    val ringStrokePx = 1.dp.toPx()
                    val centerDotRadiusPx = 6.dp.toPx()
                    val centerHaloRadiusPx = 14.dp.toPx()
                    val sweepBrush = Brush.sweepGradient(
                        0.00f to Color.Transparent,
                        0.76f to Color.Transparent,
                        0.96f to emitterColor.copy(alpha = 0.28f),
                        1.00f to emitterColor.copy(alpha = 0.56f),
                    )

                    onDrawBehind {
                        // Subtle radar disc backdrop
                        drawCircle(
                            color = surfaceColor,
                            radius = radius,
                            center = center,
                        )

                        // Concentric rings
                        for (ring in 1..RADAR_RING_COUNT) {
                            val r = radius * (ring.toFloat() / RADAR_RING_COUNT.toFloat())
                            drawCircle(
                                color = ringColor,
                                radius = r,
                                center = center,
                                style = Stroke(width = ringStrokePx),
                            )
                        }

                        // Subtle crosshairs
                        drawLine(
                            color = ringColor.copy(alpha = 0.45f),
                            start = Offset(center.x - radius, center.y),
                            end = Offset(center.x + radius, center.y),
                            strokeWidth = ringStrokePx,
                        )
                        drawLine(
                            color = ringColor.copy(alpha = 0.45f),
                            start = Offset(center.x, center.y - radius),
                            end = Offset(center.x, center.y + radius),
                            strokeWidth = ringStrokePx,
                        )

                        // Rotating sweep sector (or static calm indicator when reduced motion is enabled)
                        val sweepAlpha = sweepAlphaState.value
                        if (sweepAlpha > 0.01f) {
                            if (isReducedMotion) {
                                drawCircle(
                                    color = emitterColor.copy(alpha = 0.12f * sweepAlpha),
                                    radius = radius,
                                    center = center,
                                )
                            } else {
                                rotate(degrees = sweepAngleState.floatValue, pivot = center) {
                                    drawCircle(
                                        brush = sweepBrush,
                                        radius = radius,
                                        center = center,
                                        alpha = sweepAlpha,
                                    )
                                    drawLine(
                                        color = emitterColor.copy(alpha = 0.85f * sweepAlpha),
                                        start = center,
                                        end = Offset(center.x + radius, center.y),
                                        strokeWidth = ringStrokePx * 2f,
                                        cap = StrokeCap.Round,
                                    )
                                }
                            }
                        }

                        // Center emitter pulse
                        drawCircle(
                            color = emitterColor.copy(alpha = if (isScanning) 0.2f else 0.1f),
                            radius = centerHaloRadiusPx,
                            center = center,
                        )
                        drawCircle(
                            color = emitterColor,
                            radius = centerDotRadiusPx,
                            center = center,
                        )
                    }
                },
        ) {
            blips.forEach { blip ->
                key(blip.id) {
                    RadarBlipMarker(
                        blip = blip,
                        radarDiameterPx = radarDiameterPx,
                    )
                }
            }
        }
    }
}

@Composable
private fun RadarBlipMarker(
    blip: RadarBlip,
    radarDiameterPx: Float,
) {
    val isInspection = LocalInspectionMode.current
    var appeared by remember { mutableStateOf(isInspection) }
    LaunchedEffect(blip.id) {
        appeared = true
    }

    val colorScheme = MaterialTheme.colorScheme
    val angleRad = blip.angleDegrees * (PI.toFloat() / 180f)
    val clampedDistance = blip.distanceFraction.coerceIn(0.18f, 0.88f)
    val radarRadiusPx = radarDiameterPx / 2f * 0.92f
    val dotCenterX = radarDiameterPx / 2f + cos(angleRad) * radarRadiusPx * clampedDistance
    val dotCenterY = radarDiameterPx / 2f + sin(angleRad) * radarRadiusPx * clampedDistance

    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            AnimatedVisibility(
                visible = appeared,
                enter = scaleIn(animationSpec = SynergyMotion.spatialDefault()) +
                    fadeIn(animationSpec = SynergyMotion.effectsFast()),
                exit = scaleOut(animationSpec = SynergyMotion.spatialFast()) +
                    fadeOut(animationSpec = SynergyMotion.effectsFast()),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(SynergySpacing.xxs),
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primary)
                            .border(2.dp, colorScheme.surface, CircleShape),
                    )
                    Surface(
                        shape = RoundedCornerShape(SynergyRadii.sm),
                        color = colorScheme.surfaceContainerHighest,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    ) {
                        Text(
                            text = blip.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(
                                horizontal = SynergySpacing.xs,
                                vertical = SynergySpacing.xxs,
                            ),
                        )
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val placeable = measurables.firstOrNull()?.measure(
            Constraints(
                minWidth = 0,
                maxWidth = (constraints.maxWidth * 0.65f).roundToInt().coerceAtLeast(1),
                minHeight = 0,
                maxHeight = constraints.maxHeight,
            ),
        )
        layout(constraints.maxWidth, constraints.maxHeight) {
            if (placeable != null) {
                val desiredX = (dotCenterX - placeable.width / 2f).roundToInt()
                val desiredY = (dotCenterY - 6.dp.roundToPx()).roundToInt()
                val clampedX = desiredX.coerceIn(0, (constraints.maxWidth - placeable.width).coerceAtLeast(0))
                val clampedY = desiredY.coerceIn(0, (constraints.maxHeight - placeable.height).coerceAtLeast(0))
                placeable.placeRelative(clampedX, clampedY)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConnectBurst(
    visible: Boolean,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val isReducedMotion = SynergyMotion.isReducedMotion()
    val hapticsEnabled = SynergyTheme.hapticsEnabled
    val hapticFeedback = LocalHapticFeedback.current
    val isInspection = LocalInspectionMode.current

    val latestOnFinished by rememberUpdatedState(onFinished)
    val latestHapticsEnabled by rememberUpdatedState(hapticsEnabled)

    val burstProgress = remember { Animatable(0f) }
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Sunny) }
    val androidPath = remember { AndroidPath() }
    val composePath = remember(androidPath) { androidPath.asComposePath() }
    val pathMatrix = remember { AndroidMatrix() }
    val boundsRect = remember { AndroidRectF() }

    val colorScheme = MaterialTheme.colorScheme
    val secondaryParticleColor = colorScheme.secondary
    val tertiaryParticleColor = colorScheme.tertiary
    val checkColor = when {
        accentColor == colorScheme.primary -> colorScheme.onPrimary
        accentColor == colorScheme.secondary -> colorScheme.onSecondary
        accentColor == colorScheme.tertiary -> colorScheme.onTertiary
        abs(accentColor.luminance() - colorScheme.onSurface.luminance()) >
            abs(accentColor.luminance() - colorScheme.surface.luminance()) -> colorScheme.onSurface
        else -> colorScheme.surface
    }

    LaunchedEffect(visible, isReducedMotion) {
        if (visible) {
            if (latestHapticsEnabled) {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
            }
            if (isReducedMotion) {
                burstProgress.snapTo(1f)
                latestOnFinished()
            } else {
                burstProgress.snapTo(0f)
                burstProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = SynergyMotion.CONNECT_BURST_DURATION_MS,
                        easing = FastOutSlowInEasing,
                    ),
                )
                latestOnFinished()
            }
        } else {
            burstProgress.snapTo(0f)
        }
    }

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 140.dp, minHeight = 140.dp)
            .drawWithCache {
                val minDim = size.minDimension
                val shapeStrokePx = 2.5.dp.toPx()
                val ringStrokePx = 2.dp.toPx()
                val baseParticleRadiusPx = 4.dp.toPx()

                onDrawBehind {
                    val progress = when {
                        isInspection && visible -> 0.72f
                        visible -> burstProgress.value
                        else -> 0f
                    }
                    if (progress <= 0f && !visible) return@onDrawBehind

                    val morphProgress = (progress / 0.75f).coerceIn(0f, 1f)
                    val shapeAlpha = if (progress < 0.82f) {
                        1f
                    } else {
                        (1f - (progress - 0.82f) / 0.18f).coerceIn(0f, 1f)
                    }
                    val shapeScale = 0.48f + 0.52f * morphProgress

                    morph.toPath(progress = morphProgress, path = androidPath)
                    androidPath.computeBounds(boundsRect, true)
                    val maxBoundsDim = max(boundsRect.width(), boundsRect.height()).coerceAtLeast(0.001f)
                    val targetSize = minDim * 0.44f * shapeScale
                    val scale = targetSize / maxBoundsDim

                    pathMatrix.reset()
                    pathMatrix.postTranslate(-boundsRect.centerX(), -boundsRect.centerY())
                    pathMatrix.postScale(scale, scale)
                    pathMatrix.postTranslate(center.x, center.y)
                    androidPath.transform(pathMatrix)

                    drawPath(
                        path = composePath,
                        color = accentColor.copy(alpha = 0.24f * shapeAlpha),
                    )
                    drawPath(
                        path = composePath,
                        color = accentColor.copy(alpha = 0.92f * shapeAlpha),
                        style = Stroke(
                            width = shapeStrokePx,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )

                    // Expanding shockwave ring
                    val ringAlpha = (1f - progress).coerceIn(0f, 1f)
                    if (ringAlpha > 0.01f) {
                        drawCircle(
                            color = accentColor.copy(alpha = 0.42f * ringAlpha),
                            radius = minDim * (0.20f + 0.27f * progress),
                            center = center,
                            style = Stroke(width = ringStrokePx),
                        )
                    }

                    // Radiating particle ring (zero allocations)
                    val particleAlpha = if (progress < 0.65f) {
                        (progress / 0.25f).coerceIn(0f, 1f)
                    } else {
                        (1f - (progress - 0.65f) / 0.35f).coerceIn(0f, 1f)
                    }
                    if (particleAlpha > 0.01f) {
                        val ringRadius = minDim * (0.22f + 0.26f * progress)
                        val dotRadius = baseParticleRadiusPx * (1f - 0.45f * progress)
                        for (i in 0 until BURST_PARTICLE_COUNT) {
                            val angle = (i.toFloat() / BURST_PARTICLE_COUNT.toFloat()) * TWO_PI
                            val px = center.x + cos(angle) * ringRadius
                            val py = center.y + sin(angle) * ringRadius
                            val particleColor = when (i % 3) {
                                0 -> accentColor
                                1 -> secondaryParticleColor
                                else -> tertiaryParticleColor
                            }
                            drawCircle(
                                color = particleColor.copy(alpha = particleAlpha),
                                radius = dotRadius,
                                center = Offset(px, py),
                            )
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (visible) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .graphicsLayer {
                        val checkScale = if (isInspection) {
                            1f
                        } else {
                            (burstProgress.value / 0.45f).coerceIn(0.4f, 1f)
                        }
                        scaleX = checkScale
                        scaleY = checkScale
                    }
                    .clip(CircleShape)
                    .background(accentColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = SynergyIcons.Check),
                    contentDescription = "Connected",
                    tint = checkColor,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

private fun formatDbTick(value: Float): String {
    val rounded = value.roundToInt()
    return when {
        abs(value - rounded) < 0.05f -> if (rounded > 0) "+$rounded" else "$rounded"
        value > 0f -> "+${(value * 10f).roundToInt() / 10f}"
        else -> "${(value * 10f).roundToInt() / 10f}"
    }
}

private fun formatFrequencyLabel(hz: Int, includeUnit: Boolean): String {
    val base = if (hz >= 1000) {
        val whole = hz / 1000
        val tenths = (hz % 1000) / 100
        if (tenths == 0) "${whole}k" else "$whole.${tenths}k"
    } else {
        "$hz"
    }
    return if (includeUnit) "${base}Hz" else base
}

@Composable
private fun ExpressiveComponentsShowcase() {
    val bands = remember { listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000) }
    val gains = remember { listOf(4.5f, 3.0f, 1.0f, -1.5f, -2.0f, 0.5f, 2.5f, 4.0f, 3.0f, 1.5f) }
    val presets = remember { listOf("Flat", "Bass Boost", "Vocal", "Treble", "Acoustic", "Custom") }
    val blips = remember {
        listOf(
            RadarBlip(id = "1", label = "Redmi Buds 6", angleDegrees = -42f, distanceFraction = 0.58f),
            RadarBlip(id = "2", label = "Studio Over-Ear", angleDegrees = 135f, distanceFraction = 0.72f),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(SynergySpacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(SynergySpacing.md),
    ) {
        PresetChips(
            presets = presets,
            selectedPreset = "Bass Boost",
            onSelect = {},
        )
        EqCurveEditor(
            bandsHz = bands,
            gainsDb = gains,
            isAudioPlaying = true,
            useRealSpectrum = true,
            spectrumLevels = listOf(0.8f, 0.65f, 0.5f, 0.35f, 0.6f, 0.75f, 0.5f, 0.4f),
            onBandChange = { _, _ -> },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(SynergySpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScanRadar(
                blips = blips,
                isScanning = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(SynergySpacing.xs))
            ConnectBurst(
                visible = true,
                modifier = Modifier.size(140.dp),
            )
        }
        Spacer(modifier = Modifier.height(SynergySpacing.xs))
    }
}

@Preview(name = "Light", showBackground = true)
@Composable
private fun ExpressiveComponentsLightPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.LIGHT,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        ExpressiveComponentsShowcase()
    }
}

@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ExpressiveComponentsDarkPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.DARK,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        ExpressiveComponentsShowcase()
    }
}

@Preview(name = "Font Scale 2.0x", showBackground = true, fontScale = 2.0f)
@Composable
private fun ExpressiveComponentsLargeFontPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.DARK,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        ExpressiveComponentsShowcase()
    }
}
