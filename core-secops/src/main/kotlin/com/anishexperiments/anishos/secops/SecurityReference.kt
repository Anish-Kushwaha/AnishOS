package com.anishexperiments.anishos.secops

/** Offline defensive security playbooks and reference sheets built into AnishOS. */
object SecurityReference {
    val TOPICS = listOf("owasp", "api", "linux", "cloud", "crypto", "ir", "mitre", "http", "ctf")

    fun lookup(topic: String): String = when (topic.lowercase()) {
        "owasp" -> """
            OWASP Top 10 Triage Checklist:
            1. Broken Access Control (verify authz server-side per object)
            2. Cryptographic Failures (TLS 1.2+, AEAD, no hardcoded keys)
            3. Injection (parameterized SQL, output encoding)
            4. Insecure Design (threat model before coding)
            5. Security Misconfig (headers, default creds, CORS)
            6. Vulnerable Components (audit lockfiles/SBOM)
            7. Auth Failures (rate limit, MFA/passkeys, session rotate)
            8. Data Integrity (verify signatures, CI provenance)
            9. Logging & Monitoring (hash-chained audit logs)
            10. SSRF (allowlist outbound hosts, block metadata IPs)
        """.trimIndent()

        "api" -> """
            OWASP API Security Checklist:
            - Enforce object-level authz (prevent BOLA/IDOR) on every endpoint
            - Validate JWT issuer, audience, exp, and reject alg=none
            - Rate limit login, OTP, search, and expensive queries
            - Restrict mass assignment with explicit DTO allowlists
            - Never return stack traces, internal IPs, or secrets in JSON
            - Require HTTPS + strict CORS origins (never '*' with creds)
        """.trimIndent()

        "linux" -> """
            Linux Hardening Checklist:
            - Disable SSH root login & password auth
            - Least privilege: review SUID/SGID & sudoers
            - Enable firewall (nftables/ufw) default-deny inbound
            - Keep kernel & packages patched (unattended-upgrades)
            - Audit listening sockets (ss -tulpn) & systemd units
            - Protect secrets (0600 perms, tmpfs, never in env dumps)
        """.trimIndent()

        "cloud" -> """
            Cloud & Supabase Hardening:
            - Enable RLS on every table; wrap auth.uid() in (select auth.uid())
            - Revoke anon grants on private tables; verify policies with tests
            - Enable leaked password protection & email verification
            - Store signing keys/tokens in secret managers (never in git/APKs)
            - Enforce HTTPS-only, HSTS, CSP, and least-privilege IAM roles
            - Monitor audit logs & configure billing/quota anomaly alerts
        """.trimIndent()

        "crypto" -> """
            Applied Crypto Baseline:
            - Passwords: Argon2id / scrypt / bcrypt (never SHA-256 or MD5)
            - Symmetric: AES-256-GCM or ChaCha20-Poly1305 (unique nonce)
            - Signing/MAC: Ed25519 or HMAC-SHA256 with constant-time compare
            - CSPRNG: SecureRandom / crypto.getRandomValues only
            - Key storage: Android Keystore / hardware-backed enclaves
            - Transport: TLS 1.3 preferred, TLS 1.2 minimum
        """.trimIndent()

        "ir" -> """
            Incident Response Triage (PICERL):
            1. Prepare: runbooks, backups, audit verification
            2. Identify: preserve volatile logs & confirm IOCs
            3. Contain: isolate host / trigger AnishOS LOCKDOWN
            4. Eradicate: revoke creds, patch root cause
            5. Recover: restore clean images, monitor closely
            6. Lessons: document timeline & harden controls
        """.trimIndent()

        "mitre" -> """
            MITRE ATT&CK Defensive Triage:
            - Initial Access: audit phishing, exposed services, OAuth tokens
            - Execution: review unexpected scripts, shells, cron/jobs
            - Persistence: inspect startup services, SSH keys, systemd timers
            - Privilege Esc: check sudoers, SUID, capabilities, kernel patch
            - Credential Access: rotate API keys, check leaked creds, enforce MFA
            - Exfiltration: review egress spikes, DNS anomalies, audit chain
        """.trimIndent()

        "http" -> """
            Security Headers Baseline:
            - Strict-Transport-Security: max-age=31536000; includeSubDomains
            - Content-Security-Policy: default-src 'self'
            - X-Frame-Options: DENY
            - X-Content-Type-Options: nosniff
            - Referrer-Policy: strict-origin-when-cross-origin
            - Permissions-Policy: minimize sensors/mic/camera
        """.trimIndent()

        "ctf" -> """
            CTF & Recon Triage Workflow:
            1. Identify scope & rules (authorized targets only)
            2. Inspect encoding layers (Base64, Hex, URL, ROT13)
            3. Check file metadata, hashes (SHA-256), and headers
            4. Map protocols & ports cleanly before deep analysis
            5. Keep structured notes & verify findings reproducibly
            6. Document remediation steps alongside every discovery
        """.trimIndent()

        else -> "Topics: ${TOPICS.joinToString(" | ")}   (use: sec ref <topic>)"
    }
}
