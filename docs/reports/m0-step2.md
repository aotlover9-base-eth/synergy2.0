# M0 Step 2 — Version Catalog, Gradle Config, CI, Signing Secrets

- Configured GitHub Actions repository secrets (`SIGNING_KEYSTORE_B64`, `SIGNING_KEYSTORE_PASSWORD`, `SIGNING_KEY_PASSWORD`, `SIGNING_KEY_ALIAS`) from existing `~/.synergy-signing/` without modifying the key.
- Added `gradle/libs.versions.toml` pinning Gradle `9.9.4`, AGP `9.5.3`, Kotlin `2.5.0`, Compose BOM `2026.12.00`, Material 3 `1.5.0`, `core-ktx` `1.20.0`, `activity-compose` `1.13.1`, and `kotlinx-coroutines` `1.11.0`.
- Added `gradle.properties`, `settings.gradle.kts`, root `build.gradle.kts`, and `.github/workflows/build.yml`.
