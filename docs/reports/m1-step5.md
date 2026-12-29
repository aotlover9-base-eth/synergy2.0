# M1 Step 5 — Fix `@Composable` `toShape()` in `SynergyShapes` (`m1-rc2`)

- `m1-rc1` failed on `:core:designsystem:compileDebugKotlin` / `compileReleaseKotlin` because `RoundedPolygon.toShape()` in Material 3 `1.5.0` is `@Composable`.
- Marked `cookieBackdropShape()` and `sunnyBurstShape()` in `SynergyShapes.kt` as `@Composable`, and removed the redundant `remember { ... }` wrapper around `cookieBackdropShape()` in `DeviceIllustration.kt`.
- Tagged `m1-rc2` for GitHub Actions verification.
