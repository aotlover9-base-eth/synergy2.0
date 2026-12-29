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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyTheme
import io.github.aotlover9baseeth.synergy.di.SynergyContainer
import io.github.aotlover9baseeth.synergy.ui.navigation.SynergyNavHost

/**
 * Single-activity entry point hosting [SynergyTheme] and [SynergyNavHost].
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = ViewModelProvider(this)[SynergyContainerHolder::class.java].container

        setContent {
            val settingsState by container.settingsStore.state.collectAsStateWithLifecycle()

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
                    SynergyNavHost(
                        container = container,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

internal class SynergyContainerHolder : ViewModel() {
    val container: SynergyContainer = SynergyContainer()
}
