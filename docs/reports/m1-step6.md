# M1 Step 6 — Fix Remaining `:app` Compile Errors (`m1-rc3`)

- `:core:designsystem`, `:core:protocol`, `:core:bluetooth`, and `:core:audio` compiled and passed tests/lint on `m1-rc2`.
- Fixed all 4 `:app` compile errors reported by `m1-rc2`:
  - `SynergyNavHost.kt`: adapted `(String?) -> Unit` `onRenameAlias` callback to `renameLocalAlias(String)`.
  - `DiagnosticsScreen.kt`: added missing `androidx.compose.material3.FilledTonalButton` import.
  - `EqualizerScreen.kt`: hoisted `SynergyMotion.effectsFast<Float>()` out of `AnimatedContent`'s non-composable `transitionSpec` lambda.
  - `SynergyViewModels.kt`: fixed `DetailLocalFlags.copy(showFindSafetyConfirmation = true)` field name.
- Tagged `m1-rc3` for GitHub Actions verification.
