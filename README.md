# ANISH_OS v2.2 (Sovereign Edition)

**ANISH_OS** is a dual-device **Wear OS + Android** Operating System built in your exact **obsidian-carbon + luminous aqua-teal (`#5EF2E8`)** design language — featuring the **`SOVEREIGN MODULES`** sidebar (`Dashboard`, `Cockpit`, `Habits`, `Goals`, `Missions`, `Projects`, `Knowledge`, `Reflections`, `Notes`, `Finances`, `Analytics`, `Neural Audio`, `Knowledge Scan`) alongside every real system & defensive SecOps app.

## Built-in Native Applications (Standalone `.aapp` Modules)

| Category | Apps |
|---|---|
| **System Core** | `Terminal` (POSIX shell with `|`, `>`, `>>`, `;`, `$VAR`, `.sh` scripts), `SysMon` (`htop` RAM/DSK/BAT meters + PID killer), `Files` (CRUD file manager over `AnishFS`), `Trash` (FreeDesktop-style Recycle Bin: restore & empty), `Packages` (`apkg`), `Settings` (5 Linux TTY themes, PIN vault, Supabase Auth) |
| **Daily OS Apps** | `Gallery` (real device image import, preview, dims, SHA-256), `Browser` (embedded `WebView`, JS toggle, bookmarks, history, send URL to VulnAudit), `Editor` (`nano`-style text & `.sh` script editor/runner), `Notes` (markdown vault), `Calc` (`bc` arithmetic + DEC/HEX/BIN), `Clock` (live clock + focus timer) |
| **Standalone SecOps Apps** | **`NetProbe`** (authorized single-host TCP discovery, max 64 ports, RTT + service labels + DNS), **`VulnAudit`** (defensive HTTP header/redirect/cookie/TLS scanner + local Android host posture audit), **`CryptoLab`** (SHA-256/512/MD5, Base64/Hex, JWT analyzer, entropy, RFC 6238 TOTP), **`AuditLog`** (SHA-256 hash-chained integrity verifier) |
| **Control Plane** | **`WatchCtrl`** (Mother Phone master hypervisor over HMAC-SHA256 Wear Data Layer IPC: Watch Digital Twin, Ping/Lock/Unlock/Panic Lockdown, Alert Push, File Push, OTA `.aapp` deploy, IPC log, Pairing) |

## Build & Test

```bash
gradle --no-daemon :core-protocol:test :core-kernel:test :core-secops:test
gradle --no-daemon :wear:assembleDebug :phone:assembleDebug
```

## Security & Boundaries
- **APK-hosted Guest OS:** Runs on stock Galaxy Watch / Pixel Watch and Android phones without root or bootloader unlock, reading real `/proc`, `/sys`, `/dev` metrics via `AndroidWatchHal` / `AndroidPhoneHal`.
- **Authorized defensive tools only:** `NetProbe` and `VulnAudit` check explicitly entered authorized targets or the local device posture; no exploit payloads or stealth scanning.
- **No secrets on the wrist:** Supabase and future AI keys remain on the Mother Phone inside Android Keystore.
