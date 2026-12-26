package com.anishexperiments.anishos.secops

import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class Finding(val severity: String, val title: String, val fix: String)

data class LocalPostureInput(
    val androidApi: Int,
    val securityPatch: String,
    val debuggable: Boolean,
    val deviceLocked: Boolean,
    val hmacArmed: Boolean,
    val auditValid: Boolean,
    val auditEntries: Int,
    val localIp: String
)

/**
 * Defensive configuration and posture auditor (`VulnAudit`).
 * Inspects security headers, TLS protocol/expiry, cookie flags, HTTP->HTTPS redirects,
 * and local device security hygiene without generating or sending exploit payloads.
 */
object VulnAuditEngine {
    fun auditRemote(rawTarget: String, timeoutMs: Int = 5000): String {
        val host = rawTarget.trim().removePrefix("https://").removePrefix("http://").substringBefore("/").substringBefore(":")
        if (host.isBlank()) return "Usage: enter an authorized URL or domain."
        val httpsUrl = if (rawTarget.startsWith("https://")) rawTarget.trim() else "https://$host"
        val findings = ArrayList<Finding>()

        // 1. Check HTTP -> HTTPS redirect
        try {
            val httpConn = (URL("http://$host").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", "AnishOS-VulnAudit/2.0")
            }
            val code = httpConn.responseCode
            val loc = httpConn.getHeaderField("Location").orEmpty()
            httpConn.disconnect()
            if (code in 200..299) {
                findings.add(Finding("HIGH", "Plaintext HTTP served without HTTPS redirect (status $code)", "Redirect all port 80 traffic to https:// via 301."))
            } else if (code in 300..399 && !loc.startsWith("https://", ignoreCase = true)) {
                findings.add(Finding("MEDIUM", "HTTP redirect does not target HTTPS ($loc)", "Point Location header to https://$host."))
            }
        } catch (_: Exception) {
            findings.add(Finding("INFO", "Port 80 unreachable or blocked (good if HTTPS-only)", "No action needed."))
        }

        // 2. HTTPS headers + cookie flags
        var statusLine = "unreachable"
        var score = 0
        try {
            val conn = (URL(httpsUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", "AnishOS-VulnAudit/2.0")
            }
            val status = conn.responseCode
            statusLine = "HTTP $status"
            val headers = conn.headerFields.entries
                .filter { it.key != null }
                .associate { it.key.lowercase() to it.value }
            conn.disconnect()

            val required = listOf(
                "strict-transport-security" to ("MEDIUM" to "Missing HSTS header"),
                "content-security-policy" to ("MEDIUM" to "Missing Content-Security-Policy"),
                "x-frame-options" to ("LOW" to "Missing X-Frame-Options (clickjacking defense)"),
                "x-content-type-options" to ("LOW" to "Missing X-Content-Type-Options: nosniff"),
                "referrer-policy" to ("LOW" to "Missing Referrer-Policy"),
                "permissions-policy" to ("INFO" to "Missing Permissions-Policy")
            )
            required.forEach { (h, sevTitle) ->
                if (headers.containsKey(h)) score++
                else findings.add(Finding(sevTitle.first, sevTitle.second, "Add $h in web server / proxy config."))
            }

            headers["server"]?.firstOrNull()?.let {
                if (Regex("\\d").containsMatchIn(it)) {
                    findings.add(Finding("LOW", "Server banner discloses version: $it", "Suppress version tokens (e.g. server_tokens off)."))
                }
            }
            headers["x-powered-by"]?.firstOrNull()?.let {
                findings.add(Finding("LOW", "X-Powered-By discloses stack: $it", "Remove X-Powered-By response header."))
            }
            headers["set-cookie"]?.forEach { cookie ->
                val lower = cookie.lowercase()
                if (!lower.contains("secure") || !lower.contains("httponly")) {
                    findings.add(Finding("MEDIUM", "Cookie missing Secure/HttpOnly flag: ${cookie.substringBefore(";")}", "Set Secure; HttpOnly; SameSite=Lax on session cookies."))
                }
            }
        } catch (e: Exception) {
            findings.add(Finding("HIGH", "HTTPS request failed: ${e.message}", "Verify TLS listener on port 443."))
        }

        // 3. TLS protocol & certificate expiry
        var tlsSummary = "unavailable"
        try {
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            (factory.createSocket() as SSLSocket).use { s ->
                s.connect(InetSocketAddress(host, 443), timeoutMs)
                s.soTimeout = timeoutMs
                s.startHandshake()
                val proto = s.session.protocol
                val cert = s.session.peerCertificates.firstOrNull() as? X509Certificate
                val days = if (cert != null) TimeUnit.MILLISECONDS.toDays(cert.notAfter.time - System.currentTimeMillis()) else -1L
                tlsSummary = "$proto · ${days}d left"
                if (proto == "TLSv1" || proto == "TLSv1.1" || proto.startsWith("SSL")) {
                    findings.add(Finding("HIGH", "Deprecated TLS protocol negotiated: $proto", "Disable SSL/TLS < 1.2."))
                }
                if (cert != null && days < 0) {
                    findings.add(Finding("CRITICAL", "TLS certificate EXPIRED (${days}d)", "Renew and redeploy certificate immediately."))
                } else if (cert != null && days < 14) {
                    findings.add(Finding("MEDIUM", "TLS certificate expires soon (${days}d left)", "Verify automated renewal (ACME/certbot)."))
                }
            }
        } catch (e: Exception) {
            findings.add(Finding("HIGH", "TLS handshake check failed: ${e.message}", "Check cert chain and port 443."))
        }

        val grade = when (score) {
            6 -> "A+"; 5 -> "A"; 4 -> "B"; 3 -> "C"; 2 -> "D"; else -> "F"
        }
        return buildString {
            appendLine("VulnAudit 2.0 (defensive misconfig report)")
            appendLine("Target : $httpsUrl ($statusLine)")
            appendLine("Headers: $score/6 (Grade $grade) | TLS: $tlsSummary")
            appendLine("----------------------------------------")
            if (findings.isEmpty()) appendLine("[OK] No common misconfigurations detected.")
            else findings.forEach {
                appendLine("[${it.severity}] ${it.title}")
                appendLine("  fix: ${it.fix}")
            }
        }.trimEnd()
    }

    fun auditLocalHost(input: LocalPostureInput): String {
        val findings = ArrayList<Finding>()
        if (input.debuggable) findings.add(Finding("MEDIUM", "Build is debuggable (debug APK)", "Use release-signed non-debuggable builds for production."))
        if (!input.hmacArmed) findings.add(Finding("MEDIUM", "Watch<->Phone HMAC key not yet armed", "Accept pairing on Mother Phone to exchange 256-bit HMAC key."))
        if (!input.auditValid) findings.add(Finding("CRITICAL", "AuditChain integrity verification FAILED", "Inspect /logs/audit.chain immediately."))
        if (!input.deviceLocked) findings.add(Finding("INFO", "Device lock screen / vault currently unlocked", "Enable PIN vault lock when unattended."))
        if (input.androidApi < 30) findings.add(Finding("MEDIUM", "Host Android API ${input.androidApi} is older", "Keep OS security updates current."))

        return buildString {
            appendLine("VulnAudit Local Host Posture")
            appendLine("Android API : ${input.androidApi}  |  Patch: ${input.securityPatch}")
            appendLine("IP Address  : ${input.localIp}")
            appendLine("AuditChain  : ${if (input.auditValid) "INTACT" else "BROKEN"} (${input.auditEntries} entries)")
            appendLine("HMAC IPC    : ${if (input.hmacArmed) "ARMED" else "UNPAIRED"}")
            appendLine("----------------------------------------")
            if (findings.isEmpty()) append("[OK] Local host posture clean.")
            else findings.forEach {
                appendLine("[${it.severity}] ${it.title}")
                append("  fix: ${it.fix}\n")
            }
        }.trimEnd()
    }
}
