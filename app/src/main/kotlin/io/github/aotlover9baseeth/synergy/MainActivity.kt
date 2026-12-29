package io.github.aotlover9baseeth.synergy

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyTheme
import io.github.aotlover9baseeth.synergy.di.SynergyContainer
import io.github.aotlover9baseeth.synergy.ui.navigation.SynergyNavHost
import kotlinx.coroutines.launch

/**
 * Single-activity entry point hosting [SynergyTheme], Bluetooth inventory lifecycle,
 * and [SynergyNavHost].
 */
class MainActivity : ComponentActivity() {

    private val container: SynergyContainer
        get() = ViewModelProvider(this)[SynergyContainerHolder::class.java].container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = container
        appContainer.bluetoothInventory.start()

        setContent {
            val settingsState by appContainer.preferencesStore.state.collectAsStateWithLifecycle()
            val isPrefsLoaded by appContainer.preferencesStore.isLoaded.collectAsStateWithLifecycle()

            SynergyTheme(
                themeMode = settingsState.themeMode,
                colorSource = settingsState.colorSource,
                reduceMotion = settingsState.reduceMotion,
                hapticsEnabled = settingsState.hapticsEnabled,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    if (isPrefsLoaded) {
                        SynergyNavHost(
                            container = appContainer,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            container.bluetoothInventory.refresh()
        }
    }
}

internal class SynergyContainerHolder(
    application: Application,
) : AndroidViewModel(application) {
    val container: SynergyContainer = SynergyContainer(application)

    override fun onCleared() {
        container.bluetoothInventory.stop()
        super.onCleared()
    }
}
