# AnishOS v1.0 (`AEGIS`)

**AnishOS** is a dual-device, Android-Linux-backed **Guest Operating System** engineered for **Anish Kushwaha** (Founder & CEO, **ANISH ENTERPRISES**).

- **Watch Guest OS (`wear/`)** — Standalone-capable Wear OS APK for Samsung Galaxy Watch & Pixel Watch featuring a circular orbital HUD, rotary bezel/crown support, animated bootloader, PID scheduler, `AnishFS`, `AnishShell` (`root@anish:~$`), PIN vault lock, dynamic `.aapp` apps, and offline SecOps tooling.
- **Mother Phone Master Control Plane (`phone/`)** — Master Android APK that controls every Watch Guest OS subsystem over **HMAC-SHA256 signed Wear OS Data Layer IPC**, deploys OTA `.aapp` script packages, runs `watchctl` remote commands, provides a defensive cybersecurity workbench, and keeps Supabase Auth + Keystore AES-GCM secret storage strictly on the phone.

> Motto: *Secure • Automate • Innovate* · *"I don't follow the universe — I reprogram it."*

## Architecture

| Module | Role |
|---|---|
| `core-protocol/` | Zero-dependency IPC wire codec, typed `RemoteCommand` / `CommandAck` / `WatchTelemetry` / `AppPackageManifest`, capabilities, runlevels, themes, and **HMAC-SHA256 `IpcSigner`** with nonce replay protection. |
| `core-kernel/` | Microkernel (`AnishKernel`), ordered `anishd` boot stages, 6 protected system daemons (`PID 1..6`), cooperative process table, capability enforcement, Linux-style virtual filesystem (`AnishFS` with live `/proc`, `/sys`, `/dev` mounts), tamper-evident SHA-256 hash-chained `AuditChain` (`/logs/audit.chain`), and POSIX-inspired `AnishShell` (`|`, `>`, `>>`, `;`, `$VAR`, scripts). |
| `core-secops/` | Authorized defensive & cybersecurity researcher suite: offline hashing (`SHA-256`/`512`/`SHA-1`/`MD5`), Base64/Hex/URL codecs, JWT risk analyzer, Shannon entropy estimator, RFC 6238 TOTP generator, IPv4/CIDR calculator, DNS lookup, single-target TCP reachability check, HTTP security header auditor (A+ to F), TLS/X.509 cert inspector, and offline OWASP / Linux / IR / HTTP playbooks. |
| `wear/` | Round-screen Watch OS APK (`1.0.0`, `minSdk 30`, `targetSdk 35`) with `AndroidWatchHal`, `WatchSecureVault` (Keystore AES-GCM), `HudRingView`, custom launcher icons, and full OS shell. |
| `phone/` | Mother Phone Control Plane APK (`1.0.0`, `minSdk 26`, `targetSdk 35`) with `AndroidPhoneHal`, `PhoneOsController`, live Watch Digital Twin, `.aapp` package deployer, `AnishFS` push, `watchctl` dual-target shell, SecOps workbench, IPC monitor, and Supabase Auth. |
| `app/`, `lib/`, `supabase/` | Next.js web control center & RLS-protected PostgreSQL backend. |

## Build & Test

Requirements: JDK 17+, Android SDK Platform 35, Build Tools 35.0.0, Gradle 8.11.1.

```bash
# Run core OS unit tests
gradle --no-daemon :core-protocol:test :core-kernel:test :core-secops:test

# Build Watch Guest OS and Mother Phone APKs
gradle --no-daemon :wear:assembleDebug :phone:assembleDebug
```

Outputs:
- `wear/build/outputs/apk/debug/wear-debug.apk`
- `phone/build/outputs/apk/debug/phone-debug.apk`

## Security & Platform Boundaries

- **APK-hosted Guest OS:** On stock Galaxy Watch / Pixel Watch hardware, Android/Linux acts as the host hypervisor; AnishOS reads real host kernel data (`/proc/version`, `/proc/uptime`, `/proc/meminfo`, `Build`, `ActivityManager`, `BatteryManager`, `StatFs`, `NetworkInterface`) without requiring root or bootloader unlocking.
- **No secrets on the wrist:** Supabase sessions and future AI/API keys stay on the Mother Phone / server inside Android Keystore. Watch RPCs require both matching `linked_node` and a valid **HMAC-SHA256 signature** within the clock-skew and nonce-replay window.
- **Authorized defensive tooling:** `core-secops` performs offline crypto/analysis and explicit single-target diagnostics only (no automated sweeps or exploit payloads).
