package io.github.aotlover9baseeth.synergy.ui.screens

import android.content.Intent
import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import io.github.aotlover9baseeth.synergy.R
import io.github.aotlover9baseeth.synergy.bluetooth.BatteryStatus
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceKind
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.data.DemoHomeScenario
import io.github.aotlover9baseeth.synergy.designsystem.components.DeviceRow
import io.github.aotlover9baseeth.synergy.designsystem.components.EmptyState
import io.github.aotlover9baseeth.synergy.designsystem.components.HeroDeviceCard
import io.github.aotlover9baseeth.synergy.designsystem.components.PermissionCard
import io.github.aotlover9baseeth.synergy.designsystem.components.SynergyLoadingIndicator
import io.github.aotlover9baseeth.synergy.designsystem.icons.SynergyIcons
import io.github.aotlover9baseeth.synergy.designsystem.illustrations.DeviceIllustrationKind
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyColorSource
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyMotion
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyTheme
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyThemeMode
import io.github.aotlover9baseeth.synergy.designsystem.theme.cookieBackdropShape
import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.protocol.SupportStatus
import io.github.aotlover9baseeth.synergy.ui.state.HomeUiState
import kotlinx.coroutines.delay

/**
 * Primary Home screen displaying the active device hero card, secondary connected/paired lists,
 * pull-to-refresh, demo scenario switcher strip, and all 8 Home states.
 */
