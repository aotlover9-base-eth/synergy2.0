# Synergy Progress

## Current Milestone
- **M1 — Design system and experience:** **CI GREEN (`m1-rc4`)** — awaiting owner look-and-motion review on the release APK before marking M1 verified; ready to proceed into **M2** (`:core:protocol` + real Bluetooth).

## Completed
- [x] **M0 Gate (`m0-rc2`)** green & verified on `f86d51c1`
- [x] **Design Checkpoint:** `docs/DESIGN.md` approved
- [x] Added M1 Compose dependencies (`graphics-shapes 1.1.0`, `navigation-compose 2.10.2`, `lifecycle 2.11.1`, `kotlinx-serialization-json 1.13.0`) + OFL variable fonts
- [x] Built `:core:designsystem` (`SynergyTheme`, semantic/dynamic/light/dark/AMOLED palettes, `SynergyMotion` with `MotionScheme.expressive()`, 40 Material Symbols vector drawables, `DeviceIllustration` for 7 kinds, all M3 Expressive components & motion primitives)
- [x] Built `:core:audio` (`EqModels` with all 16 presets, auto-headroom, band interpolation, JSON import/export) & `:core:bluetooth` (`DeviceRepository`, `ManagedDevice`, `BatteryStatus`)
- [x] Built `DemoDeviceRepository` (all 6 demo devices & 8 Home scenarios), `AppSettingsStore`, all 5 ViewModels, and unit tests
- [x] Built all M1 screens (`OnboardingScreen`, `HomeScreen`, `DeviceDetailScreen`, `EqualizerScreen`, `ScanScreen`, `SettingsScreen`, `DiagnosticsScreen`, `ConnectPopupCard`), `SynergyNavHost` (`SharedTransitionLayout`), `SynergyContainer`, and `MainActivity`
- [x] **M1 Gate (`m1-rc4`) CI green** (Run `52555320424`: `test`, `lintDebug`, R8-minified signed `assembleRelease`, GitHub pre-release `m1-rc4`)

## Next
- [ ] Owner: test `m1-rc4` `app-release.apk` look & motion across all Demo Mode screens/states
- [ ] **M2:** Clone protocol references into `.refs/`, implement `:core:protocol` (Galaxy Buds2 + Redmi Buds 6 codecs, CRC16, SAFER+ auth, fuzz tests), `docs/PROTOCOLS.md`, `NOTICE`, real Bluetooth discovery/profiles/classification/`CompanionDeviceManager`, best-effort battery, DataStore persistence

## Open Problems & Risks
- Local `gradle` is not installed; CI runs on `ubuntu-latest` with Gradle `9.9.4`.
- Hardware `[VERIFY]` items remain pending until M2/M3 device tests.

## Hardware Test Results
- **M0 (`m0-rc2` on `f86d51c1`):** Installed signed release APK and opened blank Material 3 launcher cleanly.
- **M1 (`m1-rc4`):** CI green (`52555320424`); awaiting owner look-and-motion verification on device.
