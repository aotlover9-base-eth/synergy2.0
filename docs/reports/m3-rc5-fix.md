# M3-rc5 CI Fix Report

Inspected GitHub Actions run `52571376182` (`m3-rc4`). All `:core:*` tests, all `lintDebug` checks, `:app:assembleRelease`, `DemoAndViewModelTest`, `SynergyPersistenceAndHybridTest`, `AppSmokeTest`, and 3/4 tests in `M3ControlAndEqIntegrationTest` passed.

Fixed the single remaining coroutine test teardown race in `M3ControlAndEqIntegrationTest.kt`:
- Moved `Dispatchers.setMain(testDispatcher)` / `Dispatchers.resetMain()` into `@Before` / `@After` hooks (`runTest(testDispatcher)`) so `Dispatchers.Main` is never reset inside `finally` before `runTest` finishes cleaning up ViewModel `stateIn(viewModelScope)` collectors.
