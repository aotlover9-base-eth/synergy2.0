# M2-rc3 CI Fix Report

Inspected GitHub Actions run `52561198223` (`m2-rc2`). All builds (`assembleRelease`), all lint checks (`lintDebug`), `:core:protocol:test`, `:core:bluetooth:test`, `:core:audio:test`, `:core:designsystem:test`, and 14/15 `:app` unit tests passed.

Fixed the single remaining test failure in `SynergyPersistenceAndHybridTest.kt`:
- Added `advanceUntilIdle()` after `hybrid.clearDiagnosticLogs()` in `hybridRepository_switchesBetweenLiveAndDemoAndDelegatesCommands` so `HybridDeviceRepository.diagnosticLogs` (`stateIn` on `StandardTestDispatcher`) processes the upstream `StateFlow` clear emission before asserting emptiness.
