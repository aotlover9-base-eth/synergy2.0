# M3 Step 1 Report (`:core:bluetooth` & `:core:audio`)

Added vendor session control, RFCOMM transport, serialized command queuing, and the phone-side EQ DSP engine:

1. **RFCOMM Transport & Command Queue (`:core:bluetooth`):**
   - `RfcommTransport` & `AndroidRfcommConnector`: permission-checked `createRfcommSocketToServiceRecord` loop over ordered candidate UUIDs with `Dispatchers.IO`, discovery cancellation, connect timeout, reliable socket close, MAC-redacted diagnostics, and companion-app conflict detection (`Galaxy Wearable` / `Xiaomi Earbuds`).
   - `SerializedCommandQueue` & `ReconnectBackoff`: `Mutex`-serialized command execution with per-attempt timeout, 1 timeout retry, optional reconnect hook, and exponential backoff.
   - `DriverContracts.kt`: extended `DeviceState`, `DeviceCommand`, `ByteStreamTransport`, `TransportConnectException`, `ProtocolLogSink`, and `ProtocolHex`.
2. **Vendor Drivers (`:core:bluetooth`):**
   - `GalaxyBuds2Driver` & `GalaxyBuds2Session`: `MANAGER_INFO` handshake, `GalaxyStreamDecoder` loop, `EXTENDED_STATUS_UPDATED` / `STATUS_UPDATED` / `NOISE_CONTROLS_UPDATE` / `AMBIENT_VOLUME` / `FOTA_SW_VERSION` / `UNIVERSAL_ACK` handling, Buds2 EQ preset mapping, and runtime capability gating (`Beta`).
   - `RedmiBuds6Driver` & `RedmiBuds6Session`: `miwear` -> `fd2d` -> `spp` UUID preference, 4-step SAFER+ handshake, immediate `C0`/`C7` ACK responses, battery/firmware/ANC/transparency/wear/10-band custom EQ (`0x37`) + preset (`CUSTOM` `0x0A`) commands, and timeout retry (`Beta`).
3. **Phone EQ Engine (`:core:audio`):**
   - `PhoneEqEngine` & `EqTestAudioPlayer`: primary 10-band `DynamicsProcessing` with automatic `Equalizer` fallback, optional `BassBoost`/`Virtualizer` probed via `strengthSupported`, runtime `AudioEffect` session control `BroadcastReceiver`, explicit opt-in session-0 fallback, and safe built-in triad test tone playback.
4. **Unit Tests:**
   - Added `TransportAndQueueTest`, `GalaxyBuds2DriverTest`, `RedmiBuds6DriverTest`, and `PhoneEqEngineTest`.
