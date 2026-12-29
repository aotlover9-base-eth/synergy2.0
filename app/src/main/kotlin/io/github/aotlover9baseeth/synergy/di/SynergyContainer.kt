package io.github.aotlover9baseeth.synergy.di

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import io.github.aotlover9baseeth.synergy.data.AppSettingsStore
import io.github.aotlover9baseeth.synergy.data.DemoDeviceRepository
import io.github.aotlover9baseeth.synergy.ui.state.DeviceDetailViewModel
import io.github.aotlover9baseeth.synergy.ui.state.EqualizerViewModel
import io.github.aotlover9baseeth.synergy.ui.state.HomeViewModel
import io.github.aotlover9baseeth.synergy.ui.state.ScanViewModel
import io.github.aotlover9baseeth.synergy.ui.state.SettingsViewModel

/**
 * Hand-written dependency container for `:app` holding shared stores, repositories,
 * and [ViewModelProvider.Factory] builders for screen ViewModels.
 */
class SynergyContainer(
    val settingsStore: AppSettingsStore = AppSettingsStore(),
    val demoRepository: DemoDeviceRepository = DemoDeviceRepository(),
) {
    /** Factory creating [HomeViewModel] backed by [demoRepository] and [settingsStore]. */
    fun homeViewModelFactory(): ViewModelProvider.Factory = singleFactory {
        HomeViewModel(
            repo = demoRepository,
            settings = settingsStore,
        )
    }

    /** Factory creating [DeviceDetailViewModel] scoped to [deviceId]. */
    fun deviceDetailViewModelFactory(deviceId: String): ViewModelProvider.Factory = singleFactory {
        DeviceDetailViewModel(
            deviceId = deviceId,
            repo = demoRepository,
            settings = settingsStore,
        )
    }

    /** Factory creating [EqualizerViewModel] scoped to [deviceId]. */
    fun equalizerViewModelFactory(deviceId: String): ViewModelProvider.Factory = singleFactory {
        EqualizerViewModel(
            deviceId = deviceId,
            repo = demoRepository,
            settings = settingsStore,
        )
    }

    /** Factory creating [ScanViewModel] backed by [demoRepository]. */
    fun scanViewModelFactory(): ViewModelProvider.Factory = singleFactory {
        ScanViewModel(repo = demoRepository)
    }

    /** Factory creating [SettingsViewModel] backed by [demoRepository] and [settingsStore]. */
    fun settingsViewModelFactory(): ViewModelProvider.Factory = singleFactory {
        SettingsViewModel(
            repo = demoRepository,
            settingsStore = settingsStore,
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
