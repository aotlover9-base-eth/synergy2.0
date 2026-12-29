package io.github.aotlover9baseeth.synergy.ui.navigation

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.aotlover9baseeth.synergy.R
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceKind
import io.github.aotlover9baseeth.synergy.bluetooth.DiagnosticLevel
import io.github.aotlover9baseeth.synergy.bluetooth.ManagedDevice
import io.github.aotlover9baseeth.synergy.designsystem.illustrations.DeviceIllustrationKind
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyMotion
import io.github.aotlover9baseeth.synergy.di.SynergyContainer
import kotlin.math.roundToInt
import io.github.aotlover9baseeth.synergy.protocol.Capability
import io.github.aotlover9baseeth.synergy.protocol.NoiseMode
import io.github.aotlover9baseeth.synergy.ui.screens.ConnectPopupCard
import io.github.aotlover9baseeth.synergy.ui.screens.DeviceDetailScreen
import io.github.aotlover9baseeth.synergy.ui.screens.DiagnosticsScreen
import io.github.aotlover9baseeth.synergy.ui.screens.EqualizerScreen
import io.github.aotlover9baseeth.synergy.ui.screens.HomeScreen
import io.github.aotlover9baseeth.synergy.ui.screens.OnboardingScreen
import io.github.aotlover9baseeth.synergy.ui.screens.ScanScreen
import io.github.aotlover9baseeth.synergy.ui.screens.SettingsScreen
import io.github.aotlover9baseeth.synergy.ui.state.DeviceDetailUiState
import io.github.aotlover9baseeth.synergy.ui.state.DeviceDetailViewModel
import io.github.aotlover9baseeth.synergy.ui.state.EqualizerViewModel
import io.github.aotlover9baseeth.synergy.ui.state.HomeViewModel
import io.github.aotlover9baseeth.synergy.ui.state.ScanViewModel
import io.github.aotlover9baseeth.synergy.ui.state.SettingsViewModel
import kotlinx.coroutines.launch

private object SynergyRoutes {
    const val ARG_DEVICE_ID: String = "deviceId"
    const val ONBOARDING: String = "onboarding"
    const val HOME: String = "home"
    const val DEVICE_DETAIL: String = "device/{$ARG_DEVICE_ID}"
    const val EQUALIZER: String = "equalizer/{$ARG_DEVICE_ID}"
    const val SCAN: String = "scan"
    const val SETTINGS: String = "settings"
    const val DIAGNOSTICS: String = "diagnostics"

    fun deviceDetail(deviceId: String): String = "device/${Uri.encode(deviceId)}"
    fun equalizer(deviceId: String): String = "equalizer/${Uri.encode(deviceId)}"
}

