# Synergy — Design Specification (`docs/DESIGN.md`)

> Derived from the Synergy Master Build Prompt (§5, §7, §8, §9, §17, §21) and the reviewed Stitch v2 visual system (`projects/3741821407341250031`).
> **Status:** Pending owner approval. No UI code beyond M0's blank Material 3 launcher is written until approved.

---

## 1. Navigation Map

```text
[App Launch]
   |-- (first run) --> [Onboarding (3-page pager + sequential permissions)]
   |                         |-- Skip / Demo mode --------+
   |                         '-- Get started -------------+
   v                                                      v
[Home] <== predictive back / sharedBounds =============> [Device Page (deviceId)]
   |                                                          |-- Tap Sound card ------> [Equalizer (target=Device|Phone)]
   |-- Tap Settings icon --> [Settings]                       |-- Tap Edit icon -------> (Rename Alias Dialog)
   |                             |-- Long-press Version --> [Diagnostics]    |-- Tap Find Buds -----> (Ear Safety Confirm -> Ringing Sheet)
   |                                                          |-- Tap "Why?" (Tier C) -> (Tier Explanation Sheet)
   |-- Tap "Pair new device" --> [Scan & Pair]                '-- Tap Kind tile -------> (Override Kind Sheet)
                                     |-- CompanionDeviceManager system sheet
                                     '-- Connect Burst overlay -> [Device Page] or [Home]

System Entry Points (backed by single DeviceRepository):
- Quick Settings Tile: tap cycles NoiseMode; long-press -> [Home] or active [Device Page]
- Glance Widget: noise mode tap -> DeviceRepository; card tap -> [Home] / [Device Page]
- Ongoing Notification: 3 noise actions -> DeviceRepository; body tap -> active [Device Page]
- Connect Pop-up Card (overlay or heads-up fallback): tap -> [Device Page]; swipe -> dismiss
```

- **Transition architecture:** Compose Navigation with `SharedTransitionLayout` (`sharedBounds` on device card container; `sharedElement` on illustration, device name, and battery ring) and Android 14+ predictive back support. All transitions are fully interruptible.

---

## 2. Design Tokens (`:core:designsystem`)

Feature code never uses literal hex colors, corner dp values, durations, or spring specs. Everything is exposed through `SynergyTheme` built on `MaterialExpressiveTheme(motionScheme = MotionScheme.expressive())`.

### 2.1 Color System (`SynergyColorScheme`)
- **Color sources:**
  1. **Dynamic Color (default on API 31+):** `dynamicDarkColorScheme` / `dynamicLightColorScheme` from system wallpaper.
  2. **Synergy Palette:** Custom obsidian-violet dark, warm lavender light, and pure `#000000` AMOLED black.
- **Theme mode setting:** `System`, `Light`, `Dark`, `AMOLED Black`.

| Role | Synergy Dark | Synergy Light | AMOLED Black | Usage |
|---|---|---|---|---|
| `surface` | `#111016` | `#FAF8FF` | `#000000` | Screen background |
| `surfaceContainer` | `#1C1A24` | `#F1ECF9` | `#111016` | Primary cards, rows |
| `surfaceContainerHigh` | `#26232F` | `#E9E2F5` | `#1A1822` | Nested tiles, tracks |
| `surfaceContainerHighest` | `#332F3E` | `#DFD7EE` | `#26232F` | Disabled / pressed fill |
| `onSurface` | `#F2EEFA` | `#1A1726` | `#F2EEFA` | Primary text & numbers |
| `onSurfaceVariant` | `#B8B2C8` | `#5D576E` | `#B8B2C8` | Secondary labels |
| `primary` | `#B9A6FF` | `#5843C8` | `#B9A6FF` | Primary CTA, active rings |
| `onPrimary` | `#25106B` | `#FFFFFF` | `#25106B` | Text/icons on primary |
| `primaryContainer` | `#4B36B8` | `#E6DFFF` | `#4B36B8` | Selected chips, badges |
| `onPrimaryContainer` | `#EDE7FF` | `#211066` | `#EDE7FF` | Content on container |
| `outline` / `outlineVariant` | `#8E879E` / `#3D384B` | `#746E86` / `#CEC7DC` | `#8E879E` / `#3D384B` | Dividers, ring tracks |
| `error` / `onError` | `#FFB4AB` / `#690005` | `#BA1A1A` / `#FFFFFF` | `#FFB4AB` / `#690005` | Rollback, errors, stop |