@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onRefresh: () -> Unit,
    onSelectScenario: (DemoHomeScenario) -> Unit,
    onSelectNoiseMode: (NoiseMode) -> Unit,
    onSelectActiveDevice: (String) -> Unit,
    onOpenDevice: (String) -> Unit,
    onOpenScan: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
    onRequestBluetoothPermission: () -> Unit = {},
    onRequestEnableBluetooth: () -> Unit = {},
) {
    val context = LocalContext.current
    val hapticsEnabled = SynergyTheme.hapticsEnabled
    val haptic = LocalHapticFeedback.current
    val sharedBoundsSpec = SynergyMotion.spatialDefault<Rect>()
    val sharedBoundsTransform = remember(sharedBoundsSpec) {
        BoundsTransform { _, _ -> sharedBoundsSpec }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            HomeTopBar(
                demoModeEnabled = uiState.demoModeEnabled,
                selectedScenario = uiState.scenario,
                onSelectScenario = { scenario ->
                    if (hapticsEnabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onSelectScenario(scenario)
                },
                onOpenSettings = onOpenSettings,
            )
        },
        bottomBar = {
            HomeBottomBar(onOpenScan = onOpenScan)
        },
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    horizontal = SynergyTheme.spacing.screenMargin,
                    vertical = SynergyTheme.spacing.md,
                ),
                verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.md),
            ) {
                when {
                    uiState.isLoading || uiState.scenario == DemoHomeScenario.LOADING -> {
                        item(key = "state_loading") {
                            Box(
                                modifier = Modifier
                                    .fillParentMaxWidth()
                                    .fillParentMaxHeight(0.65f),
                                contentAlignment = Alignment.Center,
                            ) {
                                SynergyLoadingIndicator(
                                    label = "Checking nearby audio devices…",
                                )
                            }
                        }
                    }

                    !uiState.hasBluetoothPermission || uiState.scenario == DemoHomeScenario.NO_PERMISSION -> {
                        item(key = "state_no_permission") {
                            PermissionCard(
                                title = "Nearby Bluetooth devices required",
                                rationale = "Synergy needs Bluetooth permission to read real battery levels, inspect active audio codecs, and control noise modes.",
                                iconRes = SynergyIcons.Bluetooth,
                                isGranted = false,
                                actionLabel = if (uiState.demoModeEnabled) {
                                    "Grant permission (Demo)"
                                } else {
                                    "Grant permission"
                                },
                                onAction = {
                                    if (uiState.demoModeEnabled) {
                                        onSelectScenario(DemoHomeScenario.NORMAL)
                                    } else {
                                        onRequestBluetoothPermission()
                                    }
                                },
                            )
                        }
                    }

                    !uiState.isBluetoothEnabled || uiState.scenario == DemoHomeScenario.BLUETOOTH_OFF -> {
                        item(key = "state_bluetooth_off") {
                            BluetoothOffCard(
                                onTurnOnBluetooth = {
                                    if (uiState.demoModeEnabled) {
                                        onSelectScenario(DemoHomeScenario.NORMAL)
                                    } else {
                                        onRequestEnableBluetooth()
                                    }
                                },
                            )
                        }
                    }

                    uiState.scenario == DemoHomeScenario.ERROR -> {
                        item(key = "state_error") {
                            HomeErrorCard(
                                message = uiState.errorMessage
                                    ?: "Unable to reach Bluetooth audio services.",
                                onRetry = {
                                    onDismissError()
                                    onSelectScenario(DemoHomeScenario.NORMAL)
                                },
                                onDismiss = {
                                    onDismissError()
                                    onSelectScenario(DemoHomeScenario.NORMAL)
                                },
                            )
                        }
                    }

                    uiState.devices.isEmpty() || uiState.scenario == DemoHomeScenario.NOTHING_PAIRED -> {
                        item(key = "state_nothing_paired") {
                            EmptyState(
                                title = "No paired audio devices",
                                body = "Pair earbuds, headphones, or a speaker to see live battery rings and sound controls here.",
                                iconRes = SynergyIcons.Headphones,
                                actionLabel = "Pair new device",
                                onAction = onOpenScan,
                            )
                        }
                    }

                    uiState.devices.none { it.isConnected } ||
                        uiState.scenario == DemoHomeScenario.NOTHING_CONNECTED -> {
                        item(key = "state_nothing_connected_card") {
                            NothingConnectedCard(
                                onOpenBluetoothSettings = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            },
                                        )
                                    }
                                },
                            )
                        }

                        item(key = "header_paired_only") {
                            SectionHeader(
                                title = "Paired",
                                count = uiState.devices.size,
                            )
                        }

                        itemsIndexed(
                            items = uiState.devices,
                            key = { _, device -> "paired_${device.id}" },
                        ) { index, device ->
                            StaggeredDeviceRowEntrance(index = index) {
                                with(sharedTransitionScope) {
                                    DeviceRow(
                                        title = device.name ?: "Unnamed audio device",
                                        subtitle = device.rowSubtitle(),
                                        kind = device.kind.toIllustrationKind(),
                                        supportStatus = device.supportStatus,
                                        supportLabel = supportStatusLabel(device.supportStatus),
                                        isConnected = false,
                                        onClick = { onOpenDevice(device.id) },
                                        modifier = Modifier.sharedBounds(
                                            sharedContentState = rememberSharedContentState(
                                                key = "device_card_${device.id}",
                                            ),
                                            animatedVisibilityScope = animatedVisibilityScope,
                                            boundsTransform = sharedBoundsTransform,
                                        ),
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        val connectedDevices = uiState.devices.filter { it.isConnected }
                        val heroDevice = uiState.activeDevice
                            ?: connectedDevices.firstOrNull()
                            ?: uiState.devices.first()
                        val alsoConnected = connectedDevices.filter { it.id != heroDevice.id }
                        val pairedDevices = uiState.devices.filter { !it.isConnected && it.id != heroDevice.id }

                        item(key = "hero_${heroDevice.id}") {
                            with(sharedTransitionScope) {
                                HeroDeviceCard(
                                    title = heroDevice.name ?: "Unnamed audio device",
                                    supportStatus = heroDevice.supportStatus,
                                    supportLabel = supportStatusLabel(heroDevice.supportStatus),
                                    isConnected = heroDevice.isConnected,
                                    illustrationKind = heroDevice.kind.toIllustrationKind(),
                                    noiseMode = heroDevice.noiseMode,
                                    pendingNoiseMode = if (uiState.pendingDeviceId == heroDevice.id) {
                                        uiState.pendingNoiseMode
                                    } else {
                                        null
                                    },
                                    supportedNoiseModes = supportedNoiseModesFor(heroDevice),
                                    activeStrengthLabel = activeStrengthLabelFor(heroDevice),
                                    batterySingle = heroDevice.battery.singlePercent,
                                    batteryLeft = heroDevice.battery.leftPercent,
                                    batteryRight = heroDevice.battery.rightPercent,
                                    batteryCase = heroDevice.battery.casePercent,
                                    isChargingLeft = heroDevice.battery.isChargingLeft == true,
                                    isChargingRight = heroDevice.battery.isChargingRight == true,
                                    isChargingCase = heroDevice.battery.isChargingCase == true,
                                    isChargingSingle = heroDevice.battery.isChargingSingle == true,
                                    rollbackMessage = uiState.errorMessage,
                                    onDismissRollback = onDismissError,
                                    onSelectNoiseMode = onSelectNoiseMode,
                                    onClick = { onOpenDevice(heroDevice.id) },
                                    cardModifier = Modifier.sharedBounds(
                                        sharedContentState = rememberSharedContentState(
                                            key = "device_card_${heroDevice.id}",
                                        ),
                                        animatedVisibilityScope = animatedVisibilityScope,
                                        boundsTransform = sharedBoundsTransform,
                                    ),
                                    illustrationModifier = Modifier.sharedElement(
                                        sharedContentState = rememberSharedContentState(
                                            key = "device_art_${heroDevice.id}",
                                        ),
                                        animatedVisibilityScope = animatedVisibilityScope,
                                        boundsTransform = sharedBoundsTransform,
                                    ),
                                    titleModifier = Modifier.sharedBounds(
                                        sharedContentState = rememberSharedContentState(
                                            key = "device_title_${heroDevice.id}",
                                        ),
                                        animatedVisibilityScope = animatedVisibilityScope,
                                        boundsTransform = sharedBoundsTransform,
                                    ),
                                )
                            }
                        }

                        if (alsoConnected.isNotEmpty()) {
                            item(key = "active_switcher") {
                                ActiveDeviceSwitcherStrip(
                                    connectedDevices = connectedDevices,
                                    activeDeviceId = heroDevice.id,
                                    onSelectActiveDevice = { deviceId ->
                                        if (hapticsEnabled) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        onSelectActiveDevice(deviceId)
                                    },
                                )
                            }

                            item(key = "header_also_connected") {
                                SectionHeader(
                                    title = "Also connected",
                                    count = alsoConnected.size,
                                )
                            }

                            itemsIndexed(
                                items = alsoConnected,
                                key = { _, device -> "connected_${device.id}" },
                            ) { index, device ->
                                StaggeredDeviceRowEntrance(index = index) {
                                    with(sharedTransitionScope) {
                                        DeviceRow(
                                            title = device.name ?: "Unnamed audio device",
                                            subtitle = device.rowSubtitle(),
                                            kind = device.kind.toIllustrationKind(),
                                            supportStatus = device.supportStatus,
                                            supportLabel = supportStatusLabel(device.supportStatus),
                                            isConnected = true,
                                            onClick = { onOpenDevice(device.id) },
                                            modifier = Modifier.sharedBounds(
                                                sharedContentState = rememberSharedContentState(
                                                    key = "device_card_${device.id}",
                                                ),
                                                animatedVisibilityScope = animatedVisibilityScope,
                                                boundsTransform = sharedBoundsTransform,
                                            ),
                                        )
                                    }
                                }
                            }
                        }

                        if (pairedDevices.isNotEmpty()) {
                            item(key = "header_paired") {
                                SectionHeader(
                                    title = "Paired",
                                    count = pairedDevices.size,
                                )
                            }

                            itemsIndexed(
                                items = pairedDevices,
                                key = { _, device -> "paired_${device.id}" },
                            ) { index, device ->
                                StaggeredDeviceRowEntrance(index = alsoConnected.size + index) {
                                    with(sharedTransitionScope) {
                                        DeviceRow(
                                            title = device.name ?: "Unnamed audio device",
                                            subtitle = device.rowSubtitle(),
                                            kind = device.kind.toIllustrationKind(),
                                            supportStatus = device.supportStatus,
                                            supportLabel = supportStatusLabel(device.supportStatus),
                                            isConnected = false,
                                            onClick = { onOpenDevice(device.id) },
                                            modifier = Modifier.sharedBounds(
                                                sharedContentState = rememberSharedContentState(
                                                    key = "device_card_${device.id}",
                                                ),
                                                animatedVisibilityScope = animatedVisibilityScope,
                                                boundsTransform = sharedBoundsTransform,
                                            ),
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
}

@Composable
private fun HomeTopBar(
    demoModeEnabled: Boolean,
    selectedScenario: DemoHomeScenario,
    onSelectScenario: (DemoHomeScenario) -> Unit,
    onOpenSettings: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = SynergyTheme.spacing.xs),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = SynergyTheme.spacing.screenMargin,
                        end = SynergyTheme.spacing.xs,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    AnimatedVisibility(visible = demoModeEnabled) {
                        Surface(
                            shape = RoundedCornerShape(SynergyTheme.radii.pill),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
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
                                    painter = painterResource(SynergyIcons.Demo),
                                    contentDescription = null,
                                    modifier = Modifier.size(SynergyTheme.spacing.md),
                                )
                                Text(
                                    text = "Demo mode",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.defaultMinSize(
                        minWidth = SynergyTheme.spacing.minTouchTarget,
                        minHeight = SynergyTheme.spacing.minTouchTarget,
                    ),
                ) {
                    Icon(
                        painter = painterResource(SynergyIcons.Settings),
                        contentDescription = "Settings",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            AnimatedVisibility(visible = demoModeEnabled) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = SynergyTheme.spacing.screenMargin),
                    horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(
                        items = DemoHomeScenario.entries,
                        key = { it.name },
                    ) { scenario ->
                        val isSelected = scenario == selectedScenario
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectScenario(scenario) },
                            shape = RoundedCornerShape(SynergyTheme.radii.pill),
                            label = {
                                Text(
                                    text = scenario.chipLabel(),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                )
                            },
                            leadingIcon = if (isSelected) {
                                {
                                    Icon(
                                        painter = painterResource(SynergyIcons.Check),
                                        contentDescription = null,
                                        modifier = Modifier.size(SynergyTheme.spacing.md),
                                    )
                                }
                            } else {
                                null
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            modifier = Modifier.defaultMinSize(
                                minHeight = SynergyTheme.spacing.minTouchTarget,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeBottomBar(
    onOpenScan: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(
                    horizontal = SynergyTheme.spacing.screenMargin,
                    vertical = SynergyTheme.spacing.sm,
                ),
        ) {
            Button(
                onClick = onOpenScan,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
            ) {
                Icon(
                    painter = painterResource(SynergyIcons.Add),
                    contentDescription = null,
                    modifier = Modifier.size(SynergyTheme.spacing.screenMargin),
                )
                Spacer(modifier = Modifier.width(SynergyTheme.spacing.xs))
                Text(
                    text = "Pair new device",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ActiveDeviceSwitcherStrip(
    connectedDevices: List<ManagedDevice>,
    activeDeviceId: String,
    onSelectActiveDevice: (String) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
    ) {
        Text(
            text = "Focus active device",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(
                items = connectedDevices,
                key = { "focus_${it.id}" },
            ) { device ->
                val isSelected = device.id == activeDeviceId
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectActiveDevice(device.id) },
                    shape = RoundedCornerShape(SynergyTheme.radii.pill),
                    label = {
                        Text(
                            text = device.name ?: "Unnamed audio device",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = if (isSelected) {
                        {
                            Icon(
                                painter = painterResource(SynergyIcons.BluetoothConnected),
                                contentDescription = null,
                                modifier = Modifier.size(SynergyTheme.spacing.md),
                            )
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.defaultMinSize(
                        minHeight = SynergyTheme.spacing.minTouchTarget,
                    ),
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    count: Int,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = SynergyTheme.spacing.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Surface(
            shape = RoundedCornerShape(SynergyTheme.radii.pill),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(
                    horizontal = SynergyTheme.spacing.sm,
                    vertical = SynergyTheme.spacing.xxs,
                ),
            )
        }
    }
}

@Composable
private fun BluetoothOffCard(
    onTurnOnBluetooth: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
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
                        painter = painterResource(SynergyIcons.BluetoothDisabled),
                        contentDescription = null,
                        modifier = Modifier.size(SynergyTheme.spacing.xl),
                    )
                }
            }

            Text(
                text = "Bluetooth is turned off",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Turn on Bluetooth to connect your earbuds, headphones, or speakers and inspect battery readings.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(SynergyTheme.spacing.xxs))
            Button(
                onClick = onTurnOnBluetooth,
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
                    text = "Turn on Bluetooth",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun NothingConnectedCard(
    onOpenBluetoothSettings: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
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
                        painter = painterResource(SynergyIcons.Bluetooth),
                        contentDescription = null,
                        modifier = Modifier.size(SynergyTheme.spacing.xl),
                    )
                }
            }

            Text(
                text = "No devices connected",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Power on your audio device or open system Bluetooth settings to reconnect.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(SynergyTheme.spacing.xxs))
            Button(
                onClick = onOpenBluetoothSettings,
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
                    text = "Open Bluetooth settings",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun HomeErrorCard(
    message: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SynergyTheme.radii.cardXl),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SynergyTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
            ) {
                Icon(
                    painter = painterResource(SynergyIcons.Warning),
                    contentDescription = null,
                    modifier = Modifier.size(SynergyTheme.spacing.lg),
                )
                Text(
                    text = "Connection error",
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SynergyTheme.spacing.sm),
            ) {
                Button(
                    onClick = onRetry,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = SynergyTheme.spacing.minTouchTarget),
                ) {
                    Text(
                        text = "Retry",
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

@Composable
private fun StaggeredDeviceRowEntrance(
    index: Int,
    content: @Composable () -> Unit,
) {
    val reducedMotion = SynergyMotion.isReducedMotion()
    var hasPlayedEntrance by rememberSaveable { mutableStateOf(false) }
    val skipInitialEntrance = reducedMotion || hasPlayedEntrance
    val progress = remember { Animatable(if (skipInitialEntrance) 1f else 0f) }
    val entranceSpec = SynergyMotion.spatialDefault<Float>()
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { SynergyTheme.spacing.md.toPx() }

    LaunchedEffect(skipInitialEntrance) {
        if (skipInitialEntrance) {
            progress.snapTo(1f)
        } else {
            val stepDelayMs = (SynergyMotion.CONNECT_BURST_DURATION_MS / 8L) * index.coerceAtMost(6)
            if (stepDelayMs > 0L) {
                delay(stepDelayMs)
            }
            progress.animateTo(targetValue = 1f, animationSpec = entranceSpec)
            hasPlayedEntrance = true
        }
    }

    Box(
        modifier = Modifier.graphicsLayer {
            alpha = progress.value.coerceIn(0f, 1f)
            translationY = (1f - progress.value) * slideOffsetPx
        },
    ) {
        content()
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

private fun supportStatusLabel(status: SupportStatus): String = when (status) {
    SupportStatus.VERIFIED -> "Verified"
    SupportStatus.BETA -> "Beta"
    SupportStatus.PLANNED -> "Basic"
}

private fun DemoHomeScenario.chipLabel(): String = when (this) {
    DemoHomeScenario.NORMAL -> "Normal"
    DemoHomeScenario.LOADING -> "Loading"
    DemoHomeScenario.NO_PERMISSION -> "No permission"
    DemoHomeScenario.BLUETOOTH_OFF -> "BT off"
    DemoHomeScenario.NOTHING_PAIRED -> "Nothing paired"
    DemoHomeScenario.NOTHING_CONNECTED -> "Disconnected"
    DemoHomeScenario.SINGLE_DEVICE -> "Single"
    DemoHomeScenario.ERROR -> "Error"
}

private fun supportedNoiseModesFor(device: ManagedDevice): List<NoiseMode> =
    if (Capability.NOISE_CONTROL in device.capabilities) {
        listOf(
            NoiseMode.NOISE_CANCELLING,
            NoiseMode.OFF,
            NoiseMode.TRANSPARENCY,
            NoiseMode.ADAPTIVE,
        )
    } else {
        emptyList()
    }

private fun activeStrengthLabelFor(device: ManagedDevice): String? = when (device.noiseMode) {
    NoiseMode.NOISE_CANCELLING -> device.ancStrength?.let { level ->
        val tier = when (level) {
            1 -> "Light"
            2 -> "Balanced"
            3 -> "Deep"
            else -> "Level $level"
        }
        "ANC · $tier"
    }

    NoiseMode.TRANSPARENCY -> device.transparencyStrength?.let { level ->
        val tier = when (level) {
            1 -> "Light"
            2 -> "Balanced"
            3 -> "Clear"
            else -> "Level $level"
        }
        "Transparency · $tier"
    }

    NoiseMode.OFF,
    NoiseMode.ADAPTIVE,
    null,
    -> null
}

private fun ManagedDevice.rowSubtitle(): String {
    val supportText = supportStatusLabel(supportStatus)
    val connectionText = if (isConnected) "Connected" else "Not connected"
    val batteryText = when {
        !isConnected -> null
        battery.leftPercent != null || battery.rightPercent != null -> {
            val left = battery.leftPercent?.let { "$it%" } ?: "--"
            val right = battery.rightPercent?.let { "$it%" } ?: "--"
            "L $left · R $right"
        }
        battery.singlePercent != null -> "${battery.singlePercent}%"
        else -> null
    }
    return listOfNotNull(supportText, connectionText, batteryText).joinToString(separator = " · ")
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun HomePreviewHost(uiState: HomeUiState) {
    SharedTransitionLayout {
        AnimatedVisibility(visible = true) {
            HomeScreen(
                uiState = uiState,
                sharedTransitionScope = this@SharedTransitionLayout,
                animatedVisibilityScope = this,
                onRefresh = {},
                onSelectScenario = {},
                onSelectNoiseMode = {},
                onSelectActiveDevice = {},
                onOpenDevice = {},
                onOpenScan = {},
                onOpenSettings = {},
                onDismissError = {},
            )
        }
    }
}

@Preview(
    name = "Light",
    uiMode = Configuration.UI_MODE_NIGHT_NO,
    showBackground = true,
)
@Composable
private fun HomeLightPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.LIGHT,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        HomePreviewHost(
            uiState = HomeUiState(
                scenario = DemoHomeScenario.NORMAL,
                devices = listOf(
                    ManagedDevice(
                        id = "demo-redmi-buds-6",
                        name = "Redmi Buds 6",
                        kind = DeviceKind.EARBUDS,
                        supportStatus = SupportStatus.BETA,
                        isConnected = true,
                        battery = BatteryStatus(
                            leftPercent = 82,
                            rightPercent = 78,
                            casePercent = 54,
                            isChargingCase = true,
                        ),
                        noiseMode = NoiseMode.NOISE_CANCELLING,
                        ancStrength = 3,
                        capabilities = setOf(
                            Capability.BATTERY_LEFT_RIGHT,
                            Capability.BATTERY_CASE,
                            Capability.NOISE_CONTROL,
                            Capability.ANC_STRENGTH,
                        ),
                    ),
                    ManagedDevice(
                        id = "demo-speaker",
                        name = "Living Room Speaker",
                        kind = DeviceKind.SPEAKER,
                        supportStatus = SupportStatus.PLANNED,
                        isConnected = true,
                        battery = BatteryStatus(singlePercent = 60),
                    ),
                ),
            ),
        )
    }
}

@Preview(
    name = "Dark",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    showBackground = true,
)
@Composable
private fun HomeDarkPreview() {
    SynergyTheme(
        themeMode = SynergyThemeMode.DARK,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    ) {
        HomePreviewHost(
            uiState = HomeUiState(
                scenario = DemoHomeScenario.BLUETOOTH_OFF,
                isBluetoothEnabled = false,
            ),
        )
    }
}
