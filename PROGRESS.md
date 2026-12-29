# Synergy Progress

## Current Milestone
- **M4 — Extras, polish, and release (`1.0.0-rc1`):** Built foreground service, ongoing notification, Quick Settings tile, Glance widget, Connect Pop-up overlay/fallback, Auto-EQ coordinator, Baseline Profile, R8 rules, `README.md`, `CHANGELOG.md`, and `M4SystemExtrasTest`; triggering `m4-rc1` CI gate.

## Completed
- [x] **M0 Gate (`m0-rc2`)** green & verified on `f86d51c1`
- [x] **Design Checkpoint:** `docs/DESIGN.md` approved
- [x] **M1 Gate (`m1-rc4`)** CI green & installed on `f86d51c1`
- [x] **M2 Gate (`m2-rc3`)** CI green (`run 52562516747`) & release APK installed on `f86d51c1`
- [x] **M3 Gate (`m3-rc5`)** CI green (`run 52573515338`) — GitHub pre-release APK published
- [x] **M4 Implementation:** `SynergyApplication`, `SynergyConnectionService`, `SynergyQuickSettingsTileService`, `SynergyGlanceWidget` (`1.1.1`), `ConnectPopupOverlayManager`, `AutoEqCoordinator`, `BackgroundExtrasCoordinator`, `baseline-prof.txt` + `profileinstaller:1.4.1`, R8 keep rules, `README.md`, `CHANGELOG.md`, and `M4SystemExtrasTest`

## Next
- [ ] Verify `m4-rc1` CI (`test`, `lintDebug`, `assembleRelease`, GitHub pre-release)
- [ ] Deliver full hardware checklist to owner for Buds2, Redmi Buds 6, speaker, tile, widget, notification, pop-up, and 10-minute background test before tagging `v1.0.0`
- [ ] **M4 — Extras, polish, release:** Foreground service, ongoing notification, Quick Settings tile, Glance widget, Connect pop-up, auto-EQ on connect, baseline profile, R8 rules, `README.md`, `CHANGELOG.md` -> `v1.0.0`

## Open Problems & Risks
- Local `gradle` is not installed; CI runs on `ubuntu-latest` with Gradle `9.9.4`.
- Active A2DP codec stays `"Not available"` on standard third-party apps because `BluetoothA2dp.getCodecStatus()` requires `BLUETOOTH_PRIVILEGED`.
- Hardware `[VERIFY]` items (Redmi Buds 6 RFCOMM/handshake/EQ, Galaxy Buds2 RFCOMM) will be tested on hardware at M3 gate.

## Hardware Test Results
- **M0 (`m0-rc2` on `f86d51c1`):** Installed signed release APK and opened blank Material 3 launcher cleanly.
- **M1 (`m1-rc4` on `f86d51c1`):** Installed signed release APK and launched cleanly.
- **M2 (`m2-rc3` on `f86d51c1`):** Installed signed release APK and launched cleanly; live device inventory check pending owner testing with Buds2 / Redmi Buds 6 / speaker.