- **Semantic Noise Mode Accents (derived from theme color roles, never hardcoded in features):**
  - **Noise Cancelling (`anc`):** `primary` / `onPrimary` (`#B9A6FF` / `#25106B` in Synergy Dark)
  - **Normal (`normal`):** `tertiary` warm amber role (`#FFD08A` / `#2E1C00`)
  - **Transparency (`transparency`):** `secondary` crisp mint role (`#7FE5C3` / `#00281E`)
  - **Adaptive (`adaptive`):** blended secondary-teal role (`#5CD6C0` / `#002620`)
  - Under **Wallpaper Dynamic Color**, semantic noise accents map directly to `primary`, `tertiary`, `secondary`, and `secondaryContainer` of the wallpaper scheme so the whole app harmonizes.

### 2.2 Shape Tokens (`SynergyShapes`)
- `xs = 8.dp` (mini pill tags)
- `sm = 12.dp` (inner segments, info sub-tiles)
- `md = 20.dp` (selected noise mode squircle thumb, list icon containers)
- `lg = 28.dp` (standard device cards, quick tiles, EQ plot container)
- `xl = 32.dp` (hero device card, modal sheets)
- `hero = 36.dp` (slider bank container, connect pop-up sheet)
- `full = CircleShape` (pills, buttons, inactive switch slots)
- **Expressive `MaterialShapes`:** `Cookie12Sided` / `Scallop` backdrop behind device illustrations; `Circle` -> `Sunny` / scalloped `Morph` (`androidx.graphics.shapes.Morph`) for Connect Burst and active indicators.

### 2.3 Typography Scale (`SynergyTypography`)
- **Families:** `Plus Jakarta Sans` (display/headlines/numbers, OFL), `DM Sans` (body/labels, OFL), `Red Hat Mono` (EQ Hz/dB & hex diagnostics, OFL). Font licenses bundled in `app/src/main/assets/licenses/` or `res/font/`.
- **Tabular figures (`fontFeatureSettings = "tnum"`):** enforced on every battery %, frequency label, dB value, and log timestamp.
- **Scale:** `displayLarge` (40sp Bold/ExtraBold), `displaySmall` (32sp ExtraBold — screen titles), `headlineMedium` (22sp Bold — device titles), `titleLarge` (18sp Bold), `titleMedium` (16sp Bold), `bodyLarge` (16sp Regular), `bodyMedium` (14sp Regular), `labelLarge` (14sp Bold), `labelMedium` (12sp SemiBold), `monoSmall` (12sp Red Hat Mono).
- Supports dynamic font scaling up to 200% without clipping (`FlowRow` / wrapping pills where needed).

### 2.4 Spacing & Elevation (`SynergySpacing`)
- 4 dp base grid: `xxs = 4.dp`, `xs = 8.dp`, `sm = 12.dp`, `md = 16.dp`, `lg = 24.dp`, `xl = 32.dp`.
- `screenMargin = 20.dp`, `minTouchTarget = 48.dp`.
- **Elevation:** Tonal surface stepping only (`surface` -> `surfaceContainer` -> `surfaceContainerHigh`). Zero drop shadows, zero `backdrop-blur` glassmorphism.

---

## 3. Motion Specification (`SynergyMotion`)

All animations use `MotionScheme.expressive()` tokens: **spatial** springs for bounds/position/shape, **effects** specs for color/alpha. Every animation is interruptible, stops when the screen/lifecycle is not visible, and collapses cleanly when system "Remove animations" or in-app "Reduce motion" is enabled.

