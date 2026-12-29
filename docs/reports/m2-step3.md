# M2 Step 3 — Real Bluetooth Inventory, Companion Pairing, and Live Wiring (`m2-rc1`)

- Implemented `:core:bluetooth`: `MacRedactor`, `DeviceClassifier`, `UuidDirectory`, `GenericDriver`, `AndroidBluetoothInventory` (bonded devices, A2DP/HFP/HearingAid/API-33+ LE Audio proxies, `AudioManager` active output, throttled GATT Battery Service `0x180F`/`0x2A19` read, SDP UUID fetch), `CompanionPairingManager`, `SynergyCompanionService`, and `BluetoothClassificationTest`.
- Implemented `LiveBluetoothRepository` (permission-checked BLE scan + Companion association + snapshot projection with zero raw MAC leakage) and extended `HybridDeviceRepository`.
- Wired `SynergyPreferencesStore`, `HybridDeviceRepository`, `SynergyContainer`, `SynergyViewModels`, `OnboardingScreen`, `HomeScreen`, `ScanScreen`, `SynergyNavHost` (runtime `BLUETOOTH_CONNECT`/`BLUETOOTH_SCAN`, `ACTION_REQUEST_ENABLE`, and `CompanionDeviceManager` `IntentSender` launchers), and `MainActivity`.
- Tagged `m2-rc1` for GitHub Actions verification.
