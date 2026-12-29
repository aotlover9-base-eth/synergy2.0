# Synergy — Bluetooth Protocols (`docs/PROTOCOLS.md`)

> Honest protocol status ledger per §4.4 and §16.
> "Implemented from reference source / CI-tested" is distinct from **VERIFIED on real hardware**.

---

## 1. Samsung Galaxy Buds2 (`:core:protocol/.../galaxy/`)

- **Reference:** `timschneeb/GalaxyBudsClient` (GPL-3.0), commit `b5906c4`
- **Status:** Implemented in pure Kotlin/JVM with unit + 10,000-iteration fuzz tests; **not yet verified on owner hardware** (`BETA`).
- **Transport:** RFCOMM SPP UUID `2e73a4ad-332d-41fc-90e2-16bef06523f2`
- **Framing:** `FD | header(2, LE) | msgId(1) | payload | CRC16-CCITT(2, LE) | DD`
  - Low 10 bits of header = `1 + payload.size + 2`.
  - CRC16-CCITT (polynomial `0x1021`, initial `0x0000`) computed over `msgId + payload`.
  - Streaming decoder relies strictly on declared 10-bit length (never splits on `FD`/`DD` inside payloads).
- **Implemented Messages:**
  - Incoming decoders: `STATUS_UPDATED` (`0x60`), `EXTENDED_STATUS_UPDATED` (`0x61`), `NOISE_CONTROLS_UPDATE` (`0x77`), `AMBIENT_VOLUME` (`0x84`), `UNIVERSAL_ACK` (`0x42`), `FOTA_SW_VERSION` (`0xB4` read-only).
  - Outgoing commands: `NOISE_CONTROLS` (`0x78`: 0 off, 1 ANC, 2 ambient), `AMBIENT_VOLUME` (`0x84`: 0..2), `EQUALIZER` (`0x86`: 0 off, 1..5 presets), `MANAGER_INFO` (`0x88`: client type `2` = other + SDK int), `LOCK_TOUCHPAD` (`0x90`), `FIND_MY_EARBUDS_START` (`0xA0`), `FIND_MY_EARBUDS_STOP` (`0xA1`).
  - **Safety exclusions (§2.8):** No FOTA/firmware flash, factory reset, reboot, power-off, or hidden debug commands are implemented or sent.
- **Verified Test Vectors (§14.6):**
  - Noise off: `FD 04 00 78 00 F0 81 DD`
  - ANC: `FD 04 00 78 01 D1 91 DD`
  - Ambient: `FD 04 00 78 02 B2 A1 DD`
  - EQ off: `FD 04 00 86 00 3E B1 DD`
  - EQ bass: `FD 04 00 86 01 1F A1 DD`

---

## 2. Xiaomi / Redmi Buds 6 (`:core:protocol/.../redmi/`)

- **References:** `Xefise/redmi-buds-bar` (AGPL-3.0), commit `85d5211`, porting `Gadgetbridge` (AGPL-3.0).
- **Status:** Implemented in pure Kotlin/JVM with unit + 10,000-iteration fuzz tests; **[VERIFY] on Redmi Buds 6 hardware** (upstream tested Redmi Buds 8 / 8 Pro and assumes 6 matches 5 Pro).
- **Transport:** RFCOMM SPP UUID priority order:
  1. `df21fe2c-2515-4fdb-8886-f12c4d67927c` (MiWear)
  2. `0000fd2d-0000-1000-8000-00805f9b34fb`
  3. `00001101-0000-1000-8000-00805f9b34fb` (Standard SPP)
- **Framing:** `FE DC BA | type | opcode | length(2, BE) | [status=0x00 if !isRequest] | seq | payload | EF`
  - Types: `C4` phone request, `04` response, `C0` earbuds request, `C7` earbuds notification.
  - ACK for earbuds requests/notifications: `FE DC BA 04 <opcode> 00 02 00 <seq> EF`.
- **Authentication (SAFER+ 128-bit, 8 rounds):**
  - Verified against §15.3 vectors:
    - `00000000000000000000000000000000` -> `bca5905bc849392e7bf9fdcdc570ef77`
    - `67c6697351ff4aec29cdbaabf2fbe346` -> `12953ffa34f0b875cd3b6850b974856c`
- **Implemented Commands & Parsers:**
  - Handshake (`0x50` / `0x51`), `GET_DEVICE_INFO` (`0x02`), `GET_DEVICE_RUN_INFO` (`0x09`), `REPORT_STATUS` (`0x0E`), `ANC` (`0x08`), `SET_CONFIG` (`0xF2`), `GET_CONFIG` (`0xF3`), `NOTIFY_CONFIG` (`0xF4`).
  - TLV battery (`bit 7 = charging`, `bits 0..6 = %`, `0xFF = unknown`), firmware (`a.b.c.d`), ANC strength (`00` balanced, `01` light, `02` deep), Transparency strength (`00` regular, `01` voice, `02` ambient), presets (`00/01/05/06/0A`), 10-band custom EQ config `0x37` (`62..16000` Hz, `-6..+6` dB, `0x80 | magnitude`), Find earbuds (`0x09` stop-then-start), Wearing detection (inverted `0x00 = enabled`).

---

## 3. Tier B Planned Vendors (Not Implemented Yet)
- **Nothing / CMF, OnePlus / realme / Oppo:** §22 backlog — no vendor protocol bytes implemented or guessed. Handled by `GenericDriver` (`PLANNED` / `Basic`) until open-source references are added.
