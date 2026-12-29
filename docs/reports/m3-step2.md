# M3 Step 2 Report (`:app` Vendor Sessions, Phone/Device EQ & Diagnostics)

Wired live M3 vendor session control and Phone/Device EQ into `:app`:

1. **Live Bluetooth Vendor Sessions (`LiveBluetoothRepository`, `HybridDeviceRepository`):**
   - Automatically attaches `GalaxyBuds2Driver` or `RedmiBuds6Driver` over `AndroidRfcommConnector` when a matching device connects, falling back cleanly to `GenericDriver` for unsupported hardware.
   - Merges live vendor telemetry (L/R/case battery & charging, noise mode, ANC/transparency/ambient strength, wear detection, touch lock, firmware version, device EQ state, runtime capabilities) into `managedDevices`, `activeDevice`, and `deviceEqState`.
   - Implements manual `connect`/`disconnect` session retries, exponential-backoff reconnect on unexpected drop, redacted hex RX/TX frames in `diagnosticLogs`, and OEM companion-app contention errors (`Galaxy Wearable` / `Xiaomi Earbuds`).
   - Routes `DeviceCommand.SetDeviceEq` and `DeviceCommand.SetWearingDetection` through `HybridDeviceRepository` in Live Mode.
2. **Phone & Device Equalizer (`SynergyContainer`, `SynergyViewModels`, `EqualizerScreen`, `DeviceDetailScreen`, `SynergyNavHost`, `AndroidManifest.xml`):**
   - Added `MODIFY_AUDIO_SETTINGS` permission (keeping zero `INTERNET` and zero location permissions).
   - Instantiated app-scoped `PhoneEqEngine` and `EqTestAudioPlayer` in `SynergyContainer` and connected manual preamp, bass boost, virtualizer, bypass, session-0 fallback toggle, live test-tone playback attachment, and Device EQ telemetry sync in `EqualizerViewModel` & `EqualizerScreen`.
   - Wired `setWearingDetection`, `retryVendorSession`, and hardware `stopFindDevice` (`SetFindDevice(false)`) in `DeviceDetailViewModel` & `DeviceDetailScreen` with inline retry/stop buttons.
3. **Tests:**
   - Added `M3ControlAndEqIntegrationTest` verifying `PhoneEqEngine` parameter propagation, live `SetDeviceEq` & `DeviceDetailViewModel` control dispatch, and redacted Galaxy/Redmi hex diagnostic logs.
