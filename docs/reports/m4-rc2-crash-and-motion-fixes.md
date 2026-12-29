# M4-RC2 Report: Crash Fixes & Motion Smoothness Optimization

## 1. Root Cause of Theme-Switch & Button Crashes
- `SynergyRadii.pill` is `9999.dp`, while `SynergyMotion.spatialFast()` uses Material 3 Expressive's underdamped `MotionScheme.expressive().fastSpatialSpec()`, which overshoots its target.
- Four animated controls passed `SynergyTheme.radii.pill` (`9999.dp`) into `animateDpAsState` toward `segmentSelected` (`20.dp`) or `sm` (`12.dp`):
  - `SettingsScreen.kt` -> `ThemeModeOptionChip` (switching System / Light / Dark / AMOLED / Dynamic / Synergy chips)
  - `DeviceComponents.kt` -> `NoiseModeSwitch` (switching between Normal/Transparency and ANC/Adaptive)
  - `DeviceComponents.kt` -> `StrengthSelector` (pressing/selecting ANC or Transparency strength pills)
  - `EqualizerScreen.kt` -> `EngineTargetSwitch` (switching Phone / Earbuds EQ target)
- Animating `9999.dp -> 20.dp` with an underdamped spring overshoots below `0.dp` (around `-900.dp`) on the next frame, causing `RoundedCornerShape(...)` (`CornerBasedShape.createOutline`) to throw `IllegalArgumentException: Corner size in Px can't be negative`.
- **Fix:** Added `SynergyRadii.pillAnimated = 28.dp` and `SynergyRadii.zero = 0.dp` in `SynergyShapes.kt`, switched all animated capsule corner morphs to `pillAnimated` (`28.dp` -> stays geometrically capsule at `48.dp+` height and never overshoots negative), and clamped `.coerceAtLeast(zero)` defensively on all animated `Dp` corners and widths (`ThemeModeOptionChip`, `NoiseModeSwitch`, `StrengthSelector`, `EngineTargetSwitch`, `PresetChips`, `PagerDotIndicators`).
- Also hardened `SynergyPreferencesStore.enqueuePersist` so non-cancellation `DataStore` exceptions do not kill `Dispatchers.IO`.
- Verified `m4-rc3` on `f86d51c1` (`24069PC21I`) via ADB and caught a release-only R8 full-mode startup crash (`java.lang.RuntimeException: Failed to create an instance of androidx.work.impl.WorkDatabase` from `WorkManagerInitializer`): DEX inspection confirmed `WorkDatabase_Impl` had `dm=0` (its `<init>()` constructor was stripped under R8 full mode). Added explicit Room/WorkManager keep rules (`* extends androidx.room.RoomDatabase` and `androidx.work.impl.WorkDatabase_Impl`) in `app/proguard-rules.pro` for `m4-rc4`.

## 2. Animation, Transition & Rendering Smoothness Fixes
- **`SynergyNavHost`:** Replaced Compose Navigation's slow 700ms default cross-fade with `SynergyMotion`-driven expressive horizontal glide + `effectsFast` fade, using pure fade on `device/{deviceId}` so `SharedTransitionLayout` container transform leads without sliding conflict.
- **`HomeScreen` <-> `DeviceDetailScreen` container transform:** Unified `"device_title_$id"` to `sharedBounds` on both sides with matching `SynergyMotion.spatialDefault<Rect>()` `BoundsTransform`, added `BoundsTransform` to `device_card_` and `device_art_`, and guarded `StaggeredDeviceRowEntrance` with `rememberSaveable` so back-navigation does not flicker rows to `alpha = 0f` and replay entrance over `sharedBounds`.
- **`NoiseModeSwitch` & `EngineTargetSwitch`:** Removed `BoxWithConstraints` subcomposition and per-frame composition `width`/`offset`/`clip(RoundedCornerShape(...))` allocations; moved sliding/morphing thumb rendering into `Modifier.drawBehind` using continuous float index (`animateFloatAsState`), clamped corner radius, and static segment clips.
- **`DeviceIllustration`, `BatteryRing`, `HeroDeviceCard`, `HeroIllustrationCard`, `EqCurveEditor`, `SynergyShapes`, `SynergyTheme`, `MainActivity`:**
  - Read `animate*AsState` inside `Canvas` / `drawBehind` / `graphicsLayer` instead of delegating with `by` in composition.
  - Memoized `cookieBackdropShape()`, `sunnyBurstShape()`, `MotionScheme.expressive()`, `ColorScheme`, `semanticColors`, and radial glow `Brush` instances.
  - Added `SideEffect` system bar contrast sync (`isAppearanceLightStatusBars` / `isAppearanceLightNavigationBars`) in `MainActivity` for seamless Light / Dark / AMOLED transitions.
