# M4 Implementation Report (Extras, Polish, Release Prep)

Completed M4 implementation across app lifecycle, background services, Quick Settings, Glance widget, connect alerts, performance/lint polish, and documentation:

1. **Process-Shared Container & Lifecycle:**
   - Added `SynergyApplication` owning the single `SynergyContainer` and starting background services idempotently; updated `MainActivity` to consume `SynergyApplication.containerFrom(this)`.
2. **System Extras (§7.8):**
   - `SynergyConnectionService` + `SynergyNotificationHelper`: ongoing foreground service (`FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE`) with battery/mode summary and `ANC`/`Normal`/`Transparency` actions, stopping automatically when unsupported or disconnected.
   - `SynergyQuickSettingsTileService`: live subtitle updates, unavailable state when unsupported, tap-to-cycle via `NoiseModeCycleHelper`, and long-press `QS_TILE_PREFERENCES`.
   - `SynergyGlanceWidget` + `SynergyWidgetReceiver` + `synergy_widget_info.xml`: resizable dynamic-color Glance `1.1.1` widget with quick mode `ActionCallback`s.
   - `AutoEqCoordinator`: applies saved per-device EQ profiles on new connections when enabled.
   - `ConnectPopupOverlayManager`: renders `ConnectPopupCard` inside a `TYPE_APPLICATION_OVERLAY` window when granted overlay permission, or falls back cleanly to a heads-up notification.
3. **Polish, Performance, R8 & Documentation:**
   - Added `baseline-prof.txt`, `androidx.profileinstaller:1.4.1`, and Glance/service/serialization rules in `proguard-rules.pro`.
   - Fixed `.offset` composition-phase lint warnings in `DeviceComponents.kt` and `EqualizerScreen.kt`, and immutable state set warning in `SynergyNavHost.kt`.
   - Added `README.md`, `CHANGELOG.md`, and `M4SystemExtrasTest.kt`.