| # | Moment | Token / Spec | Behaviour |
|---|---|---|---|
| 1 | App open | `spatialDefault` + `50ms` item stagger | Brand waveform mark morphs into Home header; device cards enter with vertical translation + fade |
| 2 | Card -> Device Page | `SharedTransitionLayout` (`spatialDefault` ~`dampingRatio = 0.78f, stiffness = 380f`) | `sharedBounds` on card surface; `sharedElement` on vector illustration, device title, battery rings; predictive back scrubs progress |
| 3 | Scan radar | `LinearEasing` sweep (2400 ms/rev) + `spatialFast` pop-in | Concentric canvas rings pulse while scanning; discovered devices pop onto the ring with spring overshoot |
| 4 | Connect burst | `Morph(Circle, Sunny/Scallop)` (`spatialSlow`, 420 ms) | Shape morphs on pairing/connect, radiating particle ring on Canvas + `HapticFeedbackType.LongPress` / confirm |
| 5 | Noise mode switch | `spatialFast` thumb + `effectsFast` color crossfade | Selected thumb travels **and morphs** between pill and squircle (`20.dp` <-> `9999.dp`); hero aura shifts (ANC tight calm rings / Normal flat outline / Transparency inward-flowing rings / Adaptive pulse) |
| 6 | Pending command | Optimistic `spatialFast` + `effects` shimmer (1100 ms pulse) | Thumb moves immediately on tap; on `Timeout` or `Rejected`, springs back to confirmed state and shows inline explanation + Retry |
| 7 | Battery ring | `spatialDefault` sweep angle | Smooth arc transition from previous to new %; charging animates a traveling arc highlight; `<= 15%` triggers one gentle single-cycle pulse (never an infinite loop) |
| 8 | EQ curve | `spatialFast` point drag + neighbor yield | Cubic Catmull-Rom spline through 10 points; adjacent points yield +/-15% while dragging; haptic tick per 1 dB step; preset tap morphs all 10 points together |
| 9 | Liquid visualizer | Frame-driven wave (`effectsSlow`, paused when idle/offscreen) | Layered sine wave behind EQ spline. Decorative & active only when audio plays; opt-in `Visualizer` spectrum only if `RECORD_AUDIO` granted |
| 10 | Connect pop-up | `spatialDefault` (damping 0.72f overshoot) + velocity swipe | Rises from bottom; illustration sub-parts assemble (`case lid` -> `buds`); horizontal/downward swipe tracks finger velocity |
| 11 | Loading | Material 3 `LoadingIndicator` | Expressive morphing polygon indicator; never a circular progress spinner |
| 12 | Buttons & chips | `spatialFast` corner morph | Press softens/tightens corner radius (`full` <-> `md`); `ButtonGroup` neighbours gently compress/shift |

---

## 4. Screen & System Surface Wireframes (§7)

### 4.1 Onboarding (3 Pages + Sequential Permissions)
```text
+--------------------------------------+
|                             [Skip]   |
|  (Layered vector animation / icon)   |
|                                      |
|  Page 1: "All your audio, one place" |
|  Page 2: Sequential PermissionCard:  |
|    1. Nearby Devices (Required)      |
|       Rationale + [Grant permission] |
|    2. Notifications (Optional)       |
|    3. Pop-up overlay (Optional)      |
|    (Or inline Bluetooth Off button)  |
|  Page 3: "Ready" + [Try Demo mode]   |
|          [o . .]     [Next / Start]  |
+--------------------------------------+
```
App stays usable if optional permissions are denied. States clearly: *"No internet permission. Nothing leaves your phone."*

### 4.2 Home (Populated + All 8 States)
```text
+--------------------------------------+
| Synergy  [Demo mode?]       [Gear]   |
|--------------------------------------|
|  HERO ACTIVE CARD (32dp radius)      |
|  Redmi Buds 6                    [>] |
|  [Connected]  [Full control]         |
|     (( Scalloped Vector Buds ))      |
|   [ 82% L ]   [ 78% R ]   [ 54% C*]  |
|  [ ANC  |  Normal  |  Transparency ] |
|   Active: Deep   (pending/rollback)  |
|--------------------------------------|
|  ALSO CONNECTED                      |
|  [Spk] Living Room Speaker     60% > |
|        Basic                         |
|  PAIRED                              |
|  [Bud] Galaxy Buds2                > |
|        Full control · Not connected  |
|                                      |
|       [ + Pair new device ]          |
+--------------------------------------+
```
**All 8 Home states:**
1. **Loading:** `LoadingIndicator` + `"Checking nearby audio..."`
2. **No permission:** `PermissionCard` explaining `BLUETOOTH_CONNECT` + `[Grant permission]`
3. **Bluetooth off:** Tonal card with `[Turn on Bluetooth]` (`ACTION_REQUEST_ENABLE`)
4. **Nothing paired:** `EmptyState` vector illustration + `[Pair new device]`
5. **Nothing connected:** Paired-only list + hint + `[Open Bluetooth settings]`
6. **One device:** Hero card only (no empty section headers)
7. **Many devices:** Hero + Also connected + Paired (pull-to-refresh enabled)
8. **Error:** Plain-language error card + `[Retry]`

