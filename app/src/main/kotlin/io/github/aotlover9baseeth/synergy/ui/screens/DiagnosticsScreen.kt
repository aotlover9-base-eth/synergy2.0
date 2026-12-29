package io.github.aotlover9baseeth.synergy.ui.screens

import android.content.Intent
import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import io.github.aotlover9baseeth.synergy.bluetooth.DiagnosticLevel
import io.github.aotlover9baseeth.synergy.bluetooth.DiagnosticLogEntry
import io.github.aotlover9baseeth.synergy.designsystem.components.EmptyState
import io.github.aotlover9baseeth.synergy.designsystem.icons.SynergyIcons
import io.github.aotlover9baseeth.synergy.designsystem.illustrations.DeviceIllustration
import io.github.aotlover9baseeth.synergy.designsystem.illustrations.DeviceIllustrationKind
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyColorSource
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyMotion
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyTheme
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyThemeMode
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val CONNECT_POPUP_AUTO_DISMISS_MS: Long = SynergyMotion.RADAR_SWEEP_DURATION_MS * 2L
private val MAC_REDACTION_REGEX = Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")

/**
 * Hidden Diagnostics screen (opened by long-pressing Version in Settings) showing level filter
 * chips, a monospace list of redacted protocol frames/logs, a Clear button, and a Share button
 * using [Intent.ACTION_SEND] (`text/plain`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    logs: List<DiagnosticLogEntry>,
    selectedLevel: DiagnosticLevel?,
    onSelectLevel: (DiagnosticLevel?) -> Unit,
    onClearLogs: () -> Unit,
    redactedReportText: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val displayedLogs = remember(logs, selectedLevel) {
        if (selectedLevel == null) {
            logs
        } else {
            logs.filter { it.level.ordinal >= selectedLevel.ordinal }
        }
    }
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }

    val shareDiagnosticsReport = {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Synergy Diagnostics Report (Redacted)")
            putExtra(Intent.EXTRA_TEXT, redactedReportText)
        }
        val chooser = Intent.createChooser(sendIntent, "Share redacted diagnostics")
        runCatching { context.startActivity(chooser) }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Diagnostics",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Redacted local protocol log",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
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
                actions = {
                    IconButton(
                        onClick = onClearLogs,
                        enabled = logs.isNotEmpty(),
                        modifier = Modifier.defaultMinSize(
                            minWidth = SynergyTheme.spacing.minTouchTarget,
                            minHeight = SynergyTheme.spacing.minTouchTarget,
                        ),
                    ) {
                        Icon(
                            painter = painterResource(SynergyIcons.Delete),
                            contentDescription = "Clear logs",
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(
                    horizontal = SynergyTheme.spacing.screenMargin,
                    vertical = SynergyTheme.spacing.xs,
                ),
                horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
            ) {
                item(key = "level_all") {
                    FilterChip(
                        selected = selectedLevel == null,
                        onClick = { onSelectLevel(null) },
                        label = { Text(text = "All") },
                        modifier = Modifier.defaultMinSize(
                            minHeight = SynergyTheme.spacing.minTouchTarget,
                        ),
                    )
                }
                items(
                    items = DiagnosticLevel.entries,
                    key = { it.name },
                ) { level ->
                    FilterChip(
                        selected = selectedLevel == level,
                        onClick = {
                            onSelectLevel(if (selectedLevel == level) null else level)
                        },
                        label = { Text(text = diagnosticLevelLabel(level)) },
                        modifier = Modifier.defaultMinSize(
                            minHeight = SynergyTheme.spacing.minTouchTarget,
                        ),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = SynergyTheme.spacing.screenMargin,
                        vertical = SynergyTheme.spacing.xs,
                    ),
                horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
            ) {
                OutlinedButton(
                    onClick = onClearLogs,
                    enabled = logs.isNotEmpty(),
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                ) {
                    Icon(
                        painter = painterResource(SynergyIcons.Delete),
                        contentDescription = null,
                        modifier = Modifier.size(SynergyTheme.spacing.screenMargin),
                    )
                    Spacer(modifier = Modifier.width(SynergyTheme.spacing.xs))
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                Button(
                    onClick = { shareDiagnosticsReport() },
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                ) {
                    Icon(
                        painter = painterResource(SynergyIcons.Upload),
                        contentDescription = null,
                        modifier = Modifier.size(SynergyTheme.spacing.screenMargin),
                    )
                    Spacer(modifier = Modifier.width(SynergyTheme.spacing.xs))
                    Text(
                        text = "Share",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            if (displayedLogs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = SynergyTheme.spacing.screenMargin),
                    contentAlignment = Alignment.Center,
                ) {
                    EmptyState(
                        title = "No diagnostic logs",
                        body = "Redacted Bluetooth session events and protocol frames appear here when active.",
                        iconRes = SynergyIcons.Bug,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        horizontal = SynergyTheme.spacing.screenMargin,
                        vertical = SynergyTheme.spacing.sm,
                    ),
                    verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                ) {
                    items(
                        items = displayedLogs,
                        key = { entry ->
                            "${entry.timestampEpochMs}_${entry.level.name}_${entry.tag}_${entry.message.hashCode()}"
                        },
                    ) { entry ->
                        DiagnosticLogCard(
                            entry = entry,
                            formattedTime = timeFormatter.format(Date(entry.timestampEpochMs)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticLogCard(
    entry: DiagnosticLogEntry,
    formattedTime: String,
) {
    val (badgeContainer, badgeContent) = diagnosticLevelColors(entry.level)
    val sanitizedMessage = remember(entry.message) {
        entry.message.replace(MAC_REDACTION_REGEX, "[REDACTED_MAC]")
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
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(SynergyTheme.radii.pill),
                    color = badgeContainer,
                    contentColor = badgeContent,
                ) {
                    Text(
                        text = entry.level.name,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(
                            horizontal = SynergyTheme.spacing.xs,
                            vertical = SynergyTheme.spacing.xxs,
                        ),
                    )
                }
                Text(
                    text = formattedTime,
                    style = SynergyTheme.textStyles.monoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = entry.tag,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (entry.deviceId != null) {
                    Text(
                        text = "[${entry.deviceId}]",
                        style = SynergyTheme.textStyles.monoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = sanitizedMessage,
                style = SynergyTheme.textStyles.monoSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/**
 * Animated bottom Connect Pop-up card (§9 #10) featuring expressive overshoot entrance,
 * assembling [DeviceIllustration] sub-parts, velocity-aware horizontal/vertical swipe-to-dismiss,
 * and automatic timeout dismissal.
 */
