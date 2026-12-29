# Synergy Progress

## Current Milestone
- **M3 — Vendor control and Equalizer:** Completed Step 1 (RFCOMM transport, command queue, `GalaxyBuds2Driver`, `RedmiBuds6Driver`, `PhoneEqEngine`, and unit tests); proceeding to Step 2 (`:app` live session, Device/Phone EQ, and Diagnostics wiring).

## Completed
- [x] **M0 Gate (`m0-rc2`)** green & verified on `f86d51c1`
- [x] **Design Checkpoint:** `docs/DESIGN.md` approved
- [x] **M1 Gate (`m1-rc4`)** CI green & installed on `f86d51c1`
- [x] **M2 Gate (`m2-rc3`)** CI green (`run 52562516747`) & release APK installed on `f86d51c1`
- [x] **M3 Step 1 (`:core:bluetooth` & `:core:audio`):** Added `RfcommTransport`, `SerializedCommandQueue`, `GalaxyBuds2Driver`, `RedmiBuds6Driver`, `PhoneEqEngine`, `EqTestAudioPlayer`, and full unit test suites

## Next
- [ ] Owner hardware check of `m2-rc3` on `f86d51c1` (Buds2, Redmi Buds 6, speaker visible accurately)
- [ ] **M3 Step 2 (`:app`):** Wire vendor sessions into `LiveBluetoothRepository`, Device EQ & Phone EQ engines into `EqualizerViewModel`/`EqualizerScreen`, `MODIFY_AUDIO_SETTINGS` permission, companion-app conflict guidance, and redacted hex frame diagnostics -> tag `m3-rc1`

## Open Problems & Risks
- Local `gradle` is not installed; CI runs on `ubuntu-latest` with Gradle `9.9.4`.
- Active A2DP codec stays `"Not available"` on standard third-party apps because `BluetoothA2dp.getCodecStatus()` requires `BLUETOOTH_PRIVILEGED`.
- Hardware `[VERIFY]` items (Redmi Buds 6 RFCOMM/handshake/EQ, Galaxy Buds2 RFCOMM) will be tested on hardware at M3 gate.

## Hardware Test Results
- **M0 (`m0-rc2` on `f86d51c1`):** Installed signed release APK and opened blank Material 3 launcher cleanly.
- **M1 (`m1-rc4` on `f86d51c1`):** Installed signed release APK and launched cleanly.
- **M2 (`m2-rc3` on `f86d51c1`):** Installed signed release APK and launched cleanly; live device inventory check pending owner testing with Buds2 / Redmi Buds 6 / speaker.
