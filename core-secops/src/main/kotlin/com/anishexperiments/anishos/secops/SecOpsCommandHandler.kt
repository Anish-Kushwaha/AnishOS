package com.anishexperiments.anishos.secops

import com.anishexperiments.anishos.kernel.AnishKernel

/**
 * Integrates cybersecurity researcher tooling into AnishShell (`sec <cmd>`).
 */
class SecOpsCommandHandler(private val kernel: AnishKernel) {
    fun handle(args: List<String>): String {
        val sub = args.firstOrNull()?.lowercase() ?: return help()
        val rest = args.drop(1)
        return try {
            kernel.audit.record("secops", "sec.$sub", rest.firstOrNull().orEmpty())
            when (sub) {
                "help" -> help()
                "hash" -> {
                    if (rest.size < 2) "usage: sec hash <sha256|sha512|sha1|md5> <text>"
                    else CryptoToolkit.hash(rest[0], rest.drop(1).joinToString(" "))
                }
                "b64" -> when (rest.firstOrNull()) {
                    "enc" -> CryptoToolkit.b64Encode(rest.drop(1).joinToString(" "))
                    "dec" -> CryptoToolkit.b64Decode(rest.drop(1).joinToString(" "))
                    else -> "usage: sec b64 <enc|dec> <text>"
                }
                "hex" -> when (rest.firstOrNull()) {
                    "enc" -> CryptoToolkit.hexEncode(rest.drop(1).joinToString(" "))
                    "dec" -> CryptoToolkit.hexDecode(rest.drop(1).joinToString(" "))
                    else -> "usage: sec hex <enc|dec> <text>"
                }
                "url" -> when (rest.firstOrNull()) {
                    "enc" -> CryptoToolkit.urlEncode(rest.drop(1).joinToString(" "))
                    "dec" -> CryptoToolkit.urlDecode(rest.drop(1).joinToString(" "))
                    else -> "usage: sec url <enc|dec> <text>"
                }
                "jwt" -> {
                    if (rest.isEmpty()) "usage: sec jwt <token>"
                    else CryptoToolkit.inspectJwt(rest[0])
                }
                "pw" -> {
                    if (rest.isEmpty()) "usage: sec pw <candidate>"
                    else CryptoToolkit.estimateEntropy(rest.joinToString(" "))
                }
                "genpw" -> {
                    val len = rest.firstOrNull()?.toIntOrNull() ?: 20
                    val noSym = rest.contains("--nosym")
                    CryptoToolkit.generatePassword(len, symbols = !noSym)
                }
                "hmac" -> {
                    if (rest.size < 2) "usage: sec hmac <key> <message>"
                    else CryptoToolkit.hmacSha256(rest[0], rest.drop(1).joinToString(" "))
                }
                "rot13" -> {
                    if (rest.isEmpty()) "usage: sec rot13 <text>"
                    else CryptoToolkit.rot13(rest.joinToString(" "))
                }
                "totp" -> {
                    if (rest.isEmpty()) "usage: sec totp <base32-secret>"
                    else {
                        val (code, rem) = CryptoToolkit.generateTotp(rest[0])
                        "TOTP: $code (rotates in ${rem}s)"
                    }
                }
                "cidr" -> {
                    if (rest.isEmpty()) "usage: sec cidr <ip/prefix>"
                    else NetDiagnostics.calcCidr(rest[0])
                }
                "port" -> {
                    val p = rest.firstOrNull()?.toIntOrNull() ?: return "usage: sec port <number>"
                    "Port $p: ${NetDiagnostics.portInfo(p)}"
                }
                "dns" -> {
                    if (rest.isEmpty()) "usage: sec dns <hostname>"
                    else NetDiagnostics.resolveDns(rest[0])
                }
                "tcp" -> {
                    val host = rest.getOrNull(0) ?: return "usage: sec tcp <authorized-host> <port>"
                    val port = rest.getOrNull(1)?.toIntOrNull() ?: return "usage: sec tcp <authorized-host> <port>"
                    NetDiagnostics.checkTcpPort(host, port)
                }
                "headers" -> {
                    if (rest.isEmpty()) "usage: sec headers <url>"
                    else NetDiagnostics.auditHttpHeaders(rest[0])
                }
                "probe" -> {
                    if (rest.isEmpty()) "usage: sec probe <authorized-host> [common|22,80,443|80-90]"
                    else NetProbeEngine.probeHost(rest[0], rest.getOrNull(1) ?: "common")
                }
                "audit" -> {
                    if (rest.isEmpty()) "usage: sec audit <authorized-url-or-host>"
                    else VulnAuditEngine.auditRemote(rest[0])
                }
                "tls" -> {
                    val host = rest.getOrNull(0) ?: return "usage: sec tls <host> [port]"
                    val port = rest.getOrNull(1)?.toIntOrNull() ?: 443
                    NetDiagnostics.inspectTlsCert(host, port)
                }
                "ref" -> SecurityReference.lookup(rest.firstOrNull().orEmpty())
                else -> "Unknown sec subcommand '$sub'.\n${help()}"
            }
        } catch (e: Exception) {
            "sec $sub error: ${e.message}"
        }
    }

    private fun help(): String = buildString {
        appendLine("AnishOS SecOps Toolkit (Authorized / Defensive):")
        appendLine("  sec probe <host> [common|22,80,443|80-90]  (max 64 ports)")
        appendLine("  sec audit <url|host>  (headers, redirect, cookies, TLS)")
        appendLine("  sec hash <sha256|sha512|sha1|md5> <text>")
        appendLine("  sec hmac <key> <msg>  |  sec genpw [len] [--nosym]")
        appendLine("  sec b64|hex|url <enc|dec> <text>  |  sec rot13 <text>")
        appendLine("  sec jwt <token>  |  sec pw <text>  |  sec totp <base32>")
        appendLine("  sec cidr <ip/prefix>  |  sec port <num>")
        appendLine("  sec dns <host>  |  sec tcp <host> <port>")
        appendLine("  sec headers <url>  |  sec tls <host> [port]")
        append("  sec ref <${SecurityReference.TOPICS.joinToString("|")}>")
    }
}
