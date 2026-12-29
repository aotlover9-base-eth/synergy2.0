# M2-rc2 CI Fix Report

Inspected GitHub Actions run `52560192892` (`m2-rc1`) and resolved all reported failures and module warnings in one pass:

1. **`:app:compileDebugKotlin` / `:app:compileReleaseKotlin` (`SynergyViewModels.kt:1483`)**
   - Removed the duplicate `override fun onCleared()` inside `ScanViewModel`, keeping the complete implementation that cancels `scanJob`, calls `repo.stopScan()` when not in demo mode, and cancels `ownedScope`.
2. **`:core:protocol:test` (`GalaxyProtocolTest.kt:212-228`)**
   - Adjusted the `falseSomWithEmbeddedValid` fixture's declared size from `0x20` (which expected 36 trailing bytes when only 27 bytes followed in the test stream) to `0x06` (expects 10 bytes, straddles into `valid`, fails EOM/CRC, drops only the false `0xFD`, and recovers both `valid` frames).
3. **`:core:bluetooth:lintDebug` (`CompanionPairingManager.kt`, `AndroidBluetoothInventory.kt`)**
   - Annotated `CompanionPairingManager.startObservingPresence` and `stopObservingPresence` (which already guard via `hasObservePresencePermission()`) with `@SuppressLint("MissingPermission")` for standalone library lint analysis and removed obsolete `< Build.VERSION_CODES.S` checks.
   - Updated `AndroidBluetoothInventory.isDeviceConnectedSafely` to guard `BluetoothDevice.isConnected(int)` with `Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1` (`36.1`).
4. **Compiler Warnings**
   - Added `@ConsistentCopyVisibility` to `RedmiEqualizerCurve` and replaced ignored `runCatching` statements in `AndroidBluetoothInventory` and `GenericDriver` with explicit `try`/`catch`.