### 4.3 Scan & Pair
```text
+--------------------------------------+
| [<-] Pair new device                 |
|  Filter: [Audio only (ON)] / All     |
|--------------------------------------|
|      .---( Radar Sweep )---.         |
|     /   * Studio Over-Ear   \        |
|    |         ((o))           |       |
|     \     * Car Audio       /        |
|      '---------------------'         |
|  Nearby devices                      |
|  [Headphones] Studio Over-Ear [Pair] |
|  [Car]        Car Audio Deck  [Pair] |
|--------------------------------------|
|  "Profile switching is managed by    |
|   Android" -> [Open BT settings]     |
+--------------------------------------+
```
Uses `CompanionDeviceManager` (for pairing + background presence). Successful pair triggers `ConnectBurst` overlay.

### 4.4 Device Page (Tier A Earbuds & Tier C Generic)
```text
+--------------------------------------+
| [<-] Redmi Buds 6            [Edit]  |
|      [Full control]                  |
|   (( Animated Vector + Aura ))       |
|  [ 82% L ]  [ 78% R ]  [ 54% Case* ] |
|--------------------------------------|
|  Noise control              Active   |
|  [ ANC | Normal | Transp | Adapt* ]  |  (*Adaptive only if device reports)
|  Strength: [Light] [Balanced] [Deep] |  (or Ambient 0..2 / Transp modes)
|--------------------------------------|
|  [=] Sound · Bass Boost          [>] |
|  ~~~ mini spline preview ~~~         |
|--------------------------------------|
|  [Find buds] [Touch:Off] [Wear:On]   |  (only supported capabilities)
|--------------------------------------|
|  Device info (expandable)        [v] |
|   Kind: Earbuds (tap to change)      |
|   Brand/Model · Profiles (Media/Call)|
|   BT Type (Classic/LE/Dual)          |
|   Battery · Firmware · Active Codec  |
|   (Any unknown -> "Not available")   |
|   > More details (collapsed):        |
|     Masked MAC (tap), Class, UUIDs,  |
|     Bond state, [Copy report]        |
+--------------------------------------+
```
**Tier B / Tier C (e.g. Speaker):** Noise control card is rendered **disabled/muted** (`Unavailable`, *"Synergy can't control noise modes on this device."*, `[Why?]`), Sound card routes to **Phone equalizer**, and unsupported Extras tiles are omitted.
**Modals:** Rename local alias dialog; Find My Earbuds ear-safety warning dialog -> active ringing sheet with pulsing rings and `[Stop ringing]`; Tier explanation `"Why?"` bottom sheet.

### 4.5 Equalizer (Curve & Slider Views)
```text
+--------------------------------------+
| [<-] Equalizer      [Sliders/Curve] [:]|
|  [ On your earbuds | On this phone ] |
|--------------------------------------|
|  (If both active: stacking warning)  |
|  +12  ~~~~ liquid wave ~~~~          |
|    0  ---o---o---o---o---o---        |
|  -12  31   125   500   2k   16kHz    |
|--------------------------------------|
|  Presets: [Flat][Bass Boost]... (16) |
|  (Phone EQ: Preamp, Bass, Virt*,     |
|   "Test it" toggle & compatibility)  |
|--------------------------------------|
|  [A/B bypass] [Reset] [Save preset]  |
+--------------------------------------+
```
- **Engine separation:** `"On your earbuds"` only shows controls the connected driver supports (e.g. Galaxy Buds2: 6 device presets only; Redmi Buds 6: presets + 10-band `-6..+6 dB` custom curve, no phone preamp/virtualizer). `"On this phone"` shows 16 built-in presets, custom preset CRUD + JSON import/export, auto-headroom preamp (`±12 dB`), Bass Boost/Virtualizer only when supported by the phone, and a `"Test it"` compatibility explainer.
- **Slider View:** 10 vertical sliders with `±dB` readout and TalkBack slider semantics so every band is accessible without dragging the canvas curve.

