# ANISH_OS Production Readiness & Release Runbook

## 1. Completed in repository (`v2.2.1`)
- **Unified Sovereign UI/UX across all 3 surfaces:** Web (`app/`), Mother Phone (`phone/`), and Watch OS (`wear/`) all share the obsidian `#0F1419` + aqua-teal `#5EF2E8` design language (`SOVEREIGN MODULES`, `Dashboard`, `Cockpit`, `Neural Audio`, `Knowledge Scan`, `Habits`, `Goals`, `Missions`, `Projects`, `Knowledge`, `Reflections`, `Notes`, `Finances`, `Analytics`).
- **Core OS unit tests:** `:core-protocol:test`, `:core-kernel:test`, and `:core-secops:test` cover `WireCodec`, HMAC-SHA256 signing/replay/expiry, `AnishFS` CRUD + Trash + 128 KB/500-inode bounds, `AuditChain` tamper detection, PIN 5-strike 30s lockout backoff, `CalcEngine`, `SovereignStore`, `NetProbe` port cap, and `VulnAudit` local posture.
- **Android hardening:**
  - `usesCleartextTraffic="false"` and HTTPS-only `network_security_config.xml` on both `phone/` and `wear/`.
  - `WebView` hardened (`allowFileAccess = false`, `allowContentAccess = false`, `MIXED_CONTENT_NEVER_ALLOW`, `http`/`https`-only navigation guard).
  - R8 minification, resource shrinking, and `proguard-rules.pro` enabled for `release` builds.
  - Persistent Keystore AES-GCM encrypted `AnishFS` + `/etc/shadow.hash` PIN storage + 10-minute pairing request expiry.
  - `onPause()` / `onResume()` lifecycle hygiene + downsampled off-thread Gallery image SHA-256 hashing.
  - Live `SYSTEM WARNING` banner driven by real `AuditChain`, HMAC pairing, default-PIN, and mission state.
- **Web hardening:**
  - Production security headers (`HSTS`, `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy`, `CSP`) in `next.config.ts`.
  - Readiness endpoint at `/api/health`.
  - Offline-first `localStorage` + owner-scoped RLS `public.sovereign_state` migration (`supabase/migrations/202612280001_sovereign_os_state.sql`).
- **CI/CD:** `ci.yml` (Node 22 typecheck + production Next.js build), `android.yml` (core tests + Android Lint + debug + R8 release APKs + `SHA256SUMS.txt`), and `release.yml` (publishes GitHub Release assets on `v*` tags).

## 2. Manual Owner Actions Required Before Public Launch
These steps require your own private keys, dashboards, or physical hardware and cannot be automated safely in git:

1. **Configure Android Release Signing Secrets** (GitHub repo → *Settings → Secrets and variables → Actions*):
   - Generate a keystore locally (never commit it):
     ```bash
     keytool -genkeypair -v -keystore anishos-release.jks -alias anishos \
       -keyalg RSA -keysize 4096 -validity 10000
     base64 -w0 anishos-release.jks
     ```
   - Add repository secrets: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.
   - Without those secrets, CI still compiles and verifies R8 release APKs (unsigned) so regressions are caught immediately.

2. **Apply Supabase Migration & Auth Hardening:**
   - Apply `supabase/migrations/202612280001_sovereign_os_state.sql` to project `nueripsuvrfhylenqumi`.
   - In Supabase Auth settings: enable **Leaked Password Protection**, confirm email verification & rate-limit settings.

3. **Set Web Deployment Env Vars (Vercel / Cloud Run):**
   - `NEXT_PUBLIC_SUPABASE_URL`
   - `NEXT_PUBLIC_SUPABASE_PUBLISHABLE_KEY`

4. **Physical Hardware QA:**
   - Sideload signed `phone` and `wear` APKs onto a real Android phone and Samsung Galaxy Watch4 / Pixel Watch.
   - Change default vault PIN (`2026`) immediately under **Settings**.
   - Test pairing, HMAC lock/unlock, offline reconnection, battery drain, and rotary crown scrolling.
   - Cut a release tag (`git tag v2.2.1 && git push origin v2.2.1`) to publish the official GitHub Release.
