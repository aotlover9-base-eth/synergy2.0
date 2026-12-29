# Synergy Progress

## Current Milestone
- **M4 — Extras, polish, and release (`m4-rc2`):** Fix negative-corner-radius crash on theme/noise-mode/strength/EQ-target switches + optimize motion transitions, draw-phase Canvas reads, and `SharedTransitionLayout` performance; building `m4-rc2` on GitHub Actions.

## Completed
- [x] **M0 Gate (`m0-rc2`)** green & verified on `f86d51c1`
- [x] **Design Checkpoint:** `docs/DESIGN.md` approved
- [x] **M1 Gate (`m1-rc4`)** CI green & installed on `f86d51c1`
- [x] **M2 Gate (`m2-rc3`)** CI green (`run 52562516747`) & release APK installed on `f86d51c1`
- [x] **M3 Gate (`m3-rc5`)** CI green (`run 52573515338`) — GitHub pre-release APK published
- [x] **M4 Gate (`m4-rc1`)** CI green (`run 52575701237`) — owner testing found button/theme-switch crash + sluggish transitions -> fixed for `m4-rc2`

## Next
- [ ] Watch `m4-rc2` CI green, install signed release APK, and verify theme switch, all buttons, and 120Hz animations on hardware
- [ ] Run full §18.3 hardware verification checklist (Galaxy Buds2, Redmi Buds 6, Bluetooth speaker, tile, widget, ongoing notification, pop-up, 10-minute screen-off check), then tag `v1.0.0`

## Open Problems & Risks
- Local `gradle` is not installed; CI runs on `ubuntu-latest` with Gradle `9.9.4`.
- Active A2DP codec stays `"Not available"` on standard third-party apps because `BluetoothA2dp.getCodecStatus()` requires `BLUETOOTH_PRIVILEGED`.
- Hardware `[VERIFY]` items (Redmi Buds 6 RFCOMM/handshake/EQ, Galaxy Buds2 RFCOMM) will be tested on hardware at M3 gate.

## Hardware Test Results
- **M0 (`m0-rc2` on `f86d51c1`):** Installed signed release APK and opened blank Material 3 launcher cleanly.
- **M1 (`m1-rc4` on `f86d51c1`):** Installed signed release APK and launched cleanly.
- **M2 (`m2-rc3` on `f86d51c1`):** Installed signed release APK and launched cleanly; live device inventory check pending owner testing with Buds2 / Redmi Buds 6 / speaker.
