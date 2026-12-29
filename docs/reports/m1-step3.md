# M1 Step 3 — Expressive Components, Illustrations, Demo Repository, ViewModels

- Implemented `DeviceIllustration` (layered Compose `Canvas` vectors for all 7 `DeviceIllustrationKind` categories inside `MaterialShapes.Cookie12Sided` + semantic mode auras) with Light/Dark/200%-font `@Preview`s.
- Implemented `DeviceComponents` (`SupportBadge`, `BatteryRing`, `NoiseModeSwitch`, `StrengthSelector`, `HeroDeviceCard`, `DeviceRow`, `InfoTile`, `EmptyState`, `PermissionCard`, `SynergyLoadingIndicator`) with Light/Dark/200%-font `@Preview`s.
- Implemented `ExpressiveComponents` (`EqCurveEditor`, `PresetChips`, `ScanRadar`, `ConnectBurst`) with `androidx.graphics.shapes.Morph`, playback-gated liquid wave, haptic step ticks, and Light/Dark/200%-font `@Preview`s.
- Implemented `DemoDeviceRepository`, `AppSettingsStore`, all 5 ViewModels (`Home`, `DeviceDetail`, `Equalizer`, `Scan`, `Settings`), and `DemoAndViewModelTest`.
