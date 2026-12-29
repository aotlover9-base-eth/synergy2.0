# Synergy Progress

## Current Milestone
- **M0 — Toolchain proof:** **COMPLETE & VERIFIED** on hardware (`f86d51c1`, `m0-rc2` release APK installed and launched cleanly).
- **Design Checkpoint (§5):** `docs/DESIGN.md` written from updated Stitch v2 (`3741821407341250031`); waiting for owner approval before **M1** UI implementation.

## Completed
- [x] Git repository initialized (`main`) with repo-local GitHub noreply email (`235299180+aotlover9-base-eth@users.noreply.github.com`)
- [x] `.gitignore`, `LICENSE` (`AGPL-3.0-or-later`), `AGENTS.md`, `PROGRESS.md` created
- [x] Public GitHub repo `aotlover9-base-eth/synergy2.0` created and pushed
- [x] Signing secrets configured from `~/.synergy-signing/synergy-release.p12`
- [x] `gradle/libs.versions.toml`, `gradle.properties`, `settings.gradle.kts`, `build.gradle.kts`, `.github/workflows/build.yml` added
- [x] All 5 modules (`:core:protocol`, `:core:bluetooth`, `:core:designsystem`, `:core:audio`, `:app`) scaffolded with unit tests and blank M0 default-Material-3 launcher
- [x] Fixed `compileSdk` to `37.1` (`release(37) { minorApiLevel = 1 }`) for Compose BOM `2026.12.00` (`1.13.1`)
- [x] **M0 Gate (`m0-rc2`) CI green** and release APK installed/opened on `f86d51c1`
- [x] Downloaded and audited Stitch v2 (all 11 screens + design system) into `.refs/stitch/v2/`
- [x] Wrote `docs/DESIGN.md` covering navigation, all screen/system wireframes, tokens, §9 motion table, layered vector illustrations, and 3 design alternatives

## Next
- [ ] Owner approves `docs/DESIGN.md` (and picks taste alternatives for Home, Noise Switch, and EQ)
- [ ] **M1:** Implement `:core:designsystem` tokens, themes, motion, layered vectors, components, and Demo Mode screens (or start non-UI `:core:protocol` while awaiting approval)

## Open Problems & Risks
- Local `gradle` is not installed; CI uses `gradle/actions/setup-gradle@v6` (`gradle-version: '9.9.4'`).
- Hardware-specific `[VERIFY]` items (Redmi Buds 6 UUIDs/handshake/EQ config `37`, active codec API, phone EQ session attachment, `RECORD_AUDIO` visualizer) remain unverified until M2/M3 hardware testing.

## Hardware Test Results
- **M0 (`m0-rc2` on `f86d51c1`):** Installed signed release APK and opened blank Material 3 launcher cleanly.
