# Synergy Progress

## Current Milestone
- **M2 — Real Bluetooth and generic support:** Fixed the single remaining `StandardTestDispatcher` `advanceUntilIdle()` test race from `m2-rc2` (`52561198223`, where `lintDebug` and `assembleRelease` already passed) and queued `m2-rc3`.

## Completed
- [x] **M0 Gate (`m0-rc2`)** green & verified on `f86d51c1`
- [x] **Design Checkpoint:** `docs/DESIGN.md` approved
- [x] **M1 Gate (`m1-rc4`)** CI green & installed on `f86d51c1`
- [x] Added `androidx.datastore:datastore-preferences:1.3.0`, Bluetooth/Companion manifest permissions (`neverForLocation`, no `INTERNET`, no location), and `SynergyCompanionService`
- [x] Implemented `:core:protocol` Galaxy Buds2 (`GalaxyBudsClient` `b5906c4`) & Redmi Buds 6 (`redmi-buds-bar` `85d5211`) codecs, SAFER+ auth, TLV/SPP parsers, `NOTICE`, `docs/PROTOCOLS.md`, vector tests, and 10,000-iteration fuzz tests
- [x] Implemented `:core:bluetooth` `AndroidBluetoothInventory`, `DeviceClassifier`, `UuidDirectory`, `MacRedactor`, `GenericDriver`, `CompanionPairingManager`, `SynergyCompanionService`, and tests
- [x] Implemented `:app` `SynergyPreferencesStore`, `LiveBluetoothRepository`, `HybridDeviceRepository`, runtime permission / `ACTION_REQUEST_ENABLE` / `CompanionDeviceManager` launchers, and tests
- [x] Resolved all `m2-rc1` (`52560192892`) compile/test/lint failures for `m2-rc2`

## Next
- [ ] Verify `m2-rc3` CI (`test`, `lintDebug`, `assembleRelease`, GitHub pre-release)
- [ ] Install `m2-rc3` release APK on `f86d51c1` and verify all owner devices appear accurately
- [ ] **M3:** RFCOMM transport, command queue, Galaxy Buds2 & Redmi Buds 6 drivers, real noise control & device/phone Equalizer

## Open Problems & Risks
- Local `gradle` is not installed; CI runs on `ubuntu-latest` with Gradle `9.9.4`.
- Active A2DP codec stays `"Not available"` on standard third-party apps because `BluetoothA2dp.getCodecStatus()` requires `BLUETOOTH_PRIVILEGED`.
- Hardware `[VERIFY]` items (Redmi Buds 6 RFCOMM/handshake/EQ, Galaxy Buds2 RFCOMM) will be tested on hardware in M3.

## Hardware Test Results
- **M0 (`m0-rc2` on `f86d51c1`):** Installed signed release APK and opened blank Material 3 launcher cleanly.
- **M1 (`m1-rc4` on `f86d51c1`):** Installed signed release APK and launched cleanly; look-and-motion checklist pending owner feedback.