@Composable
fun ConnectPopupCard(
    deviceName: String,
    kind: DeviceIllustrationKind,
    noiseMode: NoiseMode?,
    batterySummary: String,
    visible: Boolean,
    onOpenDevice: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val latestOnDismiss by rememberUpdatedState(onDismiss)

    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var isAssembled by remember { mutableStateOf(false) }

    val dismissDistancePx = with(density) { (SynergyTheme.spacing.xl * 3).toPx() }
    val dismissVelocityPxPerSec = with(density) { (SynergyTheme.spacing.xl * 16).toPx() }
    val maxUpwardPullPx = with(density) { SynergyTheme.spacing.lg.toPx() }
    val offscreenDistancePx = with(density) { (SynergyTheme.spacing.xl * 12).toPx() }

    val snapBackSpec = SynergyMotion.spatialDefault<Float>()
    val dismissSpec = SynergyMotion.spatialFast<Float>()

    LaunchedEffect(visible) {
        if (visible) {
            offsetX.snapTo(0f)
            offsetY.snapTo(0f)
            isDragging = false
            isAssembled = false
            withFrameNanos { }
            isAssembled = true
        } else {
            isAssembled = false
            isDragging = false
        }
    }

    LaunchedEffect(visible, isDragging) {
        if (visible && !isDragging) {
            delay(CONNECT_POPUP_AUTO_DISMISS_MS)
            latestOnDismiss()
        }
    }

    AnimatedVisibility(
        visible = visible,
        modifier = modifier.fillMaxWidth(),
        enter = slideInVertically(animationSpec = SynergyMotion.spatialDefault()) { it } +
            fadeIn(animationSpec = SynergyMotion.effectsFast()),
        exit = slideOutVertically(animationSpec = SynergyMotion.spatialFast()) { it } +
            fadeOut(animationSpec = SynergyMotion.effectsFast()),
    ) {
        val dragFraction = maxOf(
            abs(offsetX.value) / dismissDistancePx,
            offsetY.value.coerceAtLeast(0f) / dismissDistancePx,
        ).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(SynergyTheme.spacing.screenMargin)
                .pointerInput(dismissDistancePx, dismissVelocityPxPerSec) {
                    val velocityTracker = VelocityTracker()
                    detectDragGestures(
                        onDragStart = {
                            isDragging = true
                            velocityTracker.resetTracking()
                        },
                        onDragEnd = {
                            isDragging = false
                            val velocity = velocityTracker.calculateVelocity()
                            val shouldDismissHorizontal =
                                abs(offsetX.value) > dismissDistancePx ||
                                    abs(velocity.x) > dismissVelocityPxPerSec
                            val shouldDismissDown =
                                offsetY.value > dismissDistancePx ||
                                    velocity.y > dismissVelocityPxPerSec

                            when {
                                shouldDismissHorizontal -> {
                                    val direction = when {
                                        abs(offsetX.value) > 1f -> if (offsetX.value >= 0f) 1f else -1f
                                        velocity.x >= 0f -> 1f
                                        else -> -1f
                                    }
                                    scope.launch {
                                        offsetX.animateTo(
                                            targetValue = direction * offscreenDistancePx,
                                            animationSpec = dismissSpec,
                                        )
                                        latestOnDismiss()
                                    }
                                }

                                shouldDismissDown -> {
                                    scope.launch {
                                        offsetY.animateTo(
                                            targetValue = offscreenDistancePx,
                                            animationSpec = dismissSpec,
                                        )
                                        latestOnDismiss()
                                    }
                                }

                                else -> {
                                    scope.launch { offsetX.animateTo(0f, snapBackSpec) }
                                    scope.launch { offsetY.animateTo(0f, snapBackSpec) }
                                }
                            }
                        },
                        onDragCancel = {
                            isDragging = false
                            scope.launch { offsetX.animateTo(0f, snapBackSpec) }
                            scope.launch { offsetY.animateTo(0f, snapBackSpec) }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            scope.launch {
                                offsetX.snapTo(offsetX.value + dragAmount.x)
                                offsetY.snapTo(
                                    (offsetY.value + dragAmount.y).coerceAtLeast(-maxUpwardPullPx),
                                )
                            }
                        },
                    )
                },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationX = offsetX.value
                        translationY = offsetY.value
                        alpha = 1f - (dragFraction * 0.45f)
                    }
                    .semantics { contentDescription = "Connected device pop-up for $deviceName" },
                onClick = onOpenDevice,
                shape = RoundedCornerShape(SynergyTheme.radii.hero),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(SynergyTheme.spacing.md),
                    verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            modifier = Modifier
                                .width(SynergyTheme.spacing.xl)
                                .height(SynergyTheme.spacing.xxs),
                            shape = RoundedCornerShape(SynergyTheme.radii.pill),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        ) {}
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
                    ) {
                        DeviceIllustration(
                            kind = kind,
                            noiseMode = noiseMode,
                            isConnected = true,
                            isAssembling = !isAssembled,
                            lidOpenFraction = if (isAssembled) 1f else 0.15f,
                            budLiftFraction = if (isAssembled) 0.35f else 0f,
                            modifier = Modifier.size(SynergyTheme.spacing.xl * 2 + SynergyTheme.spacing.md),
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
                        ) {
                            Text(
                                text = "Connected",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = deviceName,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = batterySummary.ifBlank { "Not available" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (noiseMode != null) {
                                PopupNoiseModeBadge(mode = noiseMode)
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.defaultMinSize(
                                minWidth = SynergyTheme.spacing.minTouchTarget,
                                minHeight = SynergyTheme.spacing.minTouchTarget,
                            ),
                        ) {
                            Icon(
                                painter = painterResource(SynergyIcons.Close),
                                contentDescription = "Dismiss pop-up",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Swipe to dismiss",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FilledTonalButton(
                            onClick = onOpenDevice,
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(
                                minHeight = SynergyTheme.spacing.minTouchTarget,
                            ),
                        ) {
                            Text(
                                text = "Open controls",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PopupNoiseModeBadge(mode: NoiseMode) {
    val semantic = SynergyTheme.semanticColors
    val (container, content, label) = when (mode) {
        NoiseMode.NOISE_CANCELLING -> Triple(semantic.anc, semantic.onAnc, "Noise cancelling")
        NoiseMode.OFF -> Triple(semantic.normal, semantic.onNormal, "Normal")
        NoiseMode.TRANSPARENCY -> Triple(semantic.transparency, semantic.onTransparency, "Transparency")
        NoiseMode.ADAPTIVE -> Triple(semantic.adaptive, semantic.onAdaptive, "Adaptive")
    }

    Surface(
        shape = RoundedCornerShape(SynergyTheme.radii.pill),
        color = container,
        contentColor = content,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(
                horizontal = SynergyTheme.spacing.sm,
                vertical = SynergyTheme.spacing.xxs,
            ),
        )
    }
}

@Composable
private fun diagnosticLevelColors(level: DiagnosticLevel): Pair<Color, Color> {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = SynergyTheme.semanticColors
    return when (level) {
        DiagnosticLevel.DEBUG -> colorScheme.surfaceContainerHigh to colorScheme.onSurfaceVariant
        DiagnosticLevel.INFO -> colorScheme.primaryContainer to colorScheme.onPrimaryContainer
        DiagnosticLevel.WARN -> semantic.warning to semantic.onWarning
        DiagnosticLevel.ERROR -> colorScheme.errorContainer to colorScheme.onErrorContainer
    }
}

private fun diagnosticLevelLabel(level: DiagnosticLevel): String = when (level) {
    DiagnosticLevel.DEBUG -> "Debug"
    DiagnosticLevel.INFO -> "Info"
    DiagnosticLevel.WARN -> "Warn"
    DiagnosticLevel.ERROR -> "Error"
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "200% Font", fontScale = 2.0f, showBackground = true)
@Composable
private fun DiagnosticsScreenPreview() {
    val sampleLogs = listOf(
        DiagnosticLogEntry(
            timestampEpochMs = 1_767_000_010_000L,
            level = DiagnosticLevel.DEBUG,
            tag = "RedmiProtocol",
            message = "RX FD 04 00 78 52 4E 36 (device=XX:XX:XX:XX:41:2B)",
            deviceId = "demo_redmi_buds_6",
        ),
        DiagnosticLogEntry(
            timestampEpochMs = 1_767_000_015_250L,
            level = DiagnosticLevel.INFO,
            tag = "Session",
            message = "NoiseMode updated to NOISE_CANCELLING",
            deviceId = "demo_redmi_buds_6",
        ),
        DiagnosticLogEntry(
            timestampEpochMs = 1_767_000_021_900L,
            level = DiagnosticLevel.WARN,
            tag = "GattTransport",
            message = "Command timed out waiting for ACK; rolled back state",
            deviceId = "demo_galaxy_buds2",
        ),
    )
    SynergyTheme(
        themeMode = SynergyThemeMode.DARK,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        DiagnosticsScreen(
            logs = sampleLogs,
            selectedLevel = null,
            onSelectLevel = {},
            onClearLogs = {},
            redactedReportText = "Synergy Diagnostics Report (Redacted)",
            onBack = {},
        )
    }
}

@Preview(name = "Connect Pop-up Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ConnectPopupCardPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.DARK,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            ConnectPopupCard(
                deviceName = "Redmi Buds 6",
                kind = DeviceIllustrationKind.EARBUDS,
                noiseMode = NoiseMode.NOISE_CANCELLING,
                batterySummary = "Left 82% · Right 78% · Case 54%",
                visible = true,
                onOpenDevice = {},
                onDismiss = {},
            )
        }
    }
}
