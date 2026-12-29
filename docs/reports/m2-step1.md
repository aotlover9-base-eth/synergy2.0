# M2 Step 1 — Reference Clones, DataStore Dependency, and Bluetooth Manifest

- Installed `m1-rc4` release APK onto connected device `f86d51c1` and launched `.MainActivity`.
- Cloned `timschneeb/GalaxyBudsClient` (commit `b5906c4`) and `Xefise/redmi-buds-bar` (commit `85d5211`) into gitignored `.refs/`.
- Added `androidx.datastore:datastore-preferences:1.3.0` to `gradle/libs.versions.toml` and `app/build.gradle.kts`.
- Updated `app/src/main/AndroidManifest.xml` with `BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN` (`neverForLocation`), `REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE`, optional features, and `SynergyCompanionService` registration (zero `INTERNET`, zero location).
