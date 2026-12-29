# Synergy Progress

## Current Milestone
- **M2 — Real Bluetooth and generic support:** **CI GREEN (`m2-rc3`)**, release APK installed on `f86d51c1`; transitioning immediately into **M3 — Vendor control and Equalizer**.

## Completed
- [x] **M0 Gate (`m0-rc2`)** green & verified on `f86d51c1`
- [x] **Design Checkpoint:** `docs/DESIGN.md` approved
- [x] **M1 Gate (`m1-rc4`)** CI green & installed on `f86d51c1`
- [x] **M2 Gate (`m2-rc3`)** CI green (`run 52562516747`) & release APK installed on `f86d51c1`
- [x] Added `androidx.datastore:datastore-preferences:1.3.0`, Bluetooth/Companion manifest permissions (`neverForLocation`, no `INTERNET`, no location), and `SynergyCompanionService`
- [x] Implemented `:core:protocol` Galaxy Buds2 (`GalaxyBudsClient` `b5906c4`) & Redmi Buds 6 (`redmi-buds-bar` `85d5211`) codecs, SAFER+ auth, TLV/SPP parsers, `NOTICE`, `docs/PROTOCOLS.md`, vector tests, and 10,000-iteration fuzz tests
- [x] Implemented `:core:bluetooth` `AndroidBluetoothInventory`, `DeviceClassifier`, `UuidDirectory`, `MacRedactor`, `GenericDriver`, `CompanionPairingManager`, `SynergyCompanionService`, and tests
- [x] Implemented `:app` `SynergyPreferencesStore`, `LiveBluetoothRepository`, `HybridDeviceRepository`, runtime permission / `ACTION_REQUEST_ENABLE` / `CompanionDeviceManager` launchers, and tests

## Next
- [ ] Owner hardware check of `m2-rc3` on `f86d51c1` (Buds2, Redmi Buds 6, speaker visible accurately)
- [ ] **M3 Step 1 (`:core:bluetooth` & `:core:audio`):** RFCOMM transport, command queue, `GalaxyBuds2Driver`, `RedmiBuds6Driver`, Android Phone EQ engine (`DynamicsProcessing` + `Equalizer` fallback + audio session receiver)
- [ ] **M3 Step 2 (`:app`):** Wire vendor sessions, Device EQ & Phone EQ engines, companion-app conflict guidance, and redacted hex protocol frame Diagnostics logs

## Open Problems & Risks
- Local `gradle` is not installed; CI runs on `ubuntu-latest` with Gradle `9.9.4`.
- Active A2DP codec stays `"Not available"` on standard third-party apps because `BluetoothA2dp.getCodecStatus()` requires `BLUETOOTH_PRIVILEGED`.
- Hardware `[VERIFY]` items (Redmi Buds 6 RFCOMM/handshake/EQ, Galaxy Buds2 RFCOMM) will be tested on hardware at M3 gate.

## Hardware Test Results
- **M0 (`m0-rc2` on `f86d51c1`):** Installed signed release APK and opened blank Material 3 launcher cleanly.
- **M1 (`m1-rc4` on `f86d51c1`):** Installed signed release APK and launched cleanly.
- **M2 (`m2-rc3` on `f86d51c1`):** Installed signed release APK and launched cleanly; live device inventory check pending owner testing with Buds2 / Redmi Buds 6 / speaker.
