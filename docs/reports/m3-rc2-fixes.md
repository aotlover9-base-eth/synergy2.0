# M3-rc2 CI Fix Report

Inspected GitHub Actions run `52568120678` (`m3-rc1`). All `:core:protocol`, `:core:bluetooth`, `:core:audio`, and `:core:designsystem` tests and lint checks passed; `:app` hit two Kotlin compilation errors:

1. `LiveBluetoothRepository.kt:743`: copied `initialState.lastError` into a local val `sessionLastError` so Kotlin allows smart-casting across module boundaries.
2. `SynergyViewModels.kt:765`: added missing `import kotlinx.coroutines.flow.asStateFlow`.
3. Also replaced unused `runCatching` cleanup calls in `PhoneEqEngine.kt` with explicit `try`/`catch` blocks to eliminate compiler warnings.
