package com.anishexperiments.anishos.secops

import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Defensive, authorized single-target network and TLS inspection utilities
 * for cybersecurity researchers and operators.
 */
object NetDiagnostics {
    private val PORT_INFO = mapOf(
        21 to "FTP (cleartext auth — prefer SFTP/FTPS)",
        22 to "SSH (enforce key auth, disable root password)",
        23 to "Telnet (UNENCRYPTED — disable immediately)",
        25 to "SMTP (check STARTTLS, SPF/DKIM/DMARC)",
        53 to "DNS (verify recursion ACLs & DNSSEC)",
        80 to "HTTP (redirect permanently to HTTPS)",
        110 to "POP3 (cleartext — prefer 995 POP3S)",
        143 to "IMAP (cleartext — prefer 993 IMAPS)",
        443 to "HTTPS (audit TLS 1.2+/1.3, HSTS, CSP)",
        445 to "SMB (never expose publicly; enforce signing)",
        993 to "IMAPS (TLS encrypted mail)",
        1433 to "MSSQL (isolate behind VPN/firewall)",
        3306 to "MySQL (bind localhost or private VPC)",
        3389 to "RDP (require VPN/NLA/MFA)",
        5432 to "PostgreSQL (restrict pg_hba & enforce TLS)",
        6379 to "Redis (often unauth if exposed — block WAN)",
        8080 to "HTTP-Alt (verify auth & reverse-proxy TLS)",
        8443 to "HTTPS-Alt (check cert SAN & expiry)",
        27017 to "MongoDB (enforce auth & private bind)"
    )

    fun portInfo(port: Int): String =
        PORT_INFO[port] ?: "TCP/UDP $port (verify service banner & least exposure)"

    fun calcCidr(cidr: String): String {
        val parts = cidr.trim().split("/")
        if (parts.size != 2) return "Usage: 192.168.1.0/24"
        val ipBytes = parts[0].split(".").mapNotNull { it.toIntOrNull() }
        val prefix = parts[1].toIntOrNull()
        if (ipBytes.size != 4 || ipBytes.any { it !in 0..255 } || prefix == null || prefix !in 0..32) {
            return "Invalid IPv4 CIDR: $cidr"
        }
        val ipInt = (ipBytes[0] shl 24) or (ipBytes[1] shl 16) or (ipBytes[2] shl 8) or ipBytes[3]
        val mask = if (prefix == 0) 0 else (-1 shl (32 - prefix))
        val network = ipInt and mask
        val broadcast = network or mask.inv()
        val wildcard = mask.inv()
        val total = 1L shl (32 - prefix)
        val usable = when {
            prefix == 32 -> 1L
            prefix == 31 -> 2L
            else -> (total - 2L).coerceAtLeast(0L)
        }
        val firstHost = if (prefix >= 31) network else network + 1
        val lastHost = if (prefix >= 31) broadcast else broadcast - 1
        return buildString {
            appendLine("CIDR      : ${fmtIp(network)}/$prefix")
            appendLine("Netmask   : ${fmtIp(mask)}")
            appendLine("Wildcard  : ${fmtIp(wildcard)}")
            appendLine("Network   : ${fmtIp(network)}")
            appendLine("Broadcast : ${fmtIp(broadcast)}")
            appendLine("Range     : ${fmtIp(firstHost)} - ${fmtIp(lastHost)}")
            append("Hosts     : $usable usable ($total total)")
        }
    }

    private fun fmtIp(v: Int): String =
        "${(v ushr 24) and 0xFF}.${(v ushr 16) and 0xFF}.${(v ushr 8) and 0xFF}.${v and 0xFF}"

    fun resolveDns(host: String): String = try {
        val t0 = System.nanoTime()
        val addrs = InetAddress.getAllByName(host.trim())
        val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
        buildString {
            appendLine("DNS $host (${ms}ms):")
            addrs.forEach { appendLine(" - ${it.hostAddress} (${it.canonicalHostName})") }
        }.trimEnd()
    } catch (e: Exception) {
        "DNS lookup failed: ${e.message}"
    }