/**
 * Top-level Compose navigation graph wrapped in [SharedTransitionLayout] for hero-card
 * shared-element transitions and hosting runtime Bluetooth permission / enable launchers
 * and the [ConnectPopupCard] overlay.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SynergyNavHost(
    container: SynergyContainer,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val copiedReportMessage = stringResource(R.string.copied_redacted_report)
    val btSettingsUnavailableMessage = stringResource(R.string.bluetooth_settings_unavailable)

    val currentDevices by container.repository.managedDevices.collectAsStateWithLifecycle()
    val appSettings by container.preferencesStore.state.collectAsStateWithLifecycle()
    val hasConnectPermission by container.repository.liveHasConnectPermission.collectAsStateWithLifecycle()
    val isPrefsLoaded by container.preferencesStore.isLoaded.collectAsStateWithLifecycle()
    val isOnboardingCompleted by container.preferencesStore.onboardingCompleted.collectAsStateWithLifecycle()
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route

    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        coroutineScope.launch {
            container.bluetoothInventory.refresh()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    val enableBluetoothLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { _ ->
        coroutineScope.launch {
            container.bluetoothInventory.refresh()
        }
    }

    val requestBluetoothPermissions: () -> Unit = {
        bluetoothPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
            ),
        )
    }

    val requestEnableBluetooth: () -> Unit = {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT,
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            runCatching {
                enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            }.onFailure {
                openSystemBluetoothSettings(context, btSettingsUnavailableMessage)
            }
        } else {
            requestBluetoothPermissions()
        }
    }

    var connectPopupDevice by remember { mutableStateOf<ManagedDevice?>(null) }
    var connectPopupVisible by remember { mutableStateOf(false) }
    var lastDemoMode by remember { mutableStateOf(appSettings.demoModeEnabled) }
    var previousConnectedIds by remember {
        mutableStateOf(
            container.repository.managedDevices.value
                .filter { it.isConnected }
                .map { it.id }
                .toSet(),
        )
    }

    LaunchedEffect(currentDevices, appSettings.connectPopupEnabled, appSettings.demoModeEnabled) {
        val currentConnectedIds = currentDevices
            .filter { it.isConnected }
            .map { it.id }
            .toSet()

        if (appSettings.demoModeEnabled != lastDemoMode) {
            lastDemoMode = appSettings.demoModeEnabled
            previousConnectedIds = currentConnectedIds
            return@LaunchedEffect
        }

        val newlyConnectedId = (currentConnectedIds - previousConnectedIds).firstOrNull()
        previousConnectedIds = currentConnectedIds

        if (newlyConnectedId != null &&
            appSettings.connectPopupEnabled &&
            currentRoute != SynergyRoutes.ONBOARDING &&
            currentRoute != SynergyRoutes.SCAN
        ) {
            val connectedDevice = currentDevices.firstOrNull { it.id == newlyConnectedId }
            if (connectedDevice != null) {
                connectPopupDevice = connectedDevice
                connectPopupVisible = true
            }
        }
    }

    LaunchedEffect(isPrefsLoaded, isOnboardingCompleted, currentRoute) {
        if (isPrefsLoaded && isOnboardingCompleted && currentRoute == SynergyRoutes.ONBOARDING) {
            navController.navigate(SynergyRoutes.HOME) {
                popUpTo(SynergyRoutes.ONBOARDING) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    val startDestination = remember {
        if (container.preferencesStore.onboardingCompleted.value) {
            SynergyRoutes.HOME
        } else {
            SynergyRoutes.ONBOARDING
        }
    }

    val reducedMotion = SynergyMotion.isReducedMotion()
    val effectsFastFloat = SynergyMotion.effectsFast<Float>()
    val spatialDefaultOffset = SynergyMotion.spatialDefault<IntOffset>()

    Box(modifier = modifier.fillMaxSize()) {
        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            NavHost(
                navController = navController,
                startDestination = startDestination,
                modifier = Modifier.fillMaxSize(),
                enterTransition = {
                    when {
                        reducedMotion -> EnterTransition.None
                        targetState.destination.route == SynergyRoutes.DEVICE_DETAIL ->
                            fadeIn(animationSpec = effectsFastFloat)
                        else ->
                            fadeIn(animationSpec = effectsFastFloat) +
                                slideInHorizontally(animationSpec = spatialDefaultOffset) { fullWidth ->
                                    (fullWidth * 0.08f).roundToInt()
                                }
                    }
                },
                exitTransition = {
                    when {
                        reducedMotion -> ExitTransition.None
                        targetState.destination.route == SynergyRoutes.DEVICE_DETAIL ||
                            initialState.destination.route == SynergyRoutes.DEVICE_DETAIL ->
                            fadeOut(animationSpec = effectsFastFloat)
                        else ->
                            fadeOut(animationSpec = effectsFastFloat) +
                                slideOutHorizontally(animationSpec = spatialDefaultOffset) { fullWidth ->
                                    -(fullWidth * 0.04f).roundToInt()
                                }
                    }
                },
                popEnterTransition = {
                    when {
                        reducedMotion -> EnterTransition.None
                        initialState.destination.route == SynergyRoutes.DEVICE_DETAIL ->
                            fadeIn(animationSpec = effectsFastFloat)
                        else ->
                            fadeIn(animationSpec = effectsFastFloat) +
                                slideInHorizontally(animationSpec = spatialDefaultOffset) { fullWidth ->
                                    -(fullWidth * 0.04f).roundToInt()
                                }
                    }
                },
                popExitTransition = {
                    when {
                        reducedMotion -> ExitTransition.None
                        initialState.destination.route == SynergyRoutes.DEVICE_DETAIL ->
                            fadeOut(animationSpec = effectsFastFloat)
                        else ->
                            fadeOut(animationSpec = effectsFastFloat) +
                                slideOutHorizontally(animationSpec = spatialDefaultOffset) { fullWidth ->
                                    (fullWidth * 0.08f).roundToInt()
                                }
                    }
                },
            ) {
                composable(route = SynergyRoutes.ONBOARDING) {
                    OnboardingScreen(
                        isBluetoothGranted = hasConnectPermission,
                        onRequestBluetoothPermission = requestBluetoothPermissions,
                        onFinish = {
                            container.preferencesStore.setDemoModeEnabled(false)
                            container.preferencesStore.setOnboardingCompleted(true)
                            navController.navigate(SynergyRoutes.HOME) {
                                popUpTo(SynergyRoutes.ONBOARDING) { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                        onTryDemo = {
                            container.preferencesStore.setDemoModeEnabled(true)
                            container.preferencesStore.setOnboardingCompleted(true)
                            navController.navigate(SynergyRoutes.HOME) {
                                popUpTo(SynergyRoutes.ONBOARDING) { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                    )
                }

                composable(route = SynergyRoutes.HOME) {
                    val homeViewModel: HomeViewModel = viewModel(
                        factory = container.homeViewModelFactory(),
                    )
                    val uiState by homeViewModel.uiState.collectAsStateWithLifecycle()

                    HomeScreen(
                        uiState = uiState,
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@composable,
                        onRefresh = homeViewModel::refresh,
                        onSelectScenario = homeViewModel::setDemoScenario,
                        onSelectNoiseMode = { mode -> homeViewModel.setNoiseMode(mode) },
                        onSelectActiveDevice = homeViewModel::selectActiveDevice,
                        onOpenDevice = { deviceId ->
                            navController.navigate(SynergyRoutes.deviceDetail(deviceId)) {
                                launchSingleTop = true
                            }
                        },
                        onOpenScan = {
                            navController.navigate(SynergyRoutes.SCAN) {
                                launchSingleTop = true
                            }
                        },
                        onOpenSettings = {
                            navController.navigate(SynergyRoutes.SETTINGS) {
                                launchSingleTop = true
                            }
                        },
                        onDismissError = homeViewModel::dismissError,
                        onRequestBluetoothPermission = requestBluetoothPermissions,
                        onRequestEnableBluetooth = requestEnableBluetooth,
                    )
                }

                composable(
                    route = SynergyRoutes.DEVICE_DETAIL,
                    arguments = listOf(
                        navArgument(SynergyRoutes.ARG_DEVICE_ID) {
                            type = NavType.StringType
                        },
                    ),
                ) { backStackEntry ->
                    val encodedId = backStackEntry.arguments
                        ?.getString(SynergyRoutes.ARG_DEVICE_ID)
                        .orEmpty()
                    val deviceId = Uri.decode(encodedId)
                    val detailViewModel: DeviceDetailViewModel = viewModel(
                        key = "device_detail_$deviceId",
                        factory = container.deviceDetailViewModelFactory(deviceId),
                    )
                    val uiState by detailViewModel.uiState.collectAsStateWithLifecycle()

                    DeviceDetailScreen(
                        uiState = uiState,
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@composable,
                        onBack = { navController.popBackStack() },
                        onSelectNoiseMode = detailViewModel::setNoiseMode,
                        onSelectStrength = { value ->
                            val device = uiState.device
                            val activeMode = uiState.pendingNoiseMode ?: device?.noiseMode
                            when (activeMode) {
                                NoiseMode.NOISE_CANCELLING -> detailViewModel.setAncStrength(value)
                                NoiseMode.TRANSPARENCY -> {
                                    if (device != null &&
                                        Capability.TRANSPARENCY_STRENGTH in device.capabilities
                                    ) {
                                        detailViewModel.setTransparencyStrength(value)
                                    } else {
                                        detailViewModel.setAmbientVolume(value)
                                    }
                                }
                                else -> Unit
                            }
                        },
                        onToggleTouchLock = detailViewModel::setTouchLock,
                        onToggleWearDetection = detailViewModel::setWearingDetection,
                        onRequestFindDevice = detailViewModel::requestFindDevice,
                        onConfirmFindDevice = detailViewModel::confirmFindDevice,
                        onStopFindDevice = detailViewModel::stopFindDevice,
                        onDismissFindDialog = detailViewModel::dismissFindDeviceConfirmation,
                        onOpenEqualizer = {
                            navController.navigate(SynergyRoutes.equalizer(deviceId)) {
                                launchSingleTop = true
                            }
                        },
                        onRenameAlias = { alias ->
                            detailViewModel.renameLocalAlias(alias.orEmpty())
                        },
                        onOverrideKind = { kind -> detailViewModel.setKindOverride(kind) },
                        onToggleInfoExpanded = {},
                        onToggleMoreDetails = detailViewModel::toggleMoreDetails,
                        onToggleRevealMac = detailViewModel::toggleMacReveal,
                        onCopyRedactedReport = {
                            val report = buildRedactedDeviceReport(uiState)
                            if (copyPlainTextToClipboard(
                                    context = context,
                                    label = "Synergy Device Report (Redacted)",
                                    text = report,
                                )
                            ) {
                                runCatching {
                                    Toast.makeText(
                                        context,
                                        copiedReportMessage,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }
                        },
                        onDismissError = detailViewModel::dismissError,
                        onRetryControlConnection = detailViewModel::retryVendorSession,
                    )
                }

                composable(
                    route = SynergyRoutes.EQUALIZER,
                    arguments = listOf(
                        navArgument(SynergyRoutes.ARG_DEVICE_ID) {
                            type = NavType.StringType
                        },
                    ),
                ) { backStackEntry ->
                    val encodedId = backStackEntry.arguments
                        ?.getString(SynergyRoutes.ARG_DEVICE_ID)
                        .orEmpty()
                    val deviceId = Uri.decode(encodedId)
                    val equalizerViewModel: EqualizerViewModel = viewModel(
                        key = "equalizer_$deviceId",
                        factory = container.equalizerViewModelFactory(deviceId),
                    )
                    val uiState by equalizerViewModel.uiState.collectAsStateWithLifecycle()

                    EqualizerScreen(
                        uiState = uiState,
                        onBack = { navController.popBackStack() },
                        onToggleSliderView = {},
                        onSelectTarget = equalizerViewModel::selectTarget,
                        onBandChange = equalizerViewModel::setBandGain,
                        onSelectPreset = { preset -> equalizerViewModel.selectPreset(preset.id) },
                        onToggleBypass = equalizerViewModel::toggleBypass,
                        onReset = { equalizerViewModel.selectPreset(BUILTIN_FLAT_PRESET_ID) },
                        onSaveCustomPreset = { name -> equalizerViewModel.createCustomPreset(name) },
                        onDuplicatePreset = { preset -> equalizerViewModel.duplicatePreset(preset.id) },
                        onDeletePreset = { presetId -> equalizerViewModel.deleteCustomPreset(presetId) },
                        onExportJson = equalizerViewModel::exportCustomPresetsJson,
                        onImportJson = { rawJson -> equalizerViewModel.importPresetsJson(rawJson) },
                        onPreampChange = equalizerViewModel::setManualPreampDb,
                        onBassBoostChange = equalizerViewModel::setBassBoostPercent,
                        onVirtualizerChange = equalizerViewModel::setVirtualizerPercent,
                        onToggleTestPlayback = equalizerViewModel::toggleTestAudio,
                        onToggleMicVisualizer = {
                            container.preferencesStore.setMicVisualizerOptIn(
                                !appSettings.micVisualizerOptIn,
                            )
                        },
                        onClearDeviceEqForStacking = { equalizerViewModel.setDeviceEqActive(false) },
                        onDismissMessage = equalizerViewModel::dismissError,
                        onToggleSessionZeroFallback = {
                            equalizerViewModel.setAllowSessionZeroFallback(
                                !uiState.allowSessionZeroFallback,
                            )
                        },
                    )
                }

                composable(route = SynergyRoutes.SCAN) {
                    val scanViewModel: ScanViewModel = viewModel(
                        factory = container.scanViewModelFactory(),
                    )
                    val uiState by scanViewModel.uiState.collectAsStateWithLifecycle()

                    LaunchedEffect(Unit) {
                        if (!uiState.isScanning && uiState.radarBlips.isEmpty()) {
                            scanViewModel.startScan()
                        }
                    }

                    ScanScreen(
                        uiState = uiState,
                        onBack = {
                            scanViewModel.stopScan()
                            navController.popBackStack()
                        },
                        onToggleAudioFilter = scanViewModel::setAudioDevicesOnly,
                        onToggleScanning = {
                            if (uiState.isScanning) {
                                scanViewModel.stopScan()
                            } else {
                                scanViewModel.startScan()
                            }
                        },
                        onPairDevice = scanViewModel::pairWithCompanionDeviceManager,
                        onOpenDevice = { targetId ->
                            scanViewModel.stopScan()
                            navController.navigate(SynergyRoutes.deviceDetail(targetId)) {
                                launchSingleTop = true
                            }
                        },
                        onPairViaAndroidChooser = {
                            scanViewModel.pairWithCompanionDeviceManager("")
                        },
                        onConnectBurstFinished = {
                            val pairedId = uiState.connectBurstDevice?.id
                            scanViewModel.dismissConnectBurst()
                            if (pairedId != null &&
                                container.repository.managedDevices.value.any { it.id == pairedId }
                            ) {
                                navController.navigate(SynergyRoutes.deviceDetail(pairedId)) {
                                    popUpTo(SynergyRoutes.SCAN) { inclusive = true }
                                    launchSingleTop = true
                                }
                            } else {
                                navController.popBackStack()
                            }
                        },
                        onOpenSystemBluetoothSettings = {
                            openSystemBluetoothSettings(context, btSettingsUnavailableMessage)
                        },
                        onConsumeAssociationIntent = scanViewModel::consumePendingAssociationIntent,
                        onAssociationResult = scanViewModel::onCompanionPairingResult,
                    )
                }

                composable(route = SynergyRoutes.SETTINGS) {
                    val settingsViewModel: SettingsViewModel = viewModel(
                        factory = container.settingsViewModelFactory(),
                    )
                    val uiState by settingsViewModel.uiState.collectAsStateWithLifecycle()

                    SettingsScreen(
                        uiState = uiState,
                        onBack = { navController.popBackStack() },
                        onSelectThemeMode = settingsViewModel::setThemeMode,
                        onSelectColorSource = settingsViewModel::setColorSource,
                        onToggleHaptics = settingsViewModel::setHapticsEnabled,
                        onToggleReduceMotion = settingsViewModel::setReduceMotion,
                        onToggleConnectPopup = { enabled ->
                            settingsViewModel.setConnectPopupEnabled(enabled)
                            if (enabled && !android.provider.Settings.canDrawOverlays(context)) {
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                        },
                        onToggleOngoingNotification = { enabled ->
                            settingsViewModel.setOngoingNotificationEnabled(enabled)
                            if (enabled &&
                                android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS,
                                ) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onToggleAutoApplyEq = settingsViewModel::setAutoApplyEq,
                        onToggleDemoMode = settingsViewModel::setDemoModeEnabled,
                        onPreviewConnectPopup = {
                            val previewDevice = container.repository.activeDevice.value
                                ?: container.repository.managedDevices.value.firstOrNull { it.isConnected }
                                ?: container.repository.managedDevices.value.firstOrNull()
                            if (previewDevice != null) {
                                connectPopupDevice = previewDevice
                                connectPopupVisible = true
                            }
                        },
                        onOpenDiagnostics = {
                            navController.navigate(SynergyRoutes.DIAGNOSTICS) {
                                launchSingleTop = true
                            }
                        },
                    )
                }

                composable(route = SynergyRoutes.DIAGNOSTICS) {
                    val settingsViewModel: SettingsViewModel = viewModel(
                        factory = container.settingsViewModelFactory(),
                    )
                    val uiState by settingsViewModel.uiState.collectAsStateWithLifecycle()
                    var selectedDiagnosticLevel by remember {
                        mutableStateOf<DiagnosticLevel?>(null)
                    }

                    DiagnosticsScreen(
                        logs = uiState.diagnosticLogs,
                        selectedLevel = selectedDiagnosticLevel,
                        onSelectLevel = { level ->
                            selectedDiagnosticLevel = level
                            settingsViewModel.setMinLevelFilter(level ?: DiagnosticLevel.DEBUG)
                        },
                        onClearLogs = settingsViewModel::clearDiagnosticLogs,
                        redactedReportText = settingsViewModel.buildRedactedShareText(),
                        onBack = { navController.popBackStack() },
                    )
                }
            }
        }

        val popupDevice = connectPopupDevice
        ConnectPopupCard(
            deviceName = popupDevice?.name?.takeIf { it.isNotBlank() } ?: "Audio device",
            kind = (popupDevice?.kind ?: DeviceKind.EARBUDS).toIllustrationKind(),
            noiseMode = popupDevice?.noiseMode,
            batterySummary = formatBatterySummary(popupDevice),
            visible = connectPopupVisible && popupDevice != null,
            onOpenDevice = {
                connectPopupVisible = false
                popupDevice?.id?.let { targetId ->
                    navController.navigate(SynergyRoutes.deviceDetail(targetId)) {
                        launchSingleTop = true
                    }
                }
            },
            onDismiss = { connectPopupVisible = false },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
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

private fun formatBatterySummary(device: ManagedDevice?): String {
    if (device == null) return NOT_AVAILABLE
    val battery = device.battery
    if (!battery.hasAnyReading) return NOT_AVAILABLE
    val parts = buildList {
        battery.singlePercent?.let { add("$it%") }
        battery.leftPercent?.let { add("L $it%") }
        battery.rightPercent?.let { add("R $it%") }
        battery.casePercent?.let { add("Case $it%") }
    }
    return if (parts.isEmpty()) NOT_AVAILABLE else parts.joinToString(separator = " · ")
}

private fun buildRedactedDeviceReport(uiState: DeviceDetailUiState): String {
    val device = uiState.device ?: return "Synergy Device Report (Redacted)\nNo device loaded."
    val profile = device.connectionProfile
    val capabilitiesText = if (device.capabilities.isEmpty()) {
        NOT_AVAILABLE
    } else {
        device.capabilities.joinToString { it.name }
    }
    val uuidText = if (device.serviceUuids.isEmpty()) {
        NOT_AVAILABLE
    } else {
        device.serviceUuids.joinToString()
    }
    return buildString {
        appendLine("Synergy Device Report (Redacted)")
        appendLine("Name: ${device.name ?: NOT_AVAILABLE}")
        appendLine("Original Name: ${uiState.originalName ?: NOT_AVAILABLE}")
        appendLine("Kind: ${device.kind.name}")
        appendLine("Support Status: ${device.supportStatus.name}")
        appendLine("Driver: ${device.driverId ?: NOT_AVAILABLE}")
        appendLine("Connected: ${device.isConnected}")
        appendLine("Transport: ${profile.transportType.name}")
        appendLine(
            "Profiles: A2DP=${profile.isA2dpConnected}, " +
                "HFP=${profile.isHfpConnected}, BLE=${profile.isBleConnected}",
        )
        appendLine("Active Codec: ${profile.activeCodec ?: NOT_AVAILABLE}")
        appendLine("Firmware: ${device.firmwareVersion ?: NOT_AVAILABLE}")
        appendLine("Masked MAC: ${uiState.maskedMacAddress.ifBlank { NOT_AVAILABLE }}")
        appendLine("Capabilities: $capabilitiesText")
        appendLine("Service UUIDs: $uuidText")
    }
}

private fun copyPlainTextToClipboard(
    context: Context,
    label: String,
    text: String,
): Boolean = runCatching {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return false
    manager.setPrimaryClip(ClipData.newPlainText(label, text))
    true
}.getOrDefault(false)

private fun openSystemBluetoothSettings(
    context: Context,
    unavailableMessage: String,
) {
    val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(intent)
    }.onFailure {
        runCatching {
            Toast.makeText(
                context,
                unavailableMessage,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
}

private const val BUILTIN_FLAT_PRESET_ID: String = "builtin_flat"
private const val NOT_AVAILABLE: String = "Not available"
