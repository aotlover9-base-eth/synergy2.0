# M1 Gate Report (`m1-rc4`)

- **CI Run:** `52555320424` — **SUCCESS** (`gradle test lintDebug assembleRelease --continue` in 4m18s)
- **Release:** `https://github.com/aotlover9-base-eth/synergy2.0/releases/tag/m1-rc4`
- **APK:** `https://github.com/aotlover9-base-eth/synergy2.0/releases/download/m1-rc4/app-release.apk`
- **Fixes across RCs:**
  - `m1-rc1` -> `m1-rc2`: marked `cookieBackdropShape()` and `sunnyBurstShape()` `@Composable` (since `RoundedPolygon.toShape()` is `@Composable` in Material 3 `1.5.0`).
  - `m1-rc2` -> `m1-rc3`: fixed 4 `:app` Kotlin compile errors (`renameLocalAlias` lambda adapter, missing `FilledTonalButton` import, hoisted `SynergyMotion.effectsFast()` out of `AnimatedContent` `transitionSpec`, `DetailLocalFlags.showFindSafetyConfirmation`).
  - `m1-rc3` -> `m1-rc4`: resolved `LocalContextGetResourceValueCall` lint error in `SynergyNavHost.kt` using `stringResource(...)`.
- **Verification:** All module unit tests, `lintDebug`, and signed R8 release APK passed on CI. Awaiting owner visual/motion verification on hardware.
