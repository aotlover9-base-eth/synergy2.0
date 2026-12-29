# M4-RC5 Report: Scan Discovery & CompanionDeviceManager Chooser Fix

## Root Causes Diagnosed
1. **Empty `CompanionDeviceManager` system chooser (`Choose a device to be managed by Synergy`):**
   - `CompanionPairingManager.buildAssociationRequest(audioOnly = true)` previously attached strict `addServiceUuid(...)` filters (`A2DP_SINK`, `HFP`, `HSP`, `ASHA`, `LE_AUDIO_ASCS`, `TMAP`, `XIAOMI_FD2D`, `XIAOMI_MIWEAR`). Consumer earbuds/headphones almost never include those 128-bit UUIDs inside unbonded Classic Inquiry EIR or primary BLE ADV packets, causing Android's CDM chooser to hide all nearby devices.
   - Additionally, `LiveBluetoothRepository.startScan()` left BLE scanning running while launching CDM, contending with `com.android.companiondevicemanager`.
   - **Fix:** Switched `CompanionPairingManager.buildAssociationRequest(...)` to permissive Classic (`BluetoothDeviceFilter`) + BLE (`BluetoothLeDeviceFilter`) filters and stopped Synergy's active scan before launching `CompanionDeviceManager.associate(...)`.
2. **Classic-only & dual-mode pairing-mode devices missing from radar/list:**
   - `LiveBluetoothRepository.startScan()` previously ran only `bluetoothLeScanner.startScan(...)` without Classic Bluetooth Inquiry (`BluetoothAdapter.startDiscovery()` + `BluetoothDevice.ACTION_FOUND`).
   - **Fix:** Added permission-checked Classic Inquiry discovery alongside BLE scanning, merged RSSI/class/name updates into `_scannedDevices`, expanded `DeviceClassifier` keyword coverage (including `airdopes`, `rockerz`, `soundcore`, `freebuds`, etc.), and ordered unbonded discovered devices above already-bonded devices.
3. **Already-paired devices opening an empty pairing chooser & instant `isScanning = false`:**
   - `ScanViewModel.startScan()` previously reset `isScanning = false` in a `finally` block right after `repo.startScan()` returned; wired `ScanViewModel` to observe `HybridDeviceRepository.liveIsScanning` in Live Mode so `"Stop"` and the radar sweep track the active 12s scan.
   - Separated `ScanScreen` into **"Available to pair"** (`Pair` via CDM) and **"Already paired on this phone"** (`Open` directly to Device Detail), plus a fallback `"Launch Android companion chooser"` button.
