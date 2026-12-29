# Synergy — Agent Working Rules

Read `PROGRESS.md`, `AGENTS.md`, and the project prompt before making changes.

## Project Identity
- App: **Synergy** — universal Bluetooth audio device manager for Android
- Stack: Kotlin 2.5.0, Jetpack Compose (BOM 2026.12.00), Material 3 Expressive (`1.5.0`), AGP `9.5.3` (built-in Kotlin), Gradle `9.9.4`
- SDK: `minSdk = 31` (Android 12+), `compileSdk = 37.1`, `targetSdk = 37`
- Application ID: `io.github.aotlover9baseeth.synergy`
- License: `AGPL-3.0-or-later` (no `INTERNET` permission, no location permission, no ads/analytics)

## Non-Negotiable Rules
1. **No fake data:** Unknown values display `"Not available"`. Never guess battery, codec, or mode.
2. **No dead controls:** Enable a control only if the app can actually send that command to that device.
3. **No hardcoded design values in feature code:** Colors, corner radii, typography, spacing, and motion tokens come exclusively from `:core:designsystem`.
4. **Design gate before UI:** No UI code beyond M0's blank default-Material-3 launcher until `docs/DESIGN.md` is approved by the owner.
5. **No local Gradle builds or tests:** Never run `gradle`, `gradlew`, local tests, lint, or APK builds locally. All verification runs on GitHub Actions at milestone gates (`m<N>-rc<R>` / `v*` tags).
6. **Static self-review before every commit:** Verify imports, symbol signatures, exhaustive `when` over sealed types, manifest registrations, string/vector resources, opt-in annotations, and co-written unit tests.
7. **Commit and push after every step:** Conventional Commits (`feat(scope): ...`, `fix(scope): ...`, `ci: ...`, `docs: ...`), one logical change per commit. Never force-push `main` or rewrite published history.
8. **No secrets in the repo:** Public repo — never commit keystores, passwords, tokens, MAC addresses, or unredacted logs.
9. **No unsafe protocol commands:** Debug-only protocol experiments never ship enabled; never send firmware-update, factory-reset, pairing-wipe, or hidden debug commands. Never invent Bluetooth commands, UUIDs, library versions, or Android APIs.
10. **Stay in scope & report honestly:** Do not build §22 backlog items until asked. Distinguish "written/CI-passed" from "verified on hardware".

## Multi-Agent Watchdog Rules (§4.5)
- Leader agent runs as watchdog, managing up to 5 parallel worker agents on non-overlapping files/modules with agreed interfaces.
- Workers never edit the same file and never commit, tag, or push; only the leader commits, tags, pushes, and writes step reports in `docs/reports/`.
- Reference repos go only in `.refs/` (gitignored). Never execute code from `.refs/`.
