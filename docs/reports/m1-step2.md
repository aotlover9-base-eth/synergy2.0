# M1 Step 2 — Design Tokens, Vector Icons, EQ & Device Models

- Implemented `:core:designsystem` theme, semantic/dynamic/light/dark/AMOLED color schemes, variable typography (`tnum`), `MaterialShapes` expressive shapes, 4dp spacing scale, and `MotionScheme.expressive()` helpers with reduced-motion fallback.
- Added 40 Material Symbols Rounded vector XML drawables and `SynergyIcons.kt`.
- Implemented `:core:audio` `EqPreset` + all 16 built-in presets, auto-headroom, band interpolation, and JSON import/export (`EqModels.kt` + unit tests).
- Implemented `:core:bluetooth` `ManagedDevice`, `BatteryStatus`, `ConnectionProfile`, `DiagnosticLogEntry`, and `DeviceRepository` contract (+ unit tests).
