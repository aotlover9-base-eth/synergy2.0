# M3-rc4 CI Fix Report

Inspected GitHub Actions run `52570070076` (`m3-rc3`). All `:core:*` tests, all `lintDebug` tasks, and `:app:assembleRelease` passed; `:app:compileDebugUnitTestKotlin` failed on line 298 of `M3ControlAndEqIntegrationTest.kt`:

- Replaced `RedmiFrame.encode(...)` with `RedmiMessage(...).encode()` (and removed the unused `RedmiFrame` import), since `RedmiMessage.encode()` encodes response frames (`status = 0x00`) directly.
