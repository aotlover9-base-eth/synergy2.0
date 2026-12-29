# Synergy Progress

## Current Milestone
- **M0 — Toolchain proof:** CI green (`m0-rc2`); awaiting owner M0 APK install/launch verification and Stitch UI refinement before `docs/DESIGN.md` approval for **M1**.

## Completed
- [x] Git repository initialized (`main`) with repo-local GitHub noreply email (`235299180+aotlover9-base-eth@users.noreply.github.com`)
- [x] `.gitignore`, `LICENSE` (`AGPL-3.0-or-later`), `AGENTS.md`, `PROGRESS.md` created
- [x] Public GitHub repo `aotlover9-base-eth/synergy2.0` created and pushed
- [x] Signing secrets configured from `~/.synergy-signing/synergy-release.p12`
- [x] `gradle/libs.versions.toml`, `gradle.properties`, `settings.gradle.kts`, `build.gradle.kts`, `.github/workflows/build.yml` added
- [x] All 5 modules (`:core:protocol`, `:core:bluetooth`, `:core:designsystem`, `:core:audio`, `:app`) scaffolded with unit tests and blank M0 default-Material-3 launcher
- [x] Fixed `compileSdk` to `37.1` (`release(37) { minorApiLevel = 1 }`) for Compose BOM `2026.12.00` (`1.13.1`)
- [x] **M0 Gate (`m0-rc2`) CI green** (Run `52509124550`: `test`, `lintDebug`, signed/R8-minified `assembleRelease`, GitHub release `m0-rc2`)
- [x] Downloaded and reviewed all 5 Stitch HTML screens in `.refs/stitch/` (`3741821407341250031`) and prepared detailed Stitch refinement prompt

## Next
- [ ] Owner: install & open `m0-rc2` `app-release.apk` on Android phone, back up `~/.synergy-signing/`
- [ ] Owner: apply refinement prompt in Stitch (`3741821407341250031`), then tell agent to re-fetch Stitch screens
- [ ] Write `docs/DESIGN.md` and wait for owner approval before writing M1 UI code (non-UI `:core:protocol` work can proceed if approved)

## Open Problems & Risks
- Local `gradle` is not installed; CI uses `gradle/actions/setup-gradle@v6` (`gradle-version: '9.9.4'`).
- Hardware-specific `[VERIFY]` items (Redmi Buds 6 UUIDs/handshake/EQ config `37`, active codec API, phone EQ session attachment, `RECORD_AUDIO` visualizer) remain unverified until M2/M3 hardware testing.

## Hardware Test Results
- **M0 (`m0-rc2`):** CI passed; awaiting owner install/open test on device.
