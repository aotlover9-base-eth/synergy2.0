# Synergy Progress

## Current Milestone
- **M0 — Toolchain proof** (in progress)

## Completed
- [x] Git repository initialized (`main`) with repo-local GitHub noreply email (`235299180+aotlover9-base-eth@users.noreply.github.com`)
- [x] `.gitignore`, `LICENSE` (`AGPL-3.0-or-later`), `AGENTS.md`, `PROGRESS.md` created

## Next
- [ ] Create public GitHub repo `synergy2.0` and push initial foundation commit
- [ ] Set signing secrets on `synergy2.0` reusing `~/.synergy-signing/synergy-release.p12`
- [ ] Create `gradle/libs.versions.toml`, `settings.gradle.kts`, root `build.gradle.kts`, `gradle.properties`
- [ ] Scaffold 5 modules (`:app`, `:core:designsystem`, `:core:protocol`, `:core:bluetooth`, `:core:audio`) + blank M0 default-Material-3 launcher
- [ ] Add `.github/workflows/build.yml` and trigger M0 gate tag `m0-rc1`
- [ ] Download & review Stitch project `3741821407341250031` and produce detailed refinement prompt for owner
- [ ] After M0 CI is green, write `docs/DESIGN.md` and stop for owner approval

## Open Problems & Risks
- Local `gradle` is not installed; CI uses `gradle/actions/setup-gradle@v6` (`gradle-version: '9.9.4'`) and generates/provides the Gradle environment without hand-writing `gradle-wrapper.jar`.
- Hardware-specific `[VERIFY]` items (Redmi Buds 6 UUIDs/handshake/EQ config `37`, active codec API, phone EQ session attachment, `RECORD_AUDIO` visualizer) remain unverified until M2/M3 hardware testing.

## Hardware Test Results
- None yet (M0 in progress).
