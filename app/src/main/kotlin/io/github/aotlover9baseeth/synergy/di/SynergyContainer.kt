package io.github.aotlover9baseeth.synergy.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import io.github.aotlover9baseeth.synergy.audio.EqTestAudioPlayer
import io.github.aotlover9baseeth.synergy.audio.PhoneEqEngine
import io.github.aotlover9baseeth.synergy.bluetooth.AndroidBluetoothInventory
import io.github.aotlover9baseeth.synergy.bluetooth.CompanionPairingManager
import io.github.aotlover9baseeth.synergy.data.DemoDeviceRepository
import io.github.aotlover9baseeth.synergy.data.HybridDeviceRepository
import io.github.aotlover9baseeth.synergy.data.LiveBluetoothRepository
import io.github.aotlover9baseeth.synergy.data.SynergyPreferencesStore
import io.github.aotlover9baseeth.synergy.system.AutoEqCoordinator
import io.github.aotlover9baseeth.synergy.system.BackgroundExtrasCoordinator
import io.github.aotlover9baseeth.synergy.system.ConnectPopupOverlayManager
import io.github.aotlover9baseeth.synergy.system.SynergyNotificationHelper
import io.github.aotlover9baseeth.synergy.ui.state.DeviceDetailViewModel
import io.github.aotlover9baseeth.synergy.ui.state.EqualizerViewModel
import io.github.aotlover9baseeth.synergy.ui.state.HomeViewModel
import io.github.aotlover9baseeth.synergy.ui.state.ScanViewModel
import io.github.aotlover9baseeth.synergy.ui.state.SettingsViewModel
import kotlinx.coroutines.flow.map

/**
 * Hand-written dependency container for `:app` holding shared stores, Bluetooth inventory,
 * repositories, and [ViewModelProvider.Factory] builders for screen ViewModels.
 */
class SynergyContainer(
    context: Context,
) {
    private val appContext = context.applicationContext

    val preferencesStore: SynergyPreferencesStore = SynergyPreferencesStore(appContext)
    val bluetoothInventory: AndroidBluetoothInventory = AndroidBluetoothInventory(appContext)
    val companionPairingManager: CompanionPairingManager = CompanionPairingManager(appContext)
    val demoRepository: DemoDeviceRepository = DemoDeviceRepository()
    val liveRepository: LiveBluetoothRepository = LiveBluetoothRepository(
        context = appContext,
        inventory = bluetoothInventory,
        pairingManager = companionPairingManager,
    )
    val phoneEqEngine: PhoneEqEngine = PhoneEqEngine(appContext).apply { start() }
    val eqTestAudioPlayer: EqTestAudioPlayer = EqTestAudioPlayer()
    val repository: HybridDeviceRepository = HybridDeviceRepository(
        demoRepository = demoRepository,
        liveRepository = liveRepository,
        preferencesStore = preferencesStore,
    )
    val notificationHelper: SynergyNotificationHelper = SynergyNotificationHelper(appContext)
    val connectPopupManager: ConnectPopupOverlayManager = ConnectPopupOverlayManager(
        context = appContext,
        notificationHelper = notificationHelper,
    )
    val autoEqCoordinator: AutoEqCoordinator = AutoEqCoordinator(
        managedDevicesFlow = repository.managedDevices,
        preferencesFlow = preferencesStore.snapshot.map { snap ->
            AutoEqCoordinator.projectInput(
                settings = snap.settings,
                customPresets = snap.customEqPresets,
                perDevicePresetIds = snap.perDevicePresetIds,
            )
        },
        phoneEqEngine = phoneEqEngine,
        onDiagnosticNote = { deviceId, note ->
            liveRepository.recordSystemDiagnostic(note, deviceId)
        },
    )
    val backgroundExtrasCoordinator: BackgroundExtrasCoordinator = BackgroundExtrasCoordinator(
        context = appContext,
        inventory = bluetoothInventory,
        repository = repository,
        preferencesStore = preferencesStore,
        connectPopupManager = connectPopupManager,
    )

    @Volatile
    private var backgroundStarted = false

    /** Starts process-wide inventory, Auto-EQ, and M4 background coordinators idempotently. */
    fun startBackgroundServices() {
        if (backgroundStarted) return
        synchronized(this) {
            if (backgroundStarted) return
            backgroundStarted = true
            notificationHelper.ensureChannels()
            bluetoothInventory.start()
            autoEqCoordinator.start()
            backgroundExtrasCoordinator.start()
        }
    }

    /** Factory creating [HomeViewModel] backed by [repository] and [preferencesStore]. */
    fun homeViewModelFactory(): ViewModelProvider.Factory = singleFactory {
        HomeViewModel(
            repo = repository,
            preferencesStore = preferencesStore,
        )
    }

    /** Factory creating [DeviceDetailViewModel] scoped to [deviceId]. */
    fun deviceDetailViewModelFactory(deviceId: String): ViewModelProvider.Factory = singleFactory {
        DeviceDetailViewModel(
            deviceId = deviceId,
            repo = repository,
            preferencesStore = preferencesStore,
        )
    }

    /** Factory creating [EqualizerViewModel] scoped to [deviceId]. */
    fun equalizerViewModelFactory(deviceId: String): ViewModelProvider.Factory = singleFactory {
        EqualizerViewModel(
            deviceId = deviceId,
            repo = repository,
            preferencesStore = preferencesStore,
            phoneEqEngine = phoneEqEngine,
            testAudioPlayer = eqTestAudioPlayer,
        )
    }

    /** Factory creating [ScanViewModel] backed by [repository] and [preferencesStore]. */
    fun scanViewModelFactory(): ViewModelProvider.Factory = singleFactory {
        ScanViewModel(
            repo = repository,
            preferencesStore = preferencesStore,
        )
    }

    /** Factory creating [SettingsViewModel] backed by [repository] and [preferencesStore]. */
    fun settingsViewModelFactory(): ViewModelProvider.Factory = singleFactory {
        SettingsViewModel(
            repo = repository,
            preferencesStore = preferencesStore,
        )
    }

    private inline fun <reified VM : ViewModel> singleFactory(
        crossinline creator: () -> VM,
    ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(VM::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return creator() as T
        }
    }
}
