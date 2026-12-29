# Synergy Progress

## Current Milestone
- **M3 — Vendor control and Equalizer:** Fixed the `@Before`/`@After` `Dispatchers.Main` teardown race in `M3ControlAndEqIntegrationTest` from `m3-rc4` (`52571376182`, where `assembleRelease`, `lintDebug`, and all other tests passed); triggering `m3-rc5`.

## Completed
- [x] **M0 Gate (`m0-rc2`)** green & verified on `f86d51c1`
- [x] **Design Checkpoint:** `docs/DESIGN.md` approved
- [x] **M1 Gate (`m1-rc4`)** CI green & installed on `f86d51c1`
- [x] **M2 Gate (`m2-rc3`)** CI green (`run 52562516747`) & release APK installed on `f86d51c1`
- [x] **M3 Step 1 (`:core:bluetooth` & `:core:audio`):** Added `RfcommTransport`, `SerializedCommandQueue`, `GalaxyBuds2Driver`, `RedmiBuds6Driver`, `PhoneEqEngine`, `EqTestAudioPlayer`, and full unit test suites
- [x] **M3 Step 2 (`:app`):** Wired live vendor sessions, `PhoneEqEngine`, `EqTestAudioPlayer`, `MODIFY_AUDIO_SETTINGS`, companion-app conflict retry controls, redacted hex frame diagnostics, and `M3ControlAndEqIntegrationTest`
- [x] Fixed `m3-rc1` compile errors (`LiveBluetoothRepository.lastError` smart-cast, `SynergyViewModels` `asStateFlow` import)

## Next
- [ ] Verify `m3-rc5` CI (`test`, `lintDebug`, `assembleRelease`, GitHub pre-release)
- [ ] Install `m3-rc5` release APK on `f86d51c1` and run owner M3 hardware verification (Buds2, Redmi Buds 6, Bluetooth speaker)
- [ ] **M4 — Extras, polish, release:** Foreground service, ongoing notification, Quick Settings tile, Glance widget, Connect pop-up, auto-EQ on connect, baseline profile, R8 rules, `README.md`, `CHANGELOG.md` -> `v1.0.0`

## Open Problems & Risks
- Local `gradle` is not installed; CI runs on `ubuntu-latest` with Gradle `9.9.4`.
- Active A2DP codec stays `"Not available"` on standard third-party apps because `BluetoothA2dp.getCodecStatus()` requires `BLUETOOTH_PRIVILEGED`.
- Hardware `[VERIFY]` items (Redmi Buds 6 RFCOMM/handshake/EQ, Galaxy Buds2 RFCOMM) will be tested on hardware at M3 gate.

## Hardware Test Results
- **M0 (`m0-rc2` on `f86d51c1`):** Installed signed release APK and opened blank Material 3 launcher cleanly.
- **M1 (`m1-rc4` on `f86d51c1`):** Installed signed release APK and launched cleanly.
- **M2 (`m2-rc3` on `f86d51c1`):** Installed signed release APK and launched cleanly; live device inventory check pending owner testing with Buds2 / Redmi Buds 6 / speaker.
