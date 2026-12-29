# Synergy Progress

## Current Milestone
- **M0 — Toolchain proof** (triggering `m0-rc1` CI gate)

## Completed
- [x] Git repository initialized (`main`) with repo-local GitHub noreply email (`235299180+aotlover9-base-eth@users.noreply.github.com`)
- [x] `.gitignore`, `LICENSE` (`AGPL-3.0-or-later`), `AGENTS.md`, `PROGRESS.md` created
- [x] Public GitHub repo `aotlover9-base-eth/synergy2.0` created and pushed
- [x] Signing secrets configured from `~/.synergy-signing/synergy-release.p12`
- [x] `gradle/libs.versions.toml`, `gradle.properties`, `settings.gradle.kts`, `build.gradle.kts`, `.github/workflows/build.yml` added
- [x] All 5 modules (`:core:protocol`, `:core:bluetooth`, `:core:designsystem`, `:core:audio`, `:app`) scaffolded with unit tests and blank M0 default-Material-3 launcher

## Next
- [ ] Wait for `m0-rc1` GitHub Actions run (`test`, `lintDebug`, `assembleRelease`, GitHub release)
- [ ] Complete Stitch UI HTML review and generate detailed Stitch refinement prompt for owner
- [ ] After M0 CI is green, write `docs/DESIGN.md` and stop for owner approval

## Open Problems & Risks
- Local `gradle` is not installed; CI uses `gradle/actions/setup-gradle@v6` (`gradle-version: '9.9.4'`).
- Hardware-specific `[VERIFY]` items (Redmi Buds 6 UUIDs/handshake/EQ config `37`, active codec API, phone EQ session attachment, `RECORD_AUDIO` visualizer) remain unverified until M2/M3 hardware testing.

## Hardware Test Results
- None yet (M0 CI gate pending).
