package io.github.aotlover9baseeth.synergy.data

import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyColorSource
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Immutable snapshot of user-configurable application preferences.
 *
 * M1 stores preferences in memory via [AppSettingsStore]; M2 adds DataStore persistence.
 */
data class AppSettingsState(
    val themeMode: SynergyThemeMode = SynergyThemeMode.SYSTEM,
    val colorSource: SynergyColorSource = SynergyColorSource.DYNAMIC,
    val hapticsEnabled: Boolean = true,
    val reduceMotion: Boolean = false,
    val connectPopupEnabled: Boolean = true,
    val ongoingNotificationEnabled: Boolean = false,
    val autoApplyEq: Boolean = false,
    val demoModeEnabled: Boolean = true,
    val micVisualizerOptIn: Boolean = false,
)

/**
 * In-memory reactive store backing [AppSettingsState] during M1.
 */
class AppSettingsStore(
    initialState: AppSettingsState = AppSettingsState(),
) {
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<AppSettingsState> = _state.asStateFlow()

    fun update(transform: (AppSettingsState) -> AppSettingsState) {
        _state.update(transform)
    }

    fun setThemeMode(mode: SynergyThemeMode) {
        _state.update { it.copy(themeMode = mode) }
    }

    fun setColorSource(source: SynergyColorSource) {
        _state.update { it.copy(colorSource = source) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        _state.update { it.copy(hapticsEnabled = enabled) }
    }

    fun setReduceMotion(enabled: Boolean) {
        _state.update { it.copy(reduceMotion = enabled) }
    }

    fun setConnectPopupEnabled(enabled: Boolean) {
        _state.update { it.copy(connectPopupEnabled = enabled) }
    }

    fun setOngoingNotificationEnabled(enabled: Boolean) {
        _state.update { it.copy(ongoingNotificationEnabled = enabled) }
    }

    fun setAutoApplyEq(enabled: Boolean) {
        _state.update { it.copy(autoApplyEq = enabled) }
    }

    fun setDemoModeEnabled(enabled: Boolean) {
        _state.update { it.copy(demoModeEnabled = enabled) }
    }

    fun setMicVisualizerOptIn(optIn: Boolean) {
        _state.update { it.copy(micVisualizerOptIn = optIn) }
    }

    fun resetDefaults() {
        _state.value = AppSettingsState()
    }
}
