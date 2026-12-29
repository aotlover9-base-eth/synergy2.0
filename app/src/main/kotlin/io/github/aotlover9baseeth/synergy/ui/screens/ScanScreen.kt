package io.github.aotlover9baseeth.synergy.ui.screens

import android.app.Activity
import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import io.github.aotlover9baseeth.synergy.bluetooth.BluetoothTransportType
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceKind
import io.github.aotlover9baseeth.synergy.bluetooth.DiscoveredBluetoothDevice
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.designsystem.components.ConnectBurst
import io.github.aotlover9baseeth.synergy.designsystem.components.EmptyState
import io.github.aotlover9baseeth.synergy.designsystem.components.RadarBlip
import io.github.aotlover9baseeth.synergy.designsystem.components.ScanRadar
import io.github.aotlover9baseeth.synergy.designsystem.components.SynergyLoadingIndicator
import io.github.aotlover9baseeth.synergy.designsystem.icons.SynergyIcons
import io.github.aotlover9baseeth.synergy.designsystem.illustrations.DeviceIllustration
import io.github.aotlover9baseeth.synergy.designsystem.illustrations.DeviceIllustrationKind
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyColorSource
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyMotion
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyTheme
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyThemeMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import io.github.aotlover9baseeth.synergy.ui.state.ScanRadarBlip
import io.github.aotlover9baseeth.synergy.ui.state.ScanUiState