    fun checkTcpPort(host: String, port: Int, timeoutMs: Int = 2500): String {
        if (port !in 1..65535) return "Invalid port: $port"
        val cleanHost = host.trim()
        return try {
            val t0 = System.nanoTime()
            Socket().use { s ->
                s.connect(InetSocketAddress(cleanHost, port), timeoutMs)
            }
            val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
            "OPEN  $cleanHost:$port (${ms}ms)\nInfo: ${portInfo(port)}"
        } catch (e: Exception) {
            "CLOSED/FILTERED $cleanHost:$port (${e.javaClass.simpleName}: ${e.message})"
        }
    }

    fun auditHttpHeaders(rawUrl: String, timeoutMs: Int = 5000): String {
        val normalized = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) rawUrl else "https://$rawUrl"
        return try {
            val conn = (URL(normalized).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", "AnishOS-SecAudit/1.0")
            }
            val status = conn.responseCode
            val headers = conn.headerFields.entries
                .filter { it.key != null }
                .associate { it.key.lowercase() to it.value.joinToString(", ") }
            conn.disconnect()

            val checks = listOf(
                "strict-transport-security" to "HSTS",
                "content-security-policy" to "CSP",
                "x-frame-options" to "X-Frame-Options",
                "x-content-type-options" to "X-Content-Type-Options",
                "referrer-policy" to "Referrer-Policy",
                "permissions-policy" to "Permissions-Policy"
            )
            var score = 0
            val lines = ArrayList<String>()
            checks.forEach { (key, label) ->
                val present = headers.containsKey(key)
                if (present) score += 1
                lines.add("${if (present) "[OK]  " else "[MISS]"} $label")
            }
            headers["server"]?.let { lines.add("[INFO] Server banner exposed: $it") }
            headers["x-powered-by"]?.let { lines.add("[WARN] X-Powered-By exposed: $it") }
            val grade = when (score) {
                6 -> "A+"
                5 -> "A"
                4 -> "B"
                3 -> "C"
                2 -> "D"
                else -> "F"
            }
            buildString {
                appendLine("HTTP Audit: $normalized")
                appendLine("Status: $status  |  Score: $score/6  |  Grade: $grade")
                append(lines.joinToString("\n"))
            }
        } catch (e: Exception) {
            "HTTP audit failed: ${e.message}"
        }
    }

    fun inspectTlsCert(host: String, port: Int = 443, timeoutMs: Int = 5000): String {
        val cleanHost = host.trim()
        return try {
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            (factory.createSocket() as SSLSocket).use { socket ->
                socket.connect(InetSocketAddress(cleanHost, port), timeoutMs)
                socket.soTimeout = timeoutMs
                socket.startHandshake()
                val session = socket.session
                val cert = session.peerCertificates.firstOrNull() as? X509Certificate
                    ?: return "No X.509 certificate returned"
                val fp = MessageDigest.getInstance("SHA-256")
                    .digest(cert.encoded)
                    .joinToString(":") { "%02X".format(it) }
                val daysLeft = TimeUnit.MILLISECONDS.toDays(cert.notAfter.time - System.currentTimeMillis())
                val sans = cert.subjectAlternativeNames
                    ?.mapNotNull { it.getOrNull(1)?.toString() }
                    ?.take(6)
                    ?.joinToString(", ")
                    ?: "none"
                buildString {
                    appendLine("TLS $cleanHost:$port")
                    appendLine("Proto  : ${session.protocol} (${session.cipherSuite})")
                    appendLine("Subject: ${cert.subjectX500Principal.name}")
                    appendLine("Issuer : ${cert.issuerX500Principal.name}")
                    appendLine("Expiry : ${cert.notAfter} (${daysLeft}d left)")
                    appendLine("SANs   : $sans")
                    append("SHA256 : ${fp.take(47)}...")
                }
            }
        } catch (e: Exception) {
            "TLS inspect failed: ${e.message}"
        }
    }
}
