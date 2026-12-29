package io.github.aotlover9baseeth.synergy.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.aotlover9baseeth.synergy.audio.EqPreset
import io.github.aotlover9baseeth.synergy.bluetooth.DeviceKind
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyColorSource
import io.github.aotlover9baseeth.synergy.designsystem.theme.SynergyThemeMode
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.synergyPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "synergy_prefs",
)

/**
 * Persisted snapshot of Synergy's user preferences, onboarding completion,
 * device metadata overrides, and custom equalizer configuration.
 */
data class SynergyPreferencesSnapshot(
    val settings: AppSettingsState = AppSettingsState(demoModeEnabled = false),
    val onboardingCompleted: Boolean = false,
    val localAliases: Map<String, String> = emptyMap(),
    val kindOverrides: Map<String, DeviceKind> = emptyMap(),
    val customEqPresets: List<EqPreset> = emptyList(),
    val perDevicePresetIds: Map<String, String> = emptyMap(),
)

/**
 * DataStore-backed reactive store persisting [AppSettingsState], onboarding status,
 * per-device local aliases and kind overrides, custom EQ presets, and per-device active EQ preset IDs.
 *
 * Updates mutate the in-memory [StateFlow] immediately so UI controls stay responsive while
 * serialized writes are persisted asynchronously via [DataStore]. Unit tests can also invoke
 * the `suspend` persistence methods directly with [createForTesting].
 */
