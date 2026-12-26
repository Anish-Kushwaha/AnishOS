package com.anishexperiments.anishos.secops

/** Offline defensive security playbooks and reference sheets built into AnishOS. */
object SecurityReference {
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

        "linux" -> """
            Linux Hardening Checklist:
            - Disable SSH root login & password auth
            - Least privilege: review SUID/SGID & sudoers
            - Enable firewall (nftables/ufw) default-deny inbound
            - Keep kernel & packages patched (unattended-upgrades)
            - Audit listening sockets (ss -tulpn) & systemd units
            - Protect secrets (0600 perms, tmpfs, never in env dumps)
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

        "http" -> """
            Security Headers Baseline:
            - Strict-Transport-Security: max-age=31536000; includeSubDomains
            - Content-Security-Policy: default-src 'self'
            - X-Frame-Options: DENY
            - X-Content-Type-Options: nosniff
            - Referrer-Policy: strict-origin-when-cross-origin
            - Permissions-Policy: minimize sensors/mic/camera
        """.trimIndent()

        else -> "Topics: owasp | linux | ir | http   (use: sec ref <topic>)"
    }
}
