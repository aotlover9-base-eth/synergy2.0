package io.github.aotlover9baseeth.synergy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyTheme
import io.github.aotlover9baseeth.synergy.di.SynergyContainer
import io.github.aotlover9baseeth.synergy.ui.navigation.SynergyNavHost
import kotlinx.coroutines.launch

/**
 * Single-activity entry point hosting [SynergyTheme], shared process container,
 * and [SynergyNavHost].
 */
class MainActivity : ComponentActivity() {

    private val container: SynergyContainer
        get() = SynergyApplication.containerFrom(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = container
        appContainer.startBackgroundServices()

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
