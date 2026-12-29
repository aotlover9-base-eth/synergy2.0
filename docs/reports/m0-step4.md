# M0 Step 4 — Fix compileSdk to 37.1 (`m0-rc2`)

- `m0-rc1` failed solely on `checkDebugAarMetadata` / `checkReleaseAarMetadata` because Compose BOM `2026.12.00` (`1.13.1` artifacts) requires `compileSdk 37.1+`.
- Updated `:app`, `:core:designsystem`, `:core:bluetooth`, and `:core:audio` `build.gradle.kts` to AGP 9 `compileSdk { version = release(37) { minorApiLevel = 1 } }`.
- Tagged `m0-rc2` for CI verification.
