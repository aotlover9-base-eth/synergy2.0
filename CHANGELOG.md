# Changelog

All notable changes to **Synergy** are documented in this file.

## [1.0.0-rc1] - 2026-12-29

### Added
- **M4 System Extras, Polish & Release Prep:**
  - `SynergyApplication` process-wide singleton `SynergyContainer` shared across UI, services, tile, widget, and overlay manager.
  - `SynergyConnectionService` (`connectedDevice` foreground service) with ongoing battery/mode notification and quick `ANC`, `Normal`, and `Transparency` actions; automatically stops when no supported device is connected.
  - `SynergyQuickSettingsTileService` to cycle active device noise modes from Quick Settings (with live subtitle, unavailable states, and long-press `QS_TILE_PREFERENCES`).
  - `SynergyGlanceWidget` & `SynergyWidgetReceiver` (Glance `1.1.1` with dynamic color, clear disconnected state, battery summary, and mode toggles).
  - `AutoEqCoordinator` applying saved per-device EQ presets on connect with auto-headroom preamp and non-stacking awareness.
  - `ConnectPopupOverlayManager` (`SYSTEM_ALERT_WINDOW` Compose overlay with `ConnectPopupCard` + `IMPORTANT_HIGH` heads-up notification fallback).
  - Hand-written `baseline-prof.txt`, `androidx.profileinstaller:1.4.1`, tightened `proguard-rules.pro` R8 keep rules, `README.md`, and unit tests (`M4SystemExtrasTest`).
  - Replaced composition-phase `.offset(...)` on animated thumbs in `DeviceComponents` and `EqualizerScreen` with draw/layout-phase `.offset { IntOffset(...) }`.

### Added Earlier
- **M3 (`m3-rc5`):** RFCOMM transport (`AndroidRfcommConnector`), `SerializedCommandQueue` with timeout retry and exponential backoff, `GalaxyBuds2Driver`, `RedmiBuds6Driver`, `PhoneEqEngine` (`DynamicsProcessing` + `Equalizer` + `EqTestAudioPlayer`), Live vendor session wiring, and Diagnostics redacted hex logging.
- **M2 (`m2-rc3`):** Real Bluetooth discovery/inventory, `DeviceClassifier`, `CompanionDeviceManager` pairing/presence, `:core:protocol` codecs + SAFER+ auth + 10k fuzz tests, DataStore persistence, and `HybridDeviceRepository`.
- **M1 (`m1-rc4`):** `:core:designsystem`, `:core:audio` presets/interpolation/JSON, all 7 expressive screens driven by Demo Mode (`docs/DESIGN.md` approved).
- **M0 (`m0-rc2`):** 5-module Gradle skeleton, GitHub Actions CI, R8 release signing pipeline.
