# Synergy Progress

## Current Milestone
- **M1 — Design system and experience:** All screens, animations, and Demo Mode wired; triggering `m1-rc1` CI gate.

## Completed
- [x] **M0 Gate (`m0-rc2`)** green & verified on `f86d51c1`
- [x] **Design Checkpoint:** `docs/DESIGN.md` approved
- [x] Added M1 Compose dependencies (`graphics-shapes 1.1.0`, `navigation-compose 2.10.2`, `lifecycle 2.11.1`, `kotlinx-serialization-json 1.13.0`) + OFL variable fonts (`Plus Jakarta Sans`, `DM Sans`, `Red Hat Mono`)
- [x] Built `:core:designsystem` (`SynergyTheme`, semantic/dynamic/light/dark/AMOLED palettes, `SynergyMotion` with `MotionScheme.expressive()`, 40 Material Symbols vector drawables, `DeviceIllustration` for 7 kinds, all M3 Expressive components & motion primitives)
- [x] Built `:core:audio` (`EqModels` with all 16 presets, auto-headroom, band interpolation, JSON import/export) & `:core:bluetooth` (`DeviceRepository`, `ManagedDevice`, `BatteryStatus`)
- [x] Built `DemoDeviceRepository` (all 6 demo devices & 8 Home scenarios), `AppSettingsStore`, all 5 ViewModels, and unit tests
- [x] Built all M1 screens (`OnboardingScreen`, `HomeScreen`, `DeviceDetailScreen`, `EqualizerScreen`, `ScanScreen`, `SettingsScreen`, `DiagnosticsScreen`, `ConnectPopupCard`), `SynergyNavHost` (`SharedTransitionLayout`), `SynergyContainer`, and `MainActivity`

## Next
- [ ] Verify `m1-rc1` CI (`test`, `lintDebug`, `assembleRelease`, GitHub pre-release)
- [ ] Install `m1-rc1` release APK on `f86d51c1` and hand over M1 visual & motion checklist for owner approval
- [ ] **M2:** Real Bluetooth discovery/profiles/classification/`CompanionDeviceManager` + `:core:protocol` codecs (Galaxy Buds2 + Redmi Buds 6) with fuzz & unit tests

## Open Problems & Risks
- Local `gradle` is not installed; CI runs on `ubuntu-latest` with Gradle `9.9.4`.
- Hardware `[VERIFY]` items remain pending until M2/M3 device tests.

## Hardware Test Results
- **M0 (`m0-rc2` on `f86d51c1`):** Installed signed release APK and opened blank Material 3 launcher cleanly.
