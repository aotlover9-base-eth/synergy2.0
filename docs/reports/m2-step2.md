# M2 Step 2 — Pure Protocol Codecs (`:core:protocol`), `NOTICE`, `PROTOCOLS.md`, and DataStore Persistence

- Implemented pure Kotlin/JVM Galaxy Buds2 protocol stack (`GalaxyCrc16`, `GalaxySppFrame` + `GalaxyStreamDecoder`, `GalaxyBuds2Codec`) with all 5 §14.6 vector tests and 10,000-iteration fuzz test (`GalaxyProtocolTest`).
- Implemented pure Kotlin/JVM Redmi Buds 6 protocol stack (`RedmiAuth` SAFER+ 128-bit, `RedmiFrame` + `RedmiStreamDecoder`, `RedmiCommands`, `RedmiParsers`) with §15.3 auth vectors, 22 captured frame fixture tests, EQ curve tests, and 10,000-iteration fuzz test (`RedmiProtocolTest`).
- Added `NOTICE` and `docs/PROTOCOLS.md` recording reference commits (`b5906c4` and `85d5211`), licensing (`AGPL-3.0-or-later`), and verification status.
- Added `SynergyPreferencesStore` (`androidx.datastore:datastore-preferences:1.3.0`) and `HybridDeviceRepository` with persistence/switching unit tests (`SynergyPersistenceAndHybridTest`).
