# Synergy

Universal Bluetooth audio device manager for Android 12+ (`minSdk = 31`), built with Kotlin, Jetpack Compose, and Material 3 Expressive (`MotionScheme.expressive()`).

> **Unofficial & Independent Project:** Synergy is not affiliated with, endorsed by, or supported by Samsung, Xiaomi, Redmi, Nothing, CMF, OnePlus, realme, Oppo, Google, Apple, or any hardware manufacturer.
>
> **Zero Network, Zero Location, Zero Telemetry:** Synergy has no `INTERNET` permission, no location permission, no accounts, no analytics, and no ads. All device preferences and custom presets stay locally on your phone.

## Features

- **Material 3 Expressive UI:** Dynamic color (with a custom Synergy palette + AMOLED black mode), expressive spring physics (`SynergyMotion`), `SharedTransitionLayout` hero container transforms with predictive back, animated `DeviceIllustration` vectors, interactive scan radar, and morphing noise-control switching.
- **Capability-Driven Architecture:** The UI queries `Capability` sets rather than hardcoding brand checks. Supported features enable cleanly; unsupported controls explain why without faking data or silently succeeding.
- **Two Equalizers in One Screen:**
  - **On your earbuds (`DEVICE`):** Built-in presets on Galaxy Buds2, and built-in + 10-band custom curves on Redmi Buds 6.
  - **On this phone (`PHONE`):** 10-band DSP (`DynamicsProcessing` primary with automatic `Equalizer` fallback), optional Bass Boost & Virtualizer when reported by the device, auto-headroom preamp, A/B bypass, JSON preset import/export, and an internal warm triad test tone (`Test it`).
- **System Integration & Extras:**
  - **Quick Settings Tile:** Cycles noise modes on the active connected device; long-press opens Synergy.
  - **Home Screen Widget (Glance):** Resizable dynamic-color battery + noise mode switcher with clear disconnected state.
  - **Ongoing Notification (`SynergyConnectionService`):** Battery status and quick ANC / Normal / Transparency buttons while a supported device is connected (opt-in, stops automatically when disconnected).
  - **Auto-EQ Profile per Device:** Applies your saved phone EQ preset when a remembered Bluetooth device connects.
  - **Connect Pop-up Card:** Springy overlay card when `Display over other apps` is granted, or a high-priority heads-up notification fallback without it.
- **Full Demo Mode:** Explore every screen, state (normal, loading, missing permissions, low battery, slow/failing commands), and animation without pairing physical hardware.

## Supported Devices & Honest Status

| Tier / Device | Status in `1.0.0-rc1` | Capabilities | Verification State |
|---|---|---|---|
| **Samsung Galaxy Buds2 (`SM-R177`)** | **Beta** | Battery (L/R/Case + charging), Noise Control (`ANC` / `Normal` / `Transparency`), Ambient Volume (`0..2`), Touch Lock, Find Earbuds, Device EQ Presets (`0..5`), Wear status, Firmware version | Implemented from `GalaxyBudsClient` (`b5906c4`) + unit tested in CI; **awaiting owner hardware testing** |
| **Redmi Buds 6** | **Beta** | SAFER+ RFCOMM auth, Battery (L/R/Case + charging), Noise Control (`ANC` / `Normal` / `Transparency`), ANC & Transparency strength (`3` levels), Device EQ Presets + 10-band custom EQ, Wear detection toggle, Find Earbuds, Firmware version | Implemented from `redmi-buds-bar` (`85d5211`) / Gadgetbridge + unit tested in CI; **awaiting owner hardware testing** |
| **Generic Bluetooth Audio** (speakers, headphones, neckbands, car kits, hearing devices) | **Generic / Basic** | Device info, connection profile state (A2DP/HFP/LE Audio), best-effort battery (GATT `0x180F`), local alias & kind override, Phone EQ, Auto-EQ | Live Bluetooth inventory & phone EQ wired; **speaker/headset hardware checks pending** |
| **Nothing / CMF, OnePlus / realme / Oppo** | **Planned** | Generic support now; vendor protocols deferred to post-v1 backlog | Not started |

> Note: Force-stop official vendor apps (e.g. **Galaxy Wearable**, **Xiaomi Earbuds**) if RFCOMM control channel connection is busy.

## Architecture Modules

- `:core:protocol` — Pure Kotlin/JVM byte codecs, CRC16-CCITT, SAFER+ auth, TLV/SPP stream parsers, command builders, and 10,000-iteration fuzz tests (zero Android imports).
- `:core:bluetooth` — Bluetooth inventory, profile monitors, `DeviceClassifier`, `CompanionDeviceManager` pairing/presence, `RfcommTransport`, `SerializedCommandQueue`, `GalaxyBuds2Driver`, `RedmiBuds6Driver`, `GenericDriver`.
- `:core:audio` — 10-band EQ model, 16 presets, auto-headroom math, JSON serialization, `PhoneEqEngine` (`DynamicsProcessing` / `Equalizer`), and `EqTestAudioPlayer`.
- `:core:designsystem` — Expressive theme tokens, `SynergyMotion` springs, custom vector icons, `DeviceIllustration`, and reusable UI components.
- `:app` — Navigation graph, Compose screens, ViewModels, `SynergyPreferencesStore`, `LiveBluetoothRepository`, `HybridDeviceRepository`, `SynergyConnectionService`, `SynergyQuickSettingsTileService`, `SynergyGlanceWidget`, and `ConnectPopupOverlayManager`.

## Build & Install

All release verification and signing run on GitHub Actions using Gradle `9.9.4`, AGP `9.5.3`, Kotlin `2.5.0`, and JDK `21`:

```bash
gradle test lintDebug assembleRelease --continue
```

Signed release APKs are published under **GitHub Releases**. Install via ADB:

```bash
adb install -r app-release.apk
```

## License & Attribution

Synergy is licensed under **AGPL-3.0-or-later** (see [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE)):

- Protocol logic for Galaxy Buds2 is derived from [timschneeb/GalaxyBudsClient](https://github.com/timschneeb/GalaxyBudsClient) (GPL-3.0).
- Protocol logic for Redmi Buds 6 is derived from [Xefise/redmi-buds-bar](https://github.com/Xefise/redmi-buds-bar) and [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) (AGPL-3.0-or-later).
- Local fonts (**Plus Jakarta Sans**, **DM Sans**, **Red Hat Mono**) are licensed under SIL OFL-1.1 (`app/src/main/assets/OFL-fonts.txt`).
