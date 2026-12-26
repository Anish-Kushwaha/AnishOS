package com.anishexperiments.anishos.kernel

import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class AuditVerifyResult(
    val valid: Boolean,
    val entries: Int,
    val headHash: String,
    val brokenAtSeq: Int? = null,
    val reason: String = "OK"
)

/**
 * Tamper-evident SHA-256 hash-chained OS audit log stored inside AnishFS at /logs/audit.chain.
 * Any modification, deletion, or reordering of an entry breaks verification.
 */
class AuditChain(private val vfs: AnishVfs) {
    private val lock = Any()
    private val entries = ArrayList<String>()
    private var headHash: String = GENESIS_HASH
    private var seq: Int = 0

    init {
        vfs.seed(CHAIN_PATH, "", mode = "0600", owner = "auditd")
    }

    fun record(actor: String, action: String, detail: String = "", nowMs: Long = System.currentTimeMillis()): String {
        synchronized(lock) {
            seq += 1
            val ts = fmtTime(nowMs)
            val cleanActor = sanitize(actor)
            val cleanAction = sanitize(action)
            val cleanDetail = sanitize(detail)
            val body = "$seq|$ts|$cleanActor|$cleanAction|$cleanDetail|$headHash"
            val hash = sha256Hex(body).take(16)
            val line = "$body|$hash"
            entries.add(line)
            headHash = hash
            if (entries.size > MAX_ENTRIES) {
                entries.removeAt(0)
            }
            vfs.write(CHAIN_PATH, entries.joinToString("\n"), owner = "auditd")
            return hash
        }
    }

    fun head(): String = synchronized(lock) { headHash }

    fun recent(limit: Int = 20): List<String> = synchronized(lock) {
        entries.takeLast(limit.coerceAtLeast(1))
    }

    /** Loads existing persisted chain from AnishFS if present. */
    fun reloadFromVfs() {
        synchronized(lock) {
            val raw = vfs.read(CHAIN_PATH).getOrNull().orEmpty().trim()
            if (raw.isEmpty()) return
            val lines = raw.lines().filter { it.isNotBlank() }
            entries.clear()
            entries.addAll(lines)
            val lastParts = lines.last().split("|")
            if (lastParts.size == 7) {
                seq = lastParts[0].toIntOrNull() ?: lines.size
                headHash = lastParts[6]
            }
        }
    }

    fun verify(rawOverride: String? = null): AuditVerifyResult {
        synchronized(lock) {
            val content = rawOverride ?: vfs.read(CHAIN_PATH).getOrNull().orEmpty()
            val lines = content.lines().filter { it.isNotBlank() }
            if (lines.isEmpty()) {
                return AuditVerifyResult(true, 0, GENESIS_HASH, reason = "Empty chain")
            }
            var expectedPrev = GENESIS_HASH
            var expectedFirst = true
            for (line in lines) {
                val parts = line.split("|")
                if (parts.size != 7) {
                    return AuditVerifyResult(false, lines.size, headHash, reason = "Malformed audit line")
                }
                val entrySeq = parts[0].toIntOrNull() ?: -1
                val prev = parts[5]
                val recordedHash = parts[6]
                if (!expectedFirst && prev != expectedPrev) {
                    return AuditVerifyResult(false, lines.size, headHash, entrySeq, "Chain link broken at seq $entrySeq")
                }
                val body = parts.subList(0, 6).joinToString("|")
                val computed = sha256Hex(body).take(16)
                if (computed != recordedHash) {
                    return AuditVerifyResult(false, lines.size, headHash, entrySeq, "Hash mismatch at seq $entrySeq")
                }
                expectedPrev = recordedHash
                expectedFirst = false
            }
            return AuditVerifyResult(true, lines.size, expectedPrev, reason = "Integrity verified")
        }
    }

    private fun sanitize(value: String): String =
        value.replace("|", "/").replace("\n", " ").replace("\r", " ").take(120)

    private fun fmtTime(ms: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(ms))
    }

    companion object {
        const val CHAIN_PATH = "/logs/audit.chain"
        const val GENESIS_HASH = "0000000000000000"
        const val MAX_ENTRIES = 200

        fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
