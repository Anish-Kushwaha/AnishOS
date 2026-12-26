package com.anishexperiments.anishos.secops

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit

data class PortProbeResult(
    val port: Int,
    val open: Boolean,
    val rttMs: Long,
    val service: String,
    val note: String
)

/**
 * Authorized, rate-friendly single-host TCP discovery engine (`NetProbe`).
 * Explicitly capped at 64 ports per invocation — designed for defensive service
 * verification and lab/authorized assessments without stealth or exploit behavior.
 */
object NetProbeEngine {
    const val MAX_PORTS = 64

    val DEFAULT_PORTS = listOf(21, 22, 25, 53, 80, 110, 143, 443, 445, 993, 3306, 3389, 5432, 6379, 8080, 8443)

    private val SERVICE_NAMES = mapOf(
        21 to "ftp", 22 to "ssh", 23 to "telnet", 25 to "smtp", 53 to "domain",
        80 to "http", 110 to "pop3", 143 to "imap", 443 to "https", 445 to "smb",
        993 to "imaps", 1433 to "ms-sql", 3306 to "mysql", 3389 to "rdp",
        5432 to "postgresql", 6379 to "redis", 8080 to "http-alt", 8443 to "https-alt",
        27017 to "mongodb"
    )

    fun parsePorts(spec: String): Result<List<Int>> {
        val trimmed = spec.trim()
        if (trimmed.isEmpty() || trimmed.equals("common", ignoreCase = true)) {
            return Result.success(DEFAULT_PORTS)
        }
        val out = LinkedHashSet<Int>()
        for (part in trimmed.split(",")) {
            val p = part.trim()
            if (p.isEmpty()) continue
            if (p.contains("-")) {
                val bounds = p.split("-")
                val start = bounds.getOrNull(0)?.toIntOrNull()
                val end = bounds.getOrNull(1)?.toIntOrNull()
                if (bounds.size != 2 || start == null || end == null || start !in 1..65535 || end !in 1..65535 || end < start) {
                    return Result.failure(IllegalArgumentException("Invalid port range: $p"))
                }
                for (port in start..end) {
                    out.add(port)
                    if (out.size > MAX_PORTS) {
                        return Result.failure(IllegalArgumentException("Port limit exceeded (max $MAX_PORTS ports per authorized probe)"))
                    }
                }
            } else {
                val port = p.toIntOrNull()
                if (port == null || port !in 1..65535) {
                    return Result.failure(IllegalArgumentException("Invalid port: $p"))
                }
                out.add(port)
                if (out.size > MAX_PORTS) {
                    return Result.failure(IllegalArgumentException("Port limit exceeded (max $MAX_PORTS ports per authorized probe)"))
                }
            }
        }
        return if (out.isEmpty()) Result.failure(IllegalArgumentException("No valid ports specified"))
        else Result.success(out.sorted())
    }

    fun probeHost(rawHost: String, portSpec: String = "common", timeoutMs: Int = 900): String {
        val host = rawHost.trim().removePrefix("https://").removePrefix("http://").substringBefore("/").substringBefore(":")
        if (host.isBlank()) return "Usage: enter an authorized hostname or IPv4 address."
        val ports = parsePorts(portSpec).getOrElse { return "NetProbe error: ${it.message}" }
        val resolved = try {
            InetAddress.getByName(host)
        } catch (e: Exception) {
            return "DNS resolve failed for '$host': ${e.message}"
        }
        val tStart = System.nanoTime()
        val results = ArrayList<PortProbeResult>()
        for (port in ports) {
            val t0 = System.nanoTime()
            var isOpen = false
            try {
                Socket().use { s -> s.connect(InetSocketAddress(resolved, port), timeoutMs) }
                isOpen = true
            } catch (_: Exception) {
                isOpen = false
            }
            val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
            results.add(
                PortProbeResult(
                    port = port,
                    open = isOpen,
                    rttMs = ms,
                    service = SERVICE_NAMES[port] ?: "unknown",
                    note = NetDiagnostics.portInfo(port)
                )
            )
        }
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - tStart)
        val openList = results.filter { it.open }
        return buildString {
            appendLine("NetProbe 2.0 (authorized TCP connect)")
            appendLine("Target : $host (${resolved.hostAddress})")
            appendLine("Scanned: ${ports.size} port(s) in ${elapsedMs}ms  |  Open: ${openList.size}")
            appendLine("----------------------------------------")
            if (openList.isEmpty()) {
                appendLine("No open ports found in selected set.")
            } else {
                appendLine("PORT/TCP  STATE  RTT    SERVICE")
                openList.forEach {
                    appendLine("${it.port.toString().padEnd(9)} open   ${(it.rttMs.toString() + "ms").padEnd(6)} ${it.service}")
                    appendLine("          -> ${it.note}")
                }
            }
            append("Closed/filtered: ${results.size - openList.size}")
        }
    }
}
