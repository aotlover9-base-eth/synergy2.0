package io.github.aotlover9baseeth.synergy.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.media.audiofx.AudioEffect
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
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
import io.github.aotlover9baseeth.synergy.audio.EqBuiltInPresets
import io.github.aotlover9baseeth.synergy.audio.EqPreset
import io.github.aotlover9baseeth.synergy.designsystem.components.EqCurveEditor
import io.github.aotlover9baseeth.synergy.designsystem.components.PresetChips
import io.github.aotlover9baseeth.synergy.designsystem.icons.SynergyIcons
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyColorSource
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyMotion
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyTheme
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyThemeMode
import io.github.aotlover9baseeth.synergy.ui.state.EqEngineTarget
import io.github.aotlover9baseeth.synergy.ui.state.EqualizerUiState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val DISABLED_ALPHA = 0.48f
private const val EFFECT_PERCENT_MAX = 100f
private const val SLIDER_STEP_DB = 0.5f

private enum class JsonDialogMode {
    IMPORT,
    EXPORT,
}

@Immutable
private data class PhoneAudioFxSupport(
    val bassBoostSupported: Boolean,
    val virtualizerSupported: Boolean,
)

/**
 * Full 10-band Equalizer screen supporting both Curve and accessible Slider views,
 * hardware-vs-phone engine separation, stacking protection, custom preset management,
 * JSON import/export, and phone DSP extras.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerScreen(
    uiState: EqualizerUiState,
    onBack: () -> Unit,
    onToggleSliderView: () -> Unit,
    onSelectTarget: (EqEngineTarget) -> Unit,
    onBandChange: (Int, Float) -> Unit,
    onSelectPreset: (EqPreset) -> Unit,
    onToggleBypass: () -> Unit,
    onReset: () -> Unit,
    onSaveCustomPreset: (String) -> Unit,
    onDuplicatePreset: (EqPreset) -> Unit,
    onDeletePreset: (String) -> Unit,
    onExportJson: () -> String,
    onImportJson: (String) -> Unit,
    onPreampChange: (Float) -> Unit,
    onBassBoostChange: (Float) -> Unit,
    onVirtualizerChange: (Float) -> Unit,
    onToggleTestPlayback: () -> Unit,
    onToggleMicVisualizer: () -> Unit,
    onClearDeviceEqForStacking: () -> Unit,
    onDismissMessage: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleSessionZeroFallback: () -> Unit = {},
) {
    var isSliderView by rememberSaveable { mutableStateOf(false) }
    var micVisualizerEnabled by rememberSaveable { mutableStateOf(false) }
    var overflowExpanded by remember { mutableStateOf(false) }
    var showSaveDialog by rememberSaveable { mutableStateOf(false) }
    var showManageSheet by rememberSaveable { mutableStateOf(false) }
    var jsonDialogMode by rememberSaveable { mutableStateOf<JsonDialogMode?>(null) }
    var exportedJsonText by rememberSaveable { mutableStateOf("") }

    var preampSliderDb by remember(uiState.preampDb) { mutableFloatStateOf(uiState.preampDb) }

    val hasDeviceEq = uiState.supportsDeviceEqPresets || uiState.supportsDeviceEqCustom
    val canEditBands = uiState.selectedTarget == EqEngineTarget.PHONE || uiState.supportsDeviceEqCustom
    val visiblePresets = remember(
        uiState.selectedTarget,
        uiState.supportsDeviceEqCustom,
        uiState.builtInPresets,
        uiState.customPresets,
    ) {
        if (uiState.selectedTarget == EqEngineTarget.PHONE || uiState.supportsDeviceEqCustom) {
            uiState.builtInPresets + uiState.customPresets
        } else {
            uiState.builtInPresets
        }
    }

    val fallbackFxSupport = rememberPhoneAudioFxSupport()
    val fxSupport = if (uiState.phoneBackendStatus.isNotEmpty()) {
        PhoneAudioFxSupport(
            bassBoostSupported = uiState.bassBoostSupported,
            virtualizerSupported = uiState.virtualizerSupported,
        )
    } else {
        fallbackFxSupport
    }
    val scrollState = rememberScrollState()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            EqualizerTopBar(
                deviceName = uiState.deviceName,
                isSliderView = isSliderView,
                overflowExpanded = overflowExpanded,
                onBack = onBack,
                onToggleView = {
                    isSliderView = !isSliderView
                    onToggleSliderView()
                },
                onOpenOverflow = { overflowExpanded = true },
                onDismissOverflow = { overflowExpanded = false },
                onOpenImportJson = {
                    overflowExpanded = false
                    jsonDialogMode = JsonDialogMode.IMPORT
                },
                onOpenExportJson = {
                    overflowExpanded = false
                    exportedJsonText = onExportJson()
                    jsonDialogMode = JsonDialogMode.EXPORT
                },
                onOpenManagePresets = {
                    overflowExpanded = false
                    showManageSheet = true
                },
            )
        },
        bottomBar = {
            EqualizerFooterBar(
                isBypassed = uiState.isBypassed,
                canReset = uiState.selectedTarget == EqEngineTarget.PHONE || hasDeviceEq,
                onToggleBypass = onToggleBypass,
                onReset = onReset,
                onOpenSavePreset = { showSaveDialog = true },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(
                    horizontal = SynergyTheme.spacing.screenMargin,
                    vertical = SynergyTheme.spacing.sm,
                ),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
        ) {
            EngineTargetSection(
                selectedTarget = uiState.selectedTarget,
                deviceName = uiState.deviceName,
                hasDeviceEq = hasDeviceEq,
                supportsDeviceEqCustom = uiState.supportsDeviceEqCustom,
                onSelectTarget = onSelectTarget,
            )

            AnimatedVisibility(visible = uiState.stackingWarning) {
                StackingWarningBanner(onSetFlat = onClearDeviceEqForStacking)
            }

            AnimatedVisibility(visible = uiState.errorMessage != null) {
                ErrorMessageBanner(
                    message = uiState.errorMessage.orEmpty(),
                    onDismiss = onDismissMessage,
                )
            }

            EqStatusReadoutRow(
                gainsDb = uiState.gainsDb,
                isBypassed = uiState.isBypassed,
                isSliderView = isSliderView,
                isTestAudioPlaying = uiState.isTestAudioPlaying,
                micVisualizerEnabled = micVisualizerEnabled,
                onToggleMicVisualizer = {
                    micVisualizerEnabled = !micVisualizerEnabled
                    onToggleMicVisualizer()
                },
            )

            val viewSwitchSpec = SynergyMotion.effectsFast<Float>()
            AnimatedContent(
                targetState = isSliderView,
                transitionSpec = {
                    fadeIn(animationSpec = viewSwitchSpec) togetherWith
                        fadeOut(animationSpec = viewSwitchSpec)
                },
                label = "eqViewMode",
            ) { showSliders ->
                if (showSliders) {
                    EqualizerSliderPanel(
                        bandsHz = uiState.bandsHz,
                        gainsDb = uiState.gainsDb,
                        enabled = canEditBands,
                        bypassed = uiState.isBypassed,
                        onBandChange = onBandChange,
                    )
                } else {
                    EqCurveEditor(
                        bandsHz = uiState.bandsHz,
                        gainsDb = uiState.gainsDb,
                        rangeDb = EqBuiltInPresets.MIN_GAIN_DB..EqBuiltInPresets.MAX_GAIN_DB,
                        interactive = canEditBands,
                        bypassed = uiState.isBypassed,
                        isAudioPlaying = uiState.isTestAudioPlaying && !uiState.isBypassed,
                        useRealSpectrum = micVisualizerEnabled,
                        onBandChange = onBandChange,
                    )
                }
            }

            if (uiState.selectedTarget == EqEngineTarget.DEVICE &&
                hasDeviceEq &&
                !uiState.supportsDeviceEqCustom
            ) {
                DevicePresetOnlyNotice()
            }

            PresetSection(
                presets = visiblePresets,
                selectedPresetId = uiState.selectedPresetId,
                onSelectPreset = onSelectPreset,
            )

            if (uiState.selectedTarget == EqEngineTarget.PHONE) {
                PhoneEqExtrasSection(
                    preampDb = preampSliderDb,
                    autoHeadroomEnabled = uiState.autoHeadroomEnabled,
                    bassBoostPercent = uiState.bassBoostPercent,
                    virtualizerPercent = uiState.virtualizerPercent,
                    fxSupport = fxSupport,
                    phoneBackendStatus = uiState.phoneBackendStatus,
                    allowSessionZeroFallback = uiState.allowSessionZeroFallback,
                    isTestAudioPlaying = uiState.isTestAudioPlaying,
                    onPreampChange = { value ->
                        val snapped = snapToStep(value, SLIDER_STEP_DB)
                        preampSliderDb = snapped
                        onPreampChange(snapped)
                    },
                    onBassBoostChange = { value ->
                        val snapped = value.roundToInt().toFloat().coerceIn(0f, EFFECT_PERCENT_MAX)
                        onBassBoostChange(snapped)
                    },
                    onVirtualizerChange = { value ->
                        val snapped = value.roundToInt().toFloat().coerceIn(0f, EFFECT_PERCENT_MAX)
                        onVirtualizerChange(snapped)
                    },
                    onToggleSessionZeroFallback = onToggleSessionZeroFallback,
                    onToggleTestPlayback = onToggleTestPlayback,
                )
            }

            Spacer(modifier = Modifier.height(SynergyTheme.spacing.xs))
        }
    }

    if (showSaveDialog) {
        SaveCustomPresetDialog(
            isDevicePresetOnly = uiState.selectedTarget == EqEngineTarget.DEVICE && !uiState.supportsDeviceEqCustom,
            onDismiss = { showSaveDialog = false },
            onConfirm = { name ->
                onSaveCustomPreset(name)
                showSaveDialog = false
            },
        )
    }

    if (showManageSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val activePreset = (uiState.builtInPresets + uiState.customPresets)
            .firstOrNull { it.id == uiState.selectedPresetId }
        ModalBottomSheet(
            onDismissRequest = { showManageSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            ManageCustomPresetsSheetContent(
                customPresets = uiState.customPresets,
                activeBuiltInPreset = activePreset?.takeIf { it.isBuiltIn },
                onSelectPreset = { preset ->
                    onSelectPreset(preset)
                    showManageSheet = false
                },
                onDuplicatePreset = onDuplicatePreset,
                onDeletePreset = onDeletePreset,
                onClose = { showManageSheet = false },
            )
        }
    }

    val activeJsonMode = jsonDialogMode
    if (activeJsonMode != null) {
        PresetJsonDialog(
            mode = activeJsonMode,
            exportedJson = exportedJsonText.ifEmpty { uiState.lastExportedJson.orEmpty() },
            onSwitchMode = { nextMode ->
                if (nextMode == JsonDialogMode.EXPORT) {
                    exportedJsonText = onExportJson()
                }
                jsonDialogMode = nextMode
            },
            onImportJson = { raw ->
                onImportJson(raw)
                jsonDialogMode = null
            },
            onDismiss = { jsonDialogMode = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EqualizerTopBar(
    deviceName: String?,
    isSliderView: Boolean,
    overflowExpanded: Boolean,
    onBack: () -> Unit,
    onToggleView: () -> Unit,
    onOpenOverflow: () -> Unit,
    onDismissOverflow: () -> Unit,
    onOpenImportJson: () -> Unit,
    onOpenExportJson: () -> Unit,
    onOpenManagePresets: () -> Unit,
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onBackground,
        ),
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
        title = {
            Column {
                Text(
                    text = "Equalizer",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!deviceName.isNullOrBlank()) {
                    Text(
                        text = deviceName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        actions = {
            IconButton(
                onClick = onToggleView,
                modifier = Modifier.defaultMinSize(
                    minWidth = SynergyTheme.spacing.minTouchTarget,
                    minHeight = SynergyTheme.spacing.minTouchTarget,
                ),
            ) {
                Icon(
                    painter = painterResource(
                        if (isSliderView) SynergyIcons.Chart else SynergyIcons.Sliders,
                    ),
                    contentDescription = if (isSliderView) {
                        "Switch to curve view"
                    } else {
                        "Switch to slider view"
                    },
                )
            }

            Box {
                IconButton(
                    onClick = onOpenOverflow,
                    modifier = Modifier.defaultMinSize(
                        minWidth = SynergyTheme.spacing.minTouchTarget,
                        minHeight = SynergyTheme.spacing.minTouchTarget,
                    ),
                ) {
                    Icon(
                        painter = painterResource(SynergyIcons.MoreVert),
                        contentDescription = "More equalizer options",
                    )
                }

                DropdownMenu(
                    expanded = overflowExpanded,
                    onDismissRequest = onDismissOverflow,
                ) {
                    DropdownMenuItem(
                        text = { Text("Import preset JSON") },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(SynergyIcons.Download),
                                contentDescription = null,
                            )
                        },
                        onClick = onOpenImportJson,
                    )
                    DropdownMenuItem(
                        text = { Text("Export preset JSON") },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(SynergyIcons.Upload),
                                contentDescription = null,
                            )
                        },
                        onClick = onOpenExportJson,
                    )
                    DropdownMenuItem(
                        text = { Text("Manage custom presets") },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(SynergyIcons.Edit),
                                contentDescription = null,
                            )
                        },
                        onClick = onOpenManagePresets,
                    )
                }
            }
        },
    )
}

@Composable
private fun EngineTargetSection(
    selectedTarget: EqEngineTarget,
    deviceName: String?,
    hasDeviceEq: Boolean,
    supportsDeviceEqCustom: Boolean,
    onSelectTarget: (EqEngineTarget) -> Unit,
) {
    val hapticsEnabled = SynergyTheme.hapticsEnabled
    val haptic = LocalHapticFeedback.current
    val targets = listOf(EqEngineTarget.DEVICE, EqEngineTarget.PHONE)
    val selectedIndex = targets.indexOf(selectedTarget).coerceAtLeast(0)

    Column(verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(SynergyTheme.radii.pill),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            val thumbIndexState = animateFloatAsState(
                targetValue = selectedIndex.toFloat(),
                animationSpec = SynergyMotion.spatialFast(),
                label = "eq_target_thumb_index",
            )
            val thumbCornerState = animateDpAsState(
                targetValue = if (selectedTarget == EqEngineTarget.DEVICE) {
                    SynergyTheme.radii.segmentSelected
                } else {
                    SynergyTheme.radii.pillAnimated
                },
                animationSpec = SynergyMotion.spatialFast(),
                label = "eq_target_thumb_corner",
            )
            val thumbColorState = animateColorAsState(
                targetValue = MaterialTheme.colorScheme.primaryContainer,
                animationSpec = SynergyMotion.effectsFast(),
                label = "eq_target_thumb_color",
            )
            val segmentCorner = SynergyTheme.radii.segmentSelected
            val segmentClipShape = remember(segmentCorner) {
                RoundedCornerShape(segmentCorner)
            }
            val zeroRadius = SynergyTheme.radii.zero

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(SynergyTheme.spacing.xxs)
                    .drawBehind {
                        if (targets.isNotEmpty()) {
                            val slotWidth = size.width / targets.size.toFloat()
                            val offsetX = (slotWidth * thumbIndexState.value)
                                .coerceIn(0f, (size.width - slotWidth).coerceAtLeast(0f))
                            val cornerPx = thumbCornerState.value
                                .coerceAtLeast(zeroRadius)
                                .toPx()
                                .coerceAtMost(size.height * 0.5f)
                            drawRoundRect(
                                color = thumbColorState.value,
                                topLeft = Offset(offsetX, 0f),
                                size = Size(slotWidth, size.height),
                                cornerRadius = CornerRadius(cornerPx, cornerPx),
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
                    targets.forEach { target ->
                        val isSelected = target == selectedTarget
                        val isEnabled = target == EqEngineTarget.PHONE || hasDeviceEq
                        val label = when (target) {
                            EqEngineTarget.DEVICE -> "On your earbuds"
                            EqEngineTarget.PHONE -> "On this phone"
                        }
                        val iconRes = when (target) {
                            EqEngineTarget.DEVICE -> SynergyIcons.Earbuds
                            EqEngineTarget.PHONE -> SynergyIcons.Equalizer
                        }
                        val contentColor = when {
                            isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                            isEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                alpha = DISABLED_ALPHA,
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget)
                                .clip(segmentClipShape)
                                .alpha(if (isEnabled) 1f else DISABLED_ALPHA)
                                    .clickable(enabled = isEnabled) {
                                        if (hapticsEnabled) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        onSelectTarget(target)
                                    }
                                    .semantics {
                                        role = Role.RadioButton
                                        selected = isSelected
                                        if (!isEnabled) {
                                            stateDescription = "Unavailable on connected device"
                                        }
                                    }
                                    .padding(
                                        horizontal = SynergyTheme.spacing.sm,
                                        vertical = SynergyTheme.spacing.xs,
                                    ),
                                horizontalArrangement = Arrangement.spacedBy(
                                    SynergyTheme.spacing.xs,
                                    Alignment.CenterHorizontally,
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(iconRes),
                                    contentDescription = null,
                                    tint = contentColor,
                                modifier = Modifier.size(SynergyTheme.spacing.md),
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = contentColor,
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (!hasDeviceEq) {
            val subject = deviceName ?: "This connected device"
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(SynergyTheme.radii.sm),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = SynergyTheme.spacing.sm,
                            vertical = SynergyTheme.spacing.xs,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(SynergyIcons.Info),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(SynergyTheme.spacing.md),
                    )
                    Text(
                        text = "$subject does not support device-resident EQ. Audio tuning uses On this phone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else if (selectedTarget == EqEngineTarget.DEVICE && supportsDeviceEqCustom) {
            Text(
                text = "Editing hardware EQ stored on ${deviceName ?: "your earbuds"}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StackingWarningBanner(
    onSetFlat: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SynergyTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(SynergyIcons.Warning),
                    contentDescription = null,
                    tint = SynergyTheme.semanticColors.warning,
                    modifier = Modifier.size(SynergyTheme.spacing.screenMargin),
                )
                Text(
                    text = "Device EQ is active — stacking both may distort sound",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
            }
            FilledTonalButton(
                onClick = onSetFlat,
                shape = CircleShape,
                modifier = Modifier.defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
            ) {
                Text(
                    text = "Set device EQ to Flat",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun ErrorMessageBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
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
            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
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
}

@Composable
private fun EqStatusReadoutRow(
    gainsDb: List<Float>,
    isBypassed: Boolean,
    isSliderView: Boolean,
    isTestAudioPlaying: Boolean,
    micVisualizerEnabled: Boolean,
    onToggleMicVisualizer: () -> Unit,
) {
    val peakDb = remember(gainsDb) {
        gainsDb.maxByOrNull { abs(it) } ?: 0f
    }

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(SynergyTheme.radii.pill),
                color = if (isBypassed) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = if (isBypassed) {
                    MaterialTheme.colorScheme.onTertiaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            ) {
                Text(
                    text = if (isBypassed) {
                        "Bypassed · Peak ${formatSignedDb(peakDb)} dB"
                    } else {
                        "Peak ${formatSignedDb(peakDb)} dB"
                    },
                    style = SynergyTheme.textStyles.monoSmall,
                    modifier = Modifier.padding(
                        horizontal = SynergyTheme.spacing.sm,
                        vertical = SynergyTheme.spacing.xs,
                    ),
                )
            }
        }

        if (!isSliderView) {
            Surface(
                onClick = onToggleMicVisualizer,
                shape = RoundedCornerShape(SynergyTheme.radii.pill),
                color = if (micVisualizerEnabled) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = if (micVisualizerEnabled) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = SynergyTheme.spacing.sm,
                        vertical = SynergyTheme.spacing.xs,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(SynergyIcons.Volume),
                        contentDescription = null,
                        modifier = Modifier.size(SynergyTheme.spacing.md),
                    )
                    Text(
                        text = when {
                            micVisualizerEnabled -> "Mic spectrum"
                            isTestAudioPlaying -> "Playback wave"
                            else -> "Wave: Idle"
                        },
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun EqualizerSliderPanel(
    bandsHz: List<Int>,
    gainsDb: List<Float>,
    enabled: Boolean,
    bypassed: Boolean,
    onBandChange: (Int, Float) -> Unit,
) {
    val sliderHeight = SynergyTheme.spacing.xl * 5
    val hapticsEnabled = SynergyTheme.hapticsEnabled
    val haptic = LocalHapticFeedback.current
    val bandScrollState = rememberScrollState()

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(SynergyTheme.spacing.hairline, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(bandScrollState)
                .padding(
                    horizontal = SynergyTheme.spacing.sm,
                    vertical = SynergyTheme.spacing.md,
                ),
            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            bandsHz.forEachIndexed { index, hz ->
                val gain = gainsDb.getOrElse(index) { 0f }
                    .coerceIn(EqBuiltInPresets.MIN_GAIN_DB, EqBuiltInPresets.MAX_GAIN_DB)
                val bandSpeechLabel = formatBandSpeechLabel(hz)
                val gainLabel = formatSignedDb(gain)

                Column(
                    modifier = Modifier.width(SynergyTheme.spacing.minTouchTarget),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                ) {
                    Text(
                        text = gainLabel,
                        style = SynergyTheme.textStyles.monoSmall,
                        color = when {
                            bypassed -> MaterialTheme.colorScheme.onSurfaceVariant
                            abs(gain) > 0.05f -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                    )

                    Box(
                        modifier = Modifier
                            .width(SynergyTheme.spacing.minTouchTarget)
                            .height(sliderHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        Slider(
                            value = gain,
                            onValueChange = { raw ->
                                val snapped = snapToStep(raw, SLIDER_STEP_DB)
                                if (snapped != gain && hapticsEnabled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                onBandChange(index, snapped)
                            },
                            enabled = enabled,
                            valueRange = EqBuiltInPresets.MIN_GAIN_DB..EqBuiltInPresets.MAX_GAIN_DB,
                            colors = SliderDefaults.colors(
                                thumbColor = if (bypassed) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                activeTrackColor = if (bypassed) {
                                    MaterialTheme.colorScheme.outlineVariant
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            ),
                            modifier = Modifier
                                .requiredWidth(sliderHeight)
                                .requiredHeight(SynergyTheme.spacing.minTouchTarget)
                                .graphicsLayer { rotationZ = 270f }
                                .semantics {
                                    contentDescription = "$bandSpeechLabel equalizer band"
                                    stateDescription = "$gainLabel decibels"
                                },
                        )
                    }

                    Text(
                        text = formatShortBandHz(hz),
                        style = SynergyTheme.textStyles.monoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun DevicePresetOnlyNotice() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SynergyTheme.radii.sm),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = SynergyTheme.spacing.sm,
                    vertical = SynergyTheme.spacing.xs,
                ),
            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(SynergyIcons.Info),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(SynergyTheme.spacing.md),
            )
            Text(
                text = "This device supports built-in hardware presets only. Switch to On this phone for custom 10-band curves.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PresetSection(
    presets: List<EqPreset>,
    selectedPresetId: String?,
    onSelectPreset: (EqPreset) -> Unit,
) {
    val labeledPresets = remember(presets) {
        val counts = mutableMapOf<String, Int>()
        presets.map { preset ->
            val seen = counts.getOrDefault(preset.name, 0) + 1
            counts[preset.name] = seen
            val label = if (seen == 1) preset.name else "${preset.name} ($seen)"
            label to preset
        }
    }
    val selectedLabel = remember(labeledPresets, selectedPresetId) {
        labeledPresets.firstOrNull { (_, preset) -> preset.id == selectedPresetId }?.first
    }

    Column(verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Presets",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = selectedLabel ?: "Custom curve",
                style = SynergyTheme.textStyles.monoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        PresetChips(
            presets = labeledPresets.map { it.first },
            selectedPreset = selectedLabel,
            onSelect = { label ->
                labeledPresets.firstOrNull { it.first == label }?.second?.let(onSelectPreset)
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PhoneEqExtrasSection(
    preampDb: Float,
    autoHeadroomEnabled: Boolean,
    bassBoostPercent: Float,
    virtualizerPercent: Float,
    fxSupport: PhoneAudioFxSupport,
    phoneBackendStatus: String,
    allowSessionZeroFallback: Boolean,
    isTestAudioPlaying: Boolean,
    onPreampChange: (Float) -> Unit,
    onBassBoostChange: (Float) -> Unit,
    onVirtualizerChange: (Float) -> Unit,
    onToggleSessionZeroFallback: () -> Unit,
    onToggleTestPlayback: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm)) {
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
                    text = "Phone DSP tuning",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                // Auto-headroom Preamp slider (+ / - dB)
                Column(verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Preamp",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (autoHeadroomEnabled) {
                                Surface(
                                    shape = RoundedCornerShape(SynergyTheme.radii.pill),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ) {
                                    Text(
                                        text = "Auto-headroom",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(
                                            horizontal = SynergyTheme.spacing.xs,
                                            vertical = SynergyTheme.spacing.xxs,
                                        ),
                                    )
                                }
                            }
                        }
                        Text(
                            text = "${formatSignedDb(preampDb)} dB",
                            style = SynergyTheme.textStyles.monoSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Slider(
                        value = preampDb.coerceIn(
                            EqBuiltInPresets.MIN_GAIN_DB,
                            EqBuiltInPresets.MAX_GAIN_DB,
                        ),
                        onValueChange = onPreampChange,
                        valueRange = EqBuiltInPresets.MIN_GAIN_DB..EqBuiltInPresets.MAX_GAIN_DB,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics {
                                contentDescription = "Preamp gain"
                                stateDescription = "${formatSignedDb(preampDb)} decibels"
                            },
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                EffectSliderOrUnsupportedRow(
                    title = "Bass boost",
                    supported = fxSupport.bassBoostSupported,
                    valuePercent = bassBoostPercent,
                    onValueChange = onBassBoostChange,
                )

                EffectSliderOrUnsupportedRow(
                    title = "Virtualizer",
                    supported = fxSupport.virtualizerSupported,
                    valuePercent = virtualizerPercent,
                    onValueChange = onVirtualizerChange,
                )
            }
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
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Phone EQ compatibility",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    FilledTonalButton(
                        onClick = onToggleTestPlayback,
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (isTestAudioPlaying) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            contentColor = if (isTestAudioPlaying) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        ),
                        modifier = Modifier.defaultMinSize(
                            minHeight = SynergyTheme.spacing.minTouchTarget,
                        ),
                    ) {
                        Icon(
                            painter = painterResource(
                                if (isTestAudioPlaying) SynergyIcons.Close else SynergyIcons.Volume,
                            ),
                            contentDescription = null,
                            modifier = Modifier.size(SynergyTheme.spacing.md),
                        )
                        Spacer(modifier = Modifier.width(SynergyTheme.spacing.xs))
                        Text(
                            text = if (isTestAudioPlaying) "Stop test" else "Test it",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                if (phoneBackendStatus.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(SynergyTheme.radii.pill),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) {
                        Text(
                            text = phoneBackendStatus,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(
                                horizontal = SynergyTheme.spacing.sm,
                                vertical = SynergyTheme.spacing.xxs,
                            ),
                        )
                    }
                }
                Text(
                    text = "Phone EQ attaches to Android audio sessions announced by music and media apps. Some third-party players using direct or offload audio paths do not broadcast a session ID and may ignore phone-side EQ.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget)
                        .clip(RoundedCornerShape(SynergyTheme.radii.sm))
                        .clickable { onToggleSessionZeroFallback() }
                        .padding(vertical = SynergyTheme.spacing.xxs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
                    ) {
                        Text(
                            text = "Global output mix fallback (session 0)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Optional fallback when a player hides its audio session; OEM behavior varies.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = allowSessionZeroFallback,
                        onCheckedChange = { onToggleSessionZeroFallback() },
                        modifier = Modifier.semantics {
                            contentDescription = "Global output mix fallback (session 0)"
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EffectSliderOrUnsupportedRow(
    title: String,
    supported: Boolean,
    valuePercent: Float,
    onValueChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = if (supported) "${valuePercent.roundToInt()}%" else "Not supported",
                style = if (supported) {
                    SynergyTheme.textStyles.monoSmall
                } else {
                    MaterialTheme.typography.labelMedium
                },
                color = if (supported) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        if (supported) {
            Slider(
                value = valuePercent.coerceIn(0f, EFFECT_PERCENT_MAX),
                onValueChange = onValueChange,
                valueRange = 0f..EFFECT_PERCENT_MAX,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = title
                        stateDescription = "${valuePercent.roundToInt()} percent"
                    },
            )
        }
    }
}

@Composable
private fun EqualizerFooterBar(
    isBypassed: Boolean,
    canReset: Boolean,
    onToggleBypass: () -> Unit,
    onReset: () -> Unit,
    onOpenSavePreset: () -> Unit,
) {
    val bypassContainer by animateColorAsState(
        targetValue = if (isBypassed) {
            MaterialTheme.colorScheme.tertiaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = SynergyMotion.effectsFast(),
        label = "bypass_pill_bg",
    )
    val bypassContent by animateColorAsState(
        targetValue = if (isBypassed) {
            MaterialTheme.colorScheme.onTertiaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = SynergyMotion.effectsFast(),
        label = "bypass_pill_fg",
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(SynergyTheme.spacing.hairline, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(
                    horizontal = SynergyTheme.spacing.screenMargin,
                    vertical = SynergyTheme.spacing.sm,
                ),
            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = onToggleBypass,
                shape = CircleShape,
                color = bypassContainer,
                contentColor = bypassContent,
                border = if (isBypassed) {
                    BorderStroke(SynergyTheme.spacing.hairline, SynergyTheme.semanticColors.warning.copy(alpha = 0.6f))
                } else {
                    null
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget)
                    .semantics {
                        selected = isBypassed
                        stateDescription = if (isBypassed) "Bypassed" else "Active"
                    },
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = SynergyTheme.spacing.sm,
                        vertical = SynergyTheme.spacing.xs,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(
                        SynergyTheme.spacing.xxs,
                        Alignment.CenterHorizontally,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(
                            if (isBypassed) SynergyIcons.Block else SynergyIcons.Compare,
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(SynergyTheme.spacing.md),
                    )
                    Text(
                        text = if (isBypassed) "Bypassed" else "A/B bypass",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            OutlinedButton(
                onClick = onReset,
                enabled = canReset,
                shape = CircleShape,
                contentPadding = PaddingValues(
                    horizontal = SynergyTheme.spacing.md,
                    vertical = SynergyTheme.spacing.xs,
                ),
                modifier = Modifier.defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
            ) {
                Icon(
                    painter = painterResource(SynergyIcons.Reset),
                    contentDescription = null,
                    modifier = Modifier.size(SynergyTheme.spacing.md),
                )
                Spacer(modifier = Modifier.width(SynergyTheme.spacing.xxs))
                Text(
                    text = "Reset",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
            }

            Button(
                onClick = onOpenSavePreset,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                contentPadding = PaddingValues(
                    horizontal = SynergyTheme.spacing.md,
                    vertical = SynergyTheme.spacing.xs,
                ),
                modifier = Modifier
                    .weight(1f, fill = false)
                    .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
            ) {
                Text(
                    text = "Save preset",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SaveCustomPresetDialog(
    isDevicePresetOnly: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var presetName by rememberSaveable { mutableStateOf("") }
    val trimmed = presetName.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save custom preset") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs)) {
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    label = { Text("Preset name") },
                    placeholder = { Text("e.g. Late Night Jazz") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (isDevicePresetOnly) {
                    Text(
                        text = "Saved custom presets can be applied on Phone EQ or devices that support custom bands.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(trimmed) },
                enabled = trimmed.isNotEmpty(),
                shape = CircleShape,
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun ManageCustomPresetsSheetContent(
    customPresets: List<EqPreset>,
    activeBuiltInPreset: EqPreset?,
    onSelectPreset: (EqPreset) -> Unit,
    onDuplicatePreset: (EqPreset) -> Unit,
    onDeletePreset: (String) -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(
                horizontal = SynergyTheme.spacing.screenMargin,
                vertical = SynergyTheme.spacing.md,
            ),
        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Manage custom presets",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            TextButton(onClick = onClose) {
                Text("Done")
            }
        }

        if (activeBuiltInPreset != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(SynergyTheme.spacing.sm),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Duplicate current (${activeBuiltInPreset.name})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Creates an editable custom copy",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(
                        onClick = { onDuplicatePreset(activeBuiltInPreset) },
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(
                            minHeight = SynergyTheme.spacing.minTouchTarget,
                        ),
                    ) {
                        Icon(
                            painter = painterResource(SynergyIcons.Copy),
                            contentDescription = null,
                            modifier = Modifier.size(SynergyTheme.spacing.md),
                        )
                        Spacer(modifier = Modifier.width(SynergyTheme.spacing.xxs))
                        Text("Duplicate")
                    }
                }
            }
        }

        if (customPresets.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(SynergyTheme.spacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                ) {
                    Text(
                        text = "No custom presets yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Adjust the curve or sliders and tap Save preset, or import presets from JSON.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
            ) {
                customPresets.forEach { preset ->
                    val minDb = preset.gainsDb.minOrNull() ?: 0f
                    val maxDb = preset.gainsDb.maxOrNull() ?: 0f
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onSelectPreset(preset) },
                        shape = RoundedCornerShape(SynergyTheme.radii.sm),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = SynergyTheme.spacing.md,
                                    top = SynergyTheme.spacing.xs,
                                    end = SynergyTheme.spacing.xs,
                                    bottom = SynergyTheme.spacing.xs,
                                ),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${formatSignedDb(minDb)} to ${formatSignedDb(maxDb)} dB",
                                    style = SynergyTheme.textStyles.monoSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onDuplicatePreset(preset) },
                                    modifier = Modifier.defaultMinSize(
                                        minWidth = SynergyTheme.spacing.minTouchTarget,
                                        minHeight = SynergyTheme.spacing.minTouchTarget,
                                    ),
                                ) {
                                    Icon(
                                        painter = painterResource(SynergyIcons.Copy),
                                        contentDescription = "Duplicate ${preset.name}",
                                    )
                                }
                                IconButton(
                                    onClick = { onDeletePreset(preset.id) },
                                    modifier = Modifier.defaultMinSize(
                                        minWidth = SynergyTheme.spacing.minTouchTarget,
                                        minHeight = SynergyTheme.spacing.minTouchTarget,
                                    ),
                                ) {
                                    Icon(
                                        painter = painterResource(SynergyIcons.Delete),
                                        contentDescription = "Delete ${preset.name}",
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetJsonDialog(
    mode: JsonDialogMode,
    exportedJson: String,
    onSwitchMode: (JsonDialogMode) -> Unit,
    onImportJson: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var importText by rememberSaveable { mutableStateOf("") }
    var clipboardFeedback by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (mode == JsonDialogMode.EXPORT) {
                    "Export presets JSON"
                } else {
                    "Import presets JSON"
                },
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                ) {
                    PresetModeToggleChip(
                        label = "Import",
                        selected = mode == JsonDialogMode.IMPORT,
                        onClick = {
                            clipboardFeedback = null
                            onSwitchMode(JsonDialogMode.IMPORT)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    PresetModeToggleChip(
                        label = "Export",
                        selected = mode == JsonDialogMode.EXPORT,
                        onClick = {
                            clipboardFeedback = null
                            onSwitchMode(JsonDialogMode.EXPORT)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (mode == JsonDialogMode.EXPORT) {
                    OutlinedTextField(
                        value = exportedJson,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Custom presets JSON") },
                        textStyle = SynergyTheme.textStyles.monoSmall,
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = {
                            val copied = copyTextToClipboard(context, exportedJson)
                            clipboardFeedback = if (copied) {
                                "Copied JSON to clipboard."
                            } else {
                                "Clipboard unavailable."
                            }
                        },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            painter = painterResource(SynergyIcons.Copy),
                            contentDescription = null,
                            modifier = Modifier.size(SynergyTheme.spacing.md),
                        )
                        Spacer(modifier = Modifier.width(SynergyTheme.spacing.xs))
                        Text("Copy to clipboard")
                    }
                } else {
                    OutlinedTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        label = { Text("Paste presets JSON") },
                        placeholder = { Text("[{\"id\": \"...\", \"name\": \"...\", \"gainsDb\": [...]}]") },
                        textStyle = SynergyTheme.textStyles.monoSmall,
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = {
                            val pasted = readTextFromClipboard(context)
                            if (pasted.isNullOrBlank()) {
                                clipboardFeedback = "Clipboard is empty."
                            } else {
                                importText = pasted
                                clipboardFeedback = "Pasted JSON from clipboard."
                            }
                        },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            painter = painterResource(SynergyIcons.Download),
                            contentDescription = null,
                            modifier = Modifier.size(SynergyTheme.spacing.md),
                        )
                        Spacer(modifier = Modifier.width(SynergyTheme.spacing.xs))
                        Text("Paste from clipboard")
                    }
                }

                if (clipboardFeedback != null) {
                    Text(
                        text = clipboardFeedback.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            if (mode == JsonDialogMode.IMPORT) {
                Button(
                    onClick = { onImportJson(importText) },
                    enabled = importText.trim().isNotEmpty(),
                    shape = CircleShape,
                ) {
                    Text("Import")
                }
            } else {
                Button(
                    onClick = onDismiss,
                    shape = CircleShape,
                ) {
                    Text("Done")
                }
            }
        },
        dismissButton = {
            if (mode == JsonDialogMode.IMPORT) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )
}

@Composable
private fun PresetModeToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
        onClick = onClick,
        shape = RoundedCornerShape(
            if (selected) SynergyTheme.radii.segmentSelected else SynergyTheme.radii.pill,
        ),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(
                    horizontal = SynergyTheme.spacing.sm,
                    vertical = SynergyTheme.spacing.xs,
                ),
            )
        }
    }
}

@Composable
private fun rememberPhoneAudioFxSupport(): PhoneAudioFxSupport {
    val isInspection = LocalInspectionMode.current
    return remember(isInspection) {
        if (isInspection) {
            PhoneAudioFxSupport(bassBoostSupported = true, virtualizerSupported = true)
        } else {
            runCatching {
                val descriptors = AudioEffect.queryEffects().orEmpty()
                PhoneAudioFxSupport(
                    bassBoostSupported = descriptors.any {
                        it.type == AudioEffect.EFFECT_TYPE_BASS_BOOST
                    },
                    virtualizerSupported = descriptors.any {
                        it.type == AudioEffect.EFFECT_TYPE_VIRTUALIZER
                    },
                )
            }.getOrDefault(
                PhoneAudioFxSupport(bassBoostSupported = false, virtualizerSupported = false),
            )
        }
    }
}

private fun copyTextToClipboard(context: Context, text: String): Boolean = runCatching {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return false
    manager.setPrimaryClip(ClipData.newPlainText("Synergy EQ Presets", text))
    true
}.getOrDefault(false)

private fun readTextFromClipboard(context: Context): String? = runCatching {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return null
    val clip = manager.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    clip.getItemAt(0).coerceToText(context)?.toString()
}.getOrNull()

private fun snapToStep(value: Float, step: Float): Float {
    val snapped = (value / step).roundToInt() * step
    return snapped.coerceIn(EqBuiltInPresets.MIN_GAIN_DB, EqBuiltInPresets.MAX_GAIN_DB)
}

private fun formatSignedDb(db: Float): String {
    val rounded = (db * 10f).roundToInt() / 10f
    val formatted = String.format(Locale.ROOT, "%.1f", abs(rounded))
    return when {
        rounded > 0.05f -> "+$formatted"
        rounded < -0.05f -> "-$formatted"
        else -> "0.0"
    }
}

private fun formatShortBandHz(hz: Int): String = if (hz >= 1000) {
    val whole = hz / 1000
    val tenths = (hz % 1000) / 100
    if (tenths == 0) "${whole}k" else "$whole.${tenths}k"
} else {
    "$hz"
}

private fun formatBandSpeechLabel(hz: Int): String = if (hz >= 1000) {
    val whole = hz / 1000
    val tenths = (hz % 1000) / 100
    if (tenths == 0) "$whole kilohertz" else "$whole.$tenths kilohertz"
} else {
    "$hz hertz"
}

@Composable
private fun EqualizerPreviewHost(uiState: EqualizerUiState) {
    EqualizerScreen(
        uiState = uiState,
        onBack = {},
        onToggleSliderView = {},
        onSelectTarget = {},
        onBandChange = { _, _ -> },
        onSelectPreset = {},
        onToggleBypass = {},
        onReset = {},
        onSaveCustomPreset = {},
        onDuplicatePreset = {},
        onDeletePreset = {},
        onExportJson = { "[]" },
        onImportJson = {},
        onPreampChange = {},
        onBassBoostChange = {},
        onVirtualizerChange = {},
        onToggleTestPlayback = {},
        onToggleMicVisualizer = {},
        onClearDeviceEqForStacking = {},
        onDismissMessage = {},
    )
}

@Preview(
    name = "Light - Phone EQ",
    uiMode = Configuration.UI_MODE_NIGHT_NO,
    showBackground = true,
)
@Composable
private fun EqualizerPhoneLightPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.LIGHT,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        EqualizerPreviewHost(
            uiState = EqualizerUiState(
                deviceId = "demo_redmi_buds_6",
                deviceName = "Redmi Buds 6",
                supportsDeviceEqPresets = true,
                supportsDeviceEqCustom = true,
                selectedTarget = EqEngineTarget.PHONE,
                gainsDb = listOf(5f, 4f, 2f, 0f, -1f, 0f, 2f, 3f, 4f, 3f),
                preampDb = -5f,
                stackingWarning = true,
                selectedPresetId = "builtin_rock",
                isTestAudioPlaying = true,
            ),
        )
    }
}

@Preview(
    name = "Dark - Device EQ",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
)
@Composable
private fun EqualizerDeviceDarkPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.DARK,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        EqualizerPreviewHost(
            uiState = EqualizerUiState(
                deviceId = "demo_galaxy_buds2",
                deviceName = "Galaxy Buds2",
                supportsDeviceEqPresets = true,
                supportsDeviceEqCustom = false,
                selectedTarget = EqEngineTarget.DEVICE,
                gainsDb = EqBuiltInPresets.all[1].gainsDb,
                selectedPresetId = EqBuiltInPresets.all[1].id,
                isBypassed = true,
            ),
        )
    }
}

@Preview(
    name = "200% Font Scale",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    fontScale = 2.0f,
    showBackground = true,
)
@Composable
private fun EqualizerLargeFontPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.DARK,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        EqualizerPreviewHost(
            uiState = EqualizerUiState(
                deviceId = "demo_speaker",
                deviceName = "Living Room Speaker",
                supportsDeviceEqPresets = false,
                supportsDeviceEqCustom = false,
                selectedTarget = EqEngineTarget.PHONE,
                gainsDb = EqBuiltInPresets.all[4].gainsDb,
                preampDb = -4f,
                selectedPresetId = EqBuiltInPresets.all[4].id,
            ),
        )
    }
}