class SynergyPreferencesStore(
    private val dataStore: DataStore<Preferences>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val defaultSettings: AppSettingsState = DEFAULT_PERSISTED_SETTINGS,
) {
    constructor(
        context: Context,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        defaultSettings: AppSettingsState = DEFAULT_PERSISTED_SETTINGS,
    ) : this(
        dataStore = context.applicationContext.synergyPreferencesDataStore,
        scope = scope,
        defaultSettings = defaultSettings,
    )

    private val writeMutex = Mutex()
    private val stateLock = Any()
    private val pendingMutations = AtomicInteger(0)

    private val initialSnapshot = SynergyPreferencesSnapshot(settings = defaultSettings)
    private val _snapshot = MutableStateFlow(initialSnapshot)
    val snapshot: StateFlow<SynergyPreferencesSnapshot> = _snapshot.asStateFlow()

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    private val _state = MutableStateFlow(initialSnapshot.settings)
    val state: StateFlow<AppSettingsState> = _state.asStateFlow()

    private val _onboardingCompleted = MutableStateFlow(initialSnapshot.onboardingCompleted)
    val onboardingCompleted: StateFlow<Boolean> = _onboardingCompleted.asStateFlow()

    private val _localAliases = MutableStateFlow(initialSnapshot.localAliases)
    val localAliases: StateFlow<Map<String, String>> = _localAliases.asStateFlow()

    private val _kindOverrides = MutableStateFlow(initialSnapshot.kindOverrides)
    val kindOverrides: StateFlow<Map<String, DeviceKind>> = _kindOverrides.asStateFlow()

    private val _customEqPresets = MutableStateFlow(initialSnapshot.customEqPresets)
    val customEqPresets: StateFlow<List<EqPreset>> = _customEqPresets.asStateFlow()

    private val _perDevicePresetIds = MutableStateFlow(initialSnapshot.perDevicePresetIds)
    val perDevicePresetIds: StateFlow<Map<String, String>> = _perDevicePresetIds.asStateFlow()

    init {
        scope.launch {
            dataStore.data
                .catch { exception ->
                    if (exception is IOException) {
                        emit(emptyPreferences())
                    } else {
                        throw exception
                    }
                }
                .collect { preferences ->
                    if (pendingMutations.get() == 0) {
                        setSnapshotInMemory(decodeSnapshot(preferences))
                    }
                    _isLoaded.value = true
                }
        }
    }

    /** Reads the latest persisted snapshot directly from [DataStore]. */
    suspend fun readPersistedSnapshot(): SynergyPreferencesSnapshot {
        val preferences = dataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }
            .first()
        val decoded = decodeSnapshot(preferences)
        setSnapshotInMemory(decoded)
        _isLoaded.value = true
        return decoded
    }

    fun update(transform: (AppSettingsState) -> AppSettingsState) {
        val updated = mutateSnapshotInMemory { current ->
            current.copy(settings = transform(current.settings))
        }
        enqueuePersist { prefs -> writeSettings(prefs, updated.settings) }
    }

    suspend fun saveSettings(settings: AppSettingsState) {
        persistSnapshotMutation(
            inMemoryUpdate = { it.copy(settings = settings) },
            persistBlock = { prefs -> writeSettings(prefs, settings) },
        )
    }

    fun setThemeMode(mode: SynergyThemeMode) {
        enqueueSnapshotMutation(
            inMemoryUpdate = { it.copy(settings = it.settings.copy(themeMode = mode)) },
            persistBlock = { prefs -> prefs[KEY_THEME_MODE] = mode.name },
        )
    }

    fun setColorSource(source: SynergyColorSource) {
        enqueueSnapshotMutation(
            inMemoryUpdate = { it.copy(settings = it.settings.copy(colorSource = source)) },
            persistBlock = { prefs -> prefs[KEY_COLOR_SOURCE] = source.name },
        )
    }

    fun setHapticsEnabled(enabled: Boolean) {
        enqueueSnapshotMutation(
            inMemoryUpdate = { it.copy(settings = it.settings.copy(hapticsEnabled = enabled)) },
            persistBlock = { prefs -> prefs[KEY_HAPTICS_ENABLED] = enabled },
        )
    }

    fun setReduceMotion(enabled: Boolean) {
        enqueueSnapshotMutation(
            inMemoryUpdate = { it.copy(settings = it.settings.copy(reduceMotion = enabled)) },
            persistBlock = { prefs -> prefs[KEY_REDUCE_MOTION] = enabled },
        )
    }

    fun setConnectPopupEnabled(enabled: Boolean) {
        enqueueSnapshotMutation(
            inMemoryUpdate = { it.copy(settings = it.settings.copy(connectPopupEnabled = enabled)) },
            persistBlock = { prefs -> prefs[KEY_CONNECT_POPUP_ENABLED] = enabled },
        )
    }

    fun setOngoingNotificationEnabled(enabled: Boolean) {
        enqueueSnapshotMutation(
            inMemoryUpdate = {
                it.copy(settings = it.settings.copy(ongoingNotificationEnabled = enabled))
            },
            persistBlock = { prefs -> prefs[KEY_ONGOING_NOTIFICATION_ENABLED] = enabled },
        )
    }

    fun setAutoApplyEq(enabled: Boolean) {
        enqueueSnapshotMutation(
            inMemoryUpdate = { it.copy(settings = it.settings.copy(autoApplyEq = enabled)) },
            persistBlock = { prefs -> prefs[KEY_AUTO_APPLY_EQ] = enabled },
        )
    }

    fun setDemoModeEnabled(enabled: Boolean) {
        enqueueSnapshotMutation(
            inMemoryUpdate = { it.copy(settings = it.settings.copy(demoModeEnabled = enabled)) },
            persistBlock = { prefs -> prefs[KEY_DEMO_MODE_ENABLED] = enabled },
        )
    }

    fun setMicVisualizerOptIn(optIn: Boolean) {
        enqueueSnapshotMutation(
            inMemoryUpdate = { it.copy(settings = it.settings.copy(micVisualizerOptIn = optIn)) },
            persistBlock = { prefs -> prefs[KEY_MIC_VISUALIZER_OPT_IN] = optIn },
        )
    }

    fun resetDefaults() {
        enqueueSnapshotMutation(
            inMemoryUpdate = { it.copy(settings = defaultSettings) },
            persistBlock = { prefs -> writeSettings(prefs, defaultSettings) },
        )
    }

    suspend fun resetDefaultsAndWait() {
        saveSettings(defaultSettings)
    }

    fun setOnboardingCompleted(completed: Boolean) {
        enqueueSnapshotMutation(
            inMemoryUpdate = { it.copy(onboardingCompleted = completed) },
            persistBlock = { prefs -> prefs[KEY_ONBOARDING_COMPLETED] = completed },
        )
    }

    suspend fun saveOnboardingCompleted(completed: Boolean) {
        persistSnapshotMutation(
            inMemoryUpdate = { it.copy(onboardingCompleted = completed) },
            persistBlock = { prefs -> prefs[KEY_ONBOARDING_COMPLETED] = completed },
        )
    }

    fun setLocalAlias(deviceId: String, alias: String?) {
        val trimmed = alias?.trim().orEmpty()
        enqueueSnapshotMutation(
            inMemoryUpdate = { current ->
                val updated = updateAliasMap(current.localAliases, deviceId, trimmed)
                current.copy(localAliases = updated)
            },
            persistBlock = { prefs ->
                val current = decodeStringMap(prefs[KEY_LOCAL_ALIASES])
                val updated = updateAliasMap(current, deviceId, trimmed)
                prefs[KEY_LOCAL_ALIASES] = json.encodeToString(updated)
            },
        )
    }

    suspend fun saveLocalAlias(deviceId: String, alias: String?) {
        val trimmed = alias?.trim().orEmpty()
        persistSnapshotMutation(
            inMemoryUpdate = { current ->
                val updated = updateAliasMap(current.localAliases, deviceId, trimmed)
                current.copy(localAliases = updated)
            },
            persistBlock = { prefs ->
                val current = decodeStringMap(prefs[KEY_LOCAL_ALIASES])
                val updated = updateAliasMap(current, deviceId, trimmed)
                prefs[KEY_LOCAL_ALIASES] = json.encodeToString(updated)
            },
        )
    }

    fun setKindOverride(deviceId: String, kind: DeviceKind?) {
        enqueueSnapshotMutation(
            inMemoryUpdate = { current ->
                val updated = updateKindMap(current.kindOverrides, deviceId, kind)
                current.copy(kindOverrides = updated)
            },
            persistBlock = { prefs ->
                val current = decodeKindMap(prefs[KEY_KIND_OVERRIDES])
                val updated = updateKindMap(current, deviceId, kind)
                prefs[KEY_KIND_OVERRIDES] = encodeKindMap(updated)
            },
        )
    }

    suspend fun saveKindOverride(deviceId: String, kind: DeviceKind?) {
        persistSnapshotMutation(
            inMemoryUpdate = { current ->
                val updated = updateKindMap(current.kindOverrides, deviceId, kind)
                current.copy(kindOverrides = updated)
            },
            persistBlock = { prefs ->
                val current = decodeKindMap(prefs[KEY_KIND_OVERRIDES])
                val updated = updateKindMap(current, deviceId, kind)
                prefs[KEY_KIND_OVERRIDES] = encodeKindMap(updated)
            },
        )
    }

    fun setCustomEqPresets(presets: List<EqPreset>) {
        val normalized = presets.map { it.copy(isBuiltIn = false) }
        enqueueSnapshotMutation(
            inMemoryUpdate = { it.copy(customEqPresets = normalized) },
            persistBlock = { prefs -> prefs[KEY_CUSTOM_EQ_PRESETS] = json.encodeToString(normalized) },
        )
    }

    suspend fun saveCustomEqPresets(presets: List<EqPreset>) {
        val normalized = presets.map { it.copy(isBuiltIn = false) }
        persistSnapshotMutation(
            inMemoryUpdate = { it.copy(customEqPresets = normalized) },
            persistBlock = { prefs -> prefs[KEY_CUSTOM_EQ_PRESETS] = json.encodeToString(normalized) },
        )
    }

    fun setDevicePresetId(deviceId: String, presetId: String?) {
        val trimmed = presetId?.trim().orEmpty()
        enqueueSnapshotMutation(
            inMemoryUpdate = { current ->
                val updated = updateAliasMap(current.perDevicePresetIds, deviceId, trimmed)
                current.copy(perDevicePresetIds = updated)
            },
            persistBlock = { prefs ->
                val current = decodeStringMap(prefs[KEY_PER_DEVICE_PRESET_IDS])
                val updated = updateAliasMap(current, deviceId, trimmed)
                prefs[KEY_PER_DEVICE_PRESET_IDS] = json.encodeToString(updated)
            },
        )
    }

    suspend fun saveDevicePresetId(deviceId: String, presetId: String?) {
        val trimmed = presetId?.trim().orEmpty()
        persistSnapshotMutation(
            inMemoryUpdate = { current ->
                val updated = updateAliasMap(current.perDevicePresetIds, deviceId, trimmed)
                current.copy(perDevicePresetIds = updated)
            },
            persistBlock = { prefs ->
                val current = decodeStringMap(prefs[KEY_PER_DEVICE_PRESET_IDS])
                val updated = updateAliasMap(current, deviceId, trimmed)
                prefs[KEY_PER_DEVICE_PRESET_IDS] = json.encodeToString(updated)
            },
        )
    }

    private fun enqueueSnapshotMutation(
        inMemoryUpdate: (SynergyPreferencesSnapshot) -> SynergyPreferencesSnapshot,
        persistBlock: (MutablePreferences) -> Unit,
    ) {
        mutateSnapshotInMemory(inMemoryUpdate)
        enqueuePersist(persistBlock)
    }

    private fun enqueuePersist(persistBlock: (MutablePreferences) -> Unit) {
        pendingMutations.incrementAndGet()
        scope.launch {
            try {
                writeMutex.withLock {
                    val committed = dataStore.edit(persistBlock)
                    if (pendingMutations.decrementAndGet() == 0) {
                        setSnapshotInMemory(decodeSnapshot(committed))
                    }
                }
            } catch (cancelled: CancellationException) {
                pendingMutations.decrementAndGet()
                throw cancelled
            } catch (_: Throwable) {
                pendingMutations.decrementAndGet()
            }
        }
    }

    private suspend fun persistSnapshotMutation(
        inMemoryUpdate: (SynergyPreferencesSnapshot) -> SynergyPreferencesSnapshot,
        persistBlock: (MutablePreferences) -> Unit,
    ) {
        pendingMutations.incrementAndGet()
        mutateSnapshotInMemory(inMemoryUpdate)
        try {
            writeMutex.withLock {
                val committed = dataStore.edit(persistBlock)
                if (pendingMutations.decrementAndGet() == 0) {
                    setSnapshotInMemory(decodeSnapshot(committed))
                }
                _isLoaded.value = true
            }
        } catch (throwable: Throwable) {
            pendingMutations.decrementAndGet()
            throw throwable
        }
    }

    private fun mutateSnapshotInMemory(
        transform: (SynergyPreferencesSnapshot) -> SynergyPreferencesSnapshot,
    ): SynergyPreferencesSnapshot = synchronized(stateLock) {
        val updated = transform(_snapshot.value)
        applySnapshotLocked(updated)
        updated
    }

    private fun setSnapshotInMemory(newSnapshot: SynergyPreferencesSnapshot) {
        synchronized(stateLock) {
            applySnapshotLocked(newSnapshot)
        }
    }

    private fun applySnapshotLocked(snapshot: SynergyPreferencesSnapshot) {
        _snapshot.value = snapshot
        _state.value = snapshot.settings
        _onboardingCompleted.value = snapshot.onboardingCompleted
        _localAliases.value = snapshot.localAliases
        _kindOverrides.value = snapshot.kindOverrides
        _customEqPresets.value = snapshot.customEqPresets
        _perDevicePresetIds.value = snapshot.perDevicePresetIds
    }

    private fun writeSettings(prefs: MutablePreferences, settings: AppSettingsState) {
        prefs[KEY_THEME_MODE] = settings.themeMode.name
        prefs[KEY_COLOR_SOURCE] = settings.colorSource.name
        prefs[KEY_HAPTICS_ENABLED] = settings.hapticsEnabled
        prefs[KEY_REDUCE_MOTION] = settings.reduceMotion
        prefs[KEY_CONNECT_POPUP_ENABLED] = settings.connectPopupEnabled
        prefs[KEY_ONGOING_NOTIFICATION_ENABLED] = settings.ongoingNotificationEnabled
        prefs[KEY_AUTO_APPLY_EQ] = settings.autoApplyEq
        prefs[KEY_DEMO_MODE_ENABLED] = settings.demoModeEnabled
        prefs[KEY_MIC_VISUALIZER_OPT_IN] = settings.micVisualizerOptIn
    }

    private fun decodeSnapshot(prefs: Preferences): SynergyPreferencesSnapshot {
        val themeMode = prefs[KEY_THEME_MODE]?.let { raw ->
            SynergyThemeMode.entries.firstOrNull { it.name == raw }
        } ?: defaultSettings.themeMode

        val colorSource = prefs[KEY_COLOR_SOURCE]?.let { raw ->
            SynergyColorSource.entries.firstOrNull { it.name == raw }
        } ?: defaultSettings.colorSource

        val settings = AppSettingsState(
            themeMode = themeMode,
            colorSource = colorSource,
            hapticsEnabled = prefs[KEY_HAPTICS_ENABLED] ?: defaultSettings.hapticsEnabled,
            reduceMotion = prefs[KEY_REDUCE_MOTION] ?: defaultSettings.reduceMotion,
            connectPopupEnabled = prefs[KEY_CONNECT_POPUP_ENABLED]
                ?: defaultSettings.connectPopupEnabled,
            ongoingNotificationEnabled = prefs[KEY_ONGOING_NOTIFICATION_ENABLED]
                ?: defaultSettings.ongoingNotificationEnabled,
            autoApplyEq = prefs[KEY_AUTO_APPLY_EQ] ?: defaultSettings.autoApplyEq,
            demoModeEnabled = prefs[KEY_DEMO_MODE_ENABLED] ?: defaultSettings.demoModeEnabled,
            micVisualizerOptIn = prefs[KEY_MIC_VISUALIZER_OPT_IN]
                ?: defaultSettings.micVisualizerOptIn,
        )

        return SynergyPreferencesSnapshot(
            settings = settings,
            onboardingCompleted = prefs[KEY_ONBOARDING_COMPLETED] ?: false,
            localAliases = decodeStringMap(prefs[KEY_LOCAL_ALIASES]),
            kindOverrides = decodeKindMap(prefs[KEY_KIND_OVERRIDES]),
            customEqPresets = decodeCustomEqPresets(prefs[KEY_CUSTOM_EQ_PRESETS]),
            perDevicePresetIds = decodeStringMap(prefs[KEY_PER_DEVICE_PRESET_IDS]),
        )
    }

    private fun decodeStringMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, String>>(raw)
        }.getOrDefault(emptyMap())
    }

    private fun decodeKindMap(raw: String?): Map<String, DeviceKind> {
        val encoded = decodeStringMap(raw)
        if (encoded.isEmpty()) return emptyMap()
        return buildMap {
            encoded.forEach { (deviceId, kindName) ->
                val kind = DeviceKind.entries.firstOrNull { it.name == kindName }
                if (kind != null) {
                    put(deviceId, kind)
                }
            }
        }
    }

    private fun encodeKindMap(map: Map<String, DeviceKind>): String {
        val serialized = map.mapValues { (_, kind) -> kind.name }
        return json.encodeToString(serialized)
    }

    private fun decodeCustomEqPresets(raw: String?): List<EqPreset> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<EqPreset>>(raw)
                .filter { it.id.isNotBlank() && it.name.isNotBlank() }
                .map { it.copy(isBuiltIn = false) }
        }.getOrDefault(emptyList())
    }

    private fun updateAliasMap(
        current: Map<String, String>,
        key: String,
        trimmedValue: String,
    ): Map<String, String> = if (trimmedValue.isEmpty()) {
        current - key
    } else {
        current + (key to trimmedValue)
    }

    private fun updateKindMap(
        current: Map<String, DeviceKind>,
        key: String,
        kind: DeviceKind?,
    ): Map<String, DeviceKind> = if (kind == null) {
        current - key
    } else {
        current + (key to kind)
    }

    companion object {
        val DEFAULT_PERSISTED_SETTINGS: AppSettingsState = AppSettingsState(
            demoModeEnabled = false,
        )

        private val json: Json = Json {
            ignoreUnknownKeys = true
        }

        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_COLOR_SOURCE = stringPreferencesKey("color_source")
        private val KEY_HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        private val KEY_REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        private val KEY_CONNECT_POPUP_ENABLED = booleanPreferencesKey("connect_popup_enabled")
        private val KEY_ONGOING_NOTIFICATION_ENABLED =
            booleanPreferencesKey("ongoing_notification_enabled")
        private val KEY_AUTO_APPLY_EQ = booleanPreferencesKey("auto_apply_eq")
        private val KEY_DEMO_MODE_ENABLED = booleanPreferencesKey("demo_mode_enabled")
        private val KEY_MIC_VISUALIZER_OPT_IN = booleanPreferencesKey("mic_visualizer_opt_in")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        private val KEY_LOCAL_ALIASES = stringPreferencesKey("local_aliases_json")
        private val KEY_KIND_OVERRIDES = stringPreferencesKey("kind_overrides_json")
        private val KEY_CUSTOM_EQ_PRESETS = stringPreferencesKey("custom_eq_presets_json")
        private val KEY_PER_DEVICE_PRESET_IDS = stringPreferencesKey("per_device_preset_ids_json")

        /**
         * Creates a test-isolated [SynergyPreferencesStore] backed by [PreferenceDataStoreFactory]
         * using a file inside [produceFile] (must end with `.preferences_pb`).
         */
        fun createForTesting(
            produceFile: () -> File,
            scope: CoroutineScope,
            defaultSettings: AppSettingsState = DEFAULT_PERSISTED_SETTINGS,
        ): SynergyPreferencesStore {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = produceFile,
            )
            return SynergyPreferencesStore(
                dataStore = dataStore,
                scope = scope,
                defaultSettings = defaultSettings,
            )
        }
    }
}
