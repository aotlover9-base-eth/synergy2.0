# M3-rc3 CI Fix Report

Inspected GitHub Actions run `52569126860` (`m3-rc2`). All `:core:*` tests, all `lintDebug` tasks, and `:app:assembleRelease` passed; `:app:compileDebugUnitTestKotlin` failed on a single import:

- Changed `EqEngineTarget` import in `M3ControlAndEqIntegrationTest.kt` from `io.github.aotlover9baseeth.synergy.audio.EqEngineTarget` to `io.github.aotlover9baseeth.synergy.ui.state.EqEngineTarget`.
