# ANISH_OS v2.2.1 (Sovereign Production Edition)

**ANISH_OS** is a unified, production-hardened **Web + Android + Wear OS** Operating System designed in Anish Kushwaha's **obsidian (`#0F1419`) + luminous aqua-teal (`#5EF2E8`)** Sovereign aesthetic.

## Unified Modules
- **Sovereign Life-OS Modules:** `Dashboard` (`Welcome, Anish.`, live `SYSTEM WARNING`, `Daily Mission`, `Active Goals`, quote footer), `Cockpit` (`FOCUS ENGINE`, `TASK RELAY`, offline synthesized `NEURAL AUDIO`, `KNOWLEDGE SCAN`, quick links), `Habits`, `Goals`, `Missions`, `Projects`, `Knowledge`, `Reflections`, `Notes`, `Finances`, and `Analytics`.
- **Native OS & Defensive SecOps Apps (Phone + Watch):** `Terminal`, `Monitor`, `Files`, `Trash` (FreeDesktop Recycle Bin), `Gallery`, `Browser` (hardened WebView), `Editor`, `Calc`, `NetProbe` (authorized TCP discovery, max 64 ports), `VulnAudit` (defensive config & local host posture scanner), `CryptoLab`, `Audit Log` (SHA-256 hash-chained integrity), `Watch Controller` (HMAC-SHA256 Wear Data Layer hypervisor), `Packages`, and `Settings`.
- **Web Control Center (`app/`, `lib/`):** Next.js 16 + Supabase RLS cloud sync (`sovereign_state`, `paired_devices`, `profiles`) with offline-first `localStorage` fallback, Web Audio `NEURAL AUDIO`, client-side `CryptoLab`, and `/api/health`.

## Verification & Release Commands

```bash
# Web quality gate
npm run check

# Core OS unit tests + Android lint + Debug & R8 Release APKs
gradle --no-daemon :core-protocol:test :core-kernel:test :core-secops:test
gradle --no-daemon :phone:lintDebug :wear:lintDebug
gradle --no-daemon :phone:assembleDebug :wear:assembleDebug :phone:assembleRelease :wear:assembleRelease
```

See [PRODUCTION.md](./PRODUCTION.md) for keystore signing secrets, Supabase migration steps, and hardware QA before cutting a `v*` release tag.