### 4.6 Settings & Hidden Diagnostics
- Grouped tonal cards: Appearance (Theme `System/Light/Dark/AMOLED`, Color source `Dynamic/Synergy`), Experience (Haptics, Reduce motion), Extras (Connect pop-up, Ongoing notification, Auto-apply EQ per device, OEM battery optimization guide), Testing & About (Demo mode switch, Open-source licenses & credits with GalaxyBudsClient / Gadgetbridge / redmi-buds-bar attribution + unofficial disclaimer, Version row).
- **Long-press Version -> Diagnostics:** Connection state, live redacted hex vendor frames (`FD 04 00 78 ...`), Clear, and `[Share redacted log]`.

### 4.7 System Surfaces (§7.8)
- **Quick Settings Tile:** Active mode icon + label + subtitle (device/mode); unavailable state when unsupported; tap cycles mode; long-press opens app.
- **Glance Widget (resizable 2x2 / 4x2):** Connected (name, battery, 3-way noise pills) and Disconnected (`"No audio device connected"`) states using dynamic color.
- **Ongoing Notification:** Connected supported devices only; device name, battery summary, 3 mode action buttons.
- **Connect Pop-up Card:** Bottom card with overshoot entrance, assembling device illustration, battery rings, noise mode quick chip, swipe-to-dismiss, auto-dismiss; falls back to heads-up notification if `SYSTEM_ALERT_WINDOW` is not granted.

---

## 5. Layered Vector Device Illustrations (§8)

All illustrations are drawn with Compose `Canvas` / `ImageVector` paths (no raster images, no brand logos) inside a `MaterialShapes` scalloped/cookie backdrop, with separately animatable groups:
1. **Earbuds with Case:** `caseBase` + `caseLid` (hinge angle) + `leftBud` + `rightBud` (vertical lift) + `caseLed`.
2. **Over-ear Headphones:** `headbandArc` + `leftCup` + `rightCup` (gentle clamp/pulse).
3. **Neckband:** `collarArc` + `leftEarbud` + `rightEarbud`.
4. **Speaker:** `bodyHousing` + `wooferCone` + `outerSoundArcs` (radial pulse).
5. **Car Audio:** `cabinSilhouette` + `steeringWheel` + `audioWave`.
6. **Hearing Aid:** `bteShell` + `earMold` + `auraWave`.
7. **Generic / Other:** `roundedBadge` + `dynamicWaveformBars`.

**Components in `:core:designsystem`:** `HeroDeviceCard`, `DeviceRow`, `BatteryRing`, `NoiseModeSwitch`, `StrengthSelector`, `EqCurveEditor`, `PresetChips`, `ScanRadar`, `ConnectBurst`, `InfoTile`, `SupportBadge`, `EmptyState`, `PermissionCard` — each with `@Preview`s for Light, Dark, and 200% font scale.

---

## 6. Design Alternatives for Your Choice (§5)

Before approving `docs/DESIGN.md`, let me know your preference on these three taste decisions (A is the Stitch v2 default):

1. **Home layout:**
   - **A (Recommended):** Giant Hero Card (with illustration + battery rings + 3-way noise switch directly on Home) above compact `"Also connected"` / `"Paired"` rows.
   - **B:** Two-column expressive bento grid for connected devices + separate quick-control bar.
2. **Noise control switch thumb:**
   - **A (Recommended):** Morphing pill-to-squircle segment thumb inside a full-capsule track (`#B9A6FF` ANC / `#FFD08A` Normal / `#7FE5C3` Transparency).
   - **B:** Three separate M3 Expressive connected `ButtonGroup` pills whose corner radii deform and neighbours nudge on press.
3. **Equalizer hero visual:**
   - **A (Recommended):** Glowing 10-point spline curve over a playback-reactive translucent liquid wave (matching Stitch v2), with 1-tap toggle to 10 thick vertical sliders.
   - **B:** Vertical capsule sliders as the primary view with a compact live spline header above them.