/**
 * Scan & Pair screen featuring an animated [ScanRadar], audio-only filter switch,
 * discovered device list with `"Pair"` pill buttons, [ConnectBurst] pairing celebration,
 * and system Bluetooth settings handoff card.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    uiState: ScanUiState,
    onBack: () -> Unit,
    onToggleAudioFilter: (Boolean) -> Unit,
    onToggleScanning: () -> Unit,
    onPairDevice: (String) -> Unit,
    onConnectBurstFinished: () -> Unit,
    onOpenSystemBluetoothSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenDevice: (String) -> Unit = {},
    onPairViaAndroidChooser: () -> Unit = { onPairDevice("") },
    onConsumeAssociationIntent: () -> Unit = {},
    onAssociationResult: (Boolean) -> Unit = {},
) {
    if (!LocalInspectionMode.current) {
        val associationLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartIntentSenderForResult(),
        ) { result ->
            onAssociationResult(result.resultCode == Activity.RESULT_OK)
        }

        val pendingIntentSender = uiState.pendingAssociationIntentSender
        LaunchedEffect(pendingIntentSender) {
            if (pendingIntentSender != null) {
                onConsumeAssociationIntent()
                runCatching {
                    associationLauncher.launch(
                        IntentSenderRequest.Builder(pendingIntentSender).build(),
                    )
                }.onFailure {
                    onAssociationResult(false)
                }
            }
        }
    }

    val radarBlips = remember(uiState.radarBlips) {
        uiState.radarBlips.map { blip ->
            RadarBlip(
                id = blip.device.id,
                label = blip.device.name ?: "Unnamed device",
                angleDegrees = blip.angleDegrees,
                distanceFraction = blip.distanceFraction,
            )
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "Pair new device",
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
                    actions = {
                        FilledTonalButton(
                            onClick = onToggleScanning,
                            shape = CircleShape,
                            modifier = Modifier
                                .padding(end = SynergyTheme.spacing.xs)
                                .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                        ) {
                            Text(
                                text = if (uiState.isScanning) "Stop" else "Scan",
                                style = MaterialTheme.typography.labelLarge,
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
                if (uiState.errorMessage != null) {
                    item(key = "scan_error") {
                        ScanErrorBanner(message = uiState.errorMessage)
                    }
                }

                item(key = "audio_filter") {
                    AudioFilterCard(
                        audioDevicesOnly = uiState.audioDevicesOnly,
                        visibleCount = uiState.visibleDevices.size,
                        totalCount = uiState.allDiscovered.size,
                        onToggleAudioFilter = onToggleAudioFilter,
                    )
                }

                item(key = "scan_radar") {
                    ScanRadarCard(
                        blips = radarBlips,
                        isScanning = uiState.isScanning,
                        foundCount = uiState.visibleDevices.size,
                        onToggleScanning = onToggleScanning,
                    )
                }

                val nearbyUnbonded = remember(uiState.visibleDevices) {
                    uiState.visibleDevices.filterNot { it.isBonded }
                }
                val alreadyPaired = remember(uiState.visibleDevices) {
                    uiState.visibleDevices.filter { it.isBonded }
                }

                item(key = "nearby_header") {
                    Text(
                        text = "Available to pair",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = SynergyTheme.spacing.xs),
                    )
                }

                if (nearbyUnbonded.isEmpty()) {
                    item(key = "scan_empty") {
                        if (uiState.isScanning) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(SynergyTheme.radii.cardXl),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(SynergyTheme.spacing.lg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SynergyLoadingIndicator(
                                        label = "Listening for nearby pairing-mode audio…",
                                    )
                                }
                            }
                        } else {
                            EmptyState(
                                title = "No new pairing devices found",
                                body = if (uiState.audioDevicesOnly) {
                                    "Put your earbuds or speaker in pairing mode and tap Scan, or turn off \"Audio devices only\"."
                                } else {
                                    "Put your device in pairing mode and tap Scan again, or launch Android's chooser below."
                                },
                                iconRes = SynergyIcons.Bluetooth,
                                actionLabel = "Scan again",
                                onAction = onToggleScanning,
                            )
                        }
                    }
                } else {
                    items(
                        items = nearbyUnbonded,
                        key = { "nearby_${it.id}" },
                    ) { device ->
                        DiscoveredDeviceCard(
                            device = device,
                            isPairing = uiState.pairingDeviceId == device.id,
                            isAnyPairingInProgress = uiState.pairingDeviceId != null,
                            onAction = { onPairDevice(device.id) },
                        )
                    }
                }

                if (alreadyPaired.isNotEmpty()) {
                    item(key = "paired_header") {
                        Text(
                            text = "Already paired on this phone",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = SynergyTheme.spacing.xs),
                        )
                    }

                    items(
                        items = alreadyPaired,
                        key = { "paired_${it.id}" },
                    ) { device ->
                        DiscoveredDeviceCard(
                            device = device,
                            isPairing = uiState.pairingDeviceId == device.id,
                            isAnyPairingInProgress = uiState.pairingDeviceId != null,
                            onAction = { onOpenDevice(device.id) },
                        )
                    }
                }

                item(key = "system_bt_card") {
                    SystemBluetoothExplanationCard(
                        onPairViaAndroidChooser = onPairViaAndroidChooser,
                        onOpenSystemBluetoothSettings = onOpenSystemBluetoothSettings,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = uiState.connectBurstDevice != null,
            enter = fadeIn(animationSpec = SynergyMotion.effectsFast()),
            exit = fadeOut(animationSpec = SynergyMotion.effectsFast()),
        ) {
            ConnectBurstCelebrationOverlay(
                device = uiState.connectBurstDevice,
                onFinished = onConnectBurstFinished,
            )
        }
    }
}

@Composable
private fun ScanErrorBanner(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SynergyTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
        ) {
            Icon(
                painter = painterResource(SynergyIcons.Warning),
                contentDescription = null,
                modifier = Modifier.size(SynergyTheme.spacing.lg),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun AudioFilterCard(
    audioDevicesOnly: Boolean,
    visibleCount: Int,
    totalCount: Int,
    onToggleAudioFilter: (Boolean) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SynergyTheme.radii.cardLg),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget)
                .padding(
                    horizontal = SynergyTheme.spacing.md,
                    vertical = SynergyTheme.spacing.sm,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xxs),
            ) {
                Text(
                    text = "Audio devices only",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (audioDevicesOnly) {
                        "Showing $visibleCount audio devices ($totalCount total nearby)"
                    } else {
                        "Showing all $totalCount nearby Bluetooth devices"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = audioDevicesOnly,
                onCheckedChange = onToggleAudioFilter,
                modifier = Modifier.semantics {
                    contentDescription = "Audio devices only filter"
                },
            )
        }
    }
}

@Composable
private fun ScanRadarCard(
    blips: List<RadarBlip>,
    isScanning: Boolean,
    foundCount: Int,
    onToggleScanning: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SynergyTheme.radii.cardXl),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SynergyTheme.spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
        ) {
            ScanRadar(
                blips = blips,
                isScanning = isScanning,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SynergyTheme.spacing.xl * 8),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isScanning) {
                        "Scanning nearby audio…"
                    } else {
                        "$foundCount devices ready to pair"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = onToggleScanning,
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                ) {
                    Text(
                        text = if (isScanning) "Pause" else "Rescan",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoveredDeviceCard(
    device: DiscoveredBluetoothDevice,
    isPairing: Boolean,
    isAnyPairingInProgress: Boolean,
    onAction: () -> Unit,
) {
    val subtitle = remember(device) {
        buildString {
            append(deviceKindLabel(device.kind))
            append(" · ")
            append(transportLabel(device.transportType))
            if (device.rssiDbm != null) {
                append(" · ${device.rssiDbm} dBm")
            }
            if (device.isConnected) {
                append(" · Connected")
            } else if (device.isBonded) {
                append(" · Paired")
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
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
                    kind = device.kind.toIllustrationKind(),
                    noiseMode = null,
                    isConnected = device.isConnected,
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
                    text = device.name ?: "Unnamed device",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (device.isBonded) {
                FilledTonalButton(
                    onClick = onAction,
                    enabled = !isAnyPairingInProgress,
                    shape = CircleShape,
                    modifier = Modifier.defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                ) {
                    Text(
                        text = "Open",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            } else {
                Button(
                    onClick = onAction,
                    enabled = !isAnyPairingInProgress,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                ) {
                    Text(
                        text = if (isPairing) "Pairing…" else "Pair",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun SystemBluetoothExplanationCard(
    onPairViaAndroidChooser: () -> Unit,
    onOpenSystemBluetoothSettings: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SynergyTheme.radii.cardXl),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SynergyTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
            ) {
                Icon(
                    painter = painterResource(SynergyIcons.Info),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(SynergyTheme.spacing.lg),
                )
                Text(
                    text = "Profile switching is managed by Android",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "Pairing approvals and Media/Call audio routing are handled by Android. " +
                    "If your headset does not appear above, pair it directly in system Bluetooth settings.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(
                onClick = onPairViaAndroidChooser,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
            ) {
                Text(
                    text = "Launch Android companion chooser",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            OutlinedButton(
                onClick = onOpenSystemBluetoothSettings,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
            ) {
                Icon(
                    painter = painterResource(SynergyIcons.Bluetooth),
                    contentDescription = null,
                    modifier = Modifier.size(SynergyTheme.spacing.screenMargin),
                )
                Spacer(modifier = Modifier.size(SynergyTheme.spacing.xs))
                Text(
                    text = "Open Bluetooth settings",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun ConnectBurstCelebrationOverlay(
    device: ManagedDevice?,
    onFinished: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .semantics { contentDescription = "Device paired celebration" },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f),
        ) {}

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SynergyTheme.spacing.lg),
            shape = RoundedCornerShape(SynergyTheme.radii.cardXl),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(SynergyTheme.spacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
            ) {
                ConnectBurst(
                    visible = device != null,
                    accentColor = MaterialTheme.colorScheme.primary,
                    onFinished = onFinished,
                    modifier = Modifier.size(SynergyTheme.spacing.xl * 5),
                )
                Text(
                    text = device?.name ?: "Device connected",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Paired and ready in Synergy",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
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
    DeviceKind.OTHER -> "Bluetooth device"
}

private fun transportLabel(transport: BluetoothTransportType): String = when (transport) {
    BluetoothTransportType.CLASSIC -> "Classic"
    BluetoothTransportType.BLE -> "BLE"
    BluetoothTransportType.DUAL -> "Dual"
    BluetoothTransportType.UNKNOWN -> "Unknown transport"
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "200% Font", fontScale = 2.0f, showBackground = true)
@Composable
private fun ScanScreenPreview() {
    val sampleDevices = listOf(
        DiscoveredBluetoothDevice(
            id = "scan_1",
            name = "Studio Over-Ear",
            kind = DeviceKind.HEADPHONES,
            transportType = BluetoothTransportType.DUAL,
            rssiDbm = -52,
        ),
        DiscoveredBluetoothDevice(
            id = "scan_2",
            name = "Car Audio Deck",
            kind = DeviceKind.CAR,
            transportType = BluetoothTransportType.CLASSIC,
            rssiDbm = -68,
        ),
    )
    SynergyTheme(
        themeMode = SynergyThemeMode.DARK,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        ScanScreen(
            uiState = ScanUiState(
                isScanning = true,
                audioDevicesOnly = true,
                allDiscovered = sampleDevices,
                visibleDevices = sampleDevices,
                radarBlips = listOf(
                    ScanRadarBlip(sampleDevices[0], angleDegrees = 35f, distanceFraction = 0.45f, discoveredOrder = 1),
                    ScanRadarBlip(sampleDevices[1], angleDegrees = 140f, distanceFraction = 0.72f, discoveredOrder = 2),
                ),
                connectBurstDevice = ManagedDevice(
                    id = "scan_1",
                    name = "Studio Over-Ear",
                    kind = DeviceKind.HEADPHONES,
                    supportStatus = SupportStatus.BETA,
                    isConnected = true,
                ).takeIf { false },
            ),
            onBack = {},
            onToggleAudioFilter = {},
            onToggleScanning = {},
            onPairDevice = {},
            onConnectBurstFinished = {},
            onOpenSystemBluetoothSettings = {},
        )
    }
}
