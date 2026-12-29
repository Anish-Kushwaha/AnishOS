package com.anishexperiments.anishos.secops

import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.log2

/**
 * Offline cryptographic & encoding toolkit for AnishOS Watch and Mother Phone.
 * Zero network access required — runs instantly on the wrist during research and triage.
 */
object CryptoToolkit {
    private val rng = SecureRandom()

    fun generatePassword(length: Int = 20, symbols: Boolean = true): String {
        val len = length.coerceIn(8, 128)
        val upper = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val lower = "abcdefghijklmnopqrstuvwxyz"
        val digits = "0123456789"
        val syms = "!@#$%^&*-_=+?"
        val pool = upper + lower + digits + if (symbols) syms else ""
        val chars = ArrayList<Char>(len)
        chars.add(upper[rng.nextInt(upper.length)])
        chars.add(lower[rng.nextInt(lower.length)])
        chars.add(digits[rng.nextInt(digits.length)])
        if (symbols) chars.add(syms[rng.nextInt(syms.length)])
        while (chars.size < len) chars.add(pool[rng.nextInt(pool.length)])
        // Fisher-Yates shuffle with CSPRNG
        for (i in chars.lastIndex downTo 1) {
            val j = rng.nextInt(i + 1)
            val tmp = chars[i]; chars[i] = chars[j]; chars[j] = tmp
        }
        return chars.joinToString("")
    }

    fun hmacSha256(key: String, message: String): String {
        require(key.isNotEmpty()) { "HMAC key cannot be empty" }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(message.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    fun rot13(input: String): String = buildString(input.length) {
        for (ch in input) {
            append(
                when (ch) {
                    in 'a'..'z' -> 'a' + ((ch - 'a' + 13) % 26)
                    in 'A'..'Z' -> 'A' + ((ch - 'A' + 13) % 26)
                    else -> ch
                }
            )
        }
    }

    fun hash(algo: String, input: String): String {
        val jca = when (algo.uppercase()) {
            "MD5" -> "MD5"
            "SHA1", "SHA-1" -> "SHA-1"
            "SHA256", "SHA-256" -> "SHA-256"
            "SHA512", "SHA-512" -> "SHA-512"
            else -> throw IllegalArgumentException("Unsupported hash: $algo (use sha256|sha512|sha1|md5)")
        }
        return MessageDigest.getInstance(jca)
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    fun b64Encode(input: String): String =
        Base64.getEncoder().encodeToString(input.toByteArray(Charsets.UTF_8))

    fun b64Decode(input: String): String =
        String(Base64.getDecoder().decode(input.trim()), Charsets.UTF_8)

    fun hexEncode(input: String): String =
        input.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format(it) }

    fun hexDecode(input: String): String {
        val clean = input.replace(Regex("\\s+"), "")
        require(clean.length % 2 == 0) { "Hex length must be even" }
        val bytes = ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return String(bytes, Charsets.UTF_8)
    }

    fun urlEncode(input: String): String = URLEncoder.encode(input, Charsets.UTF_8.name())
    fun urlDecode(input: String): String = URLDecoder.decode(input, Charsets.UTF_8.name())

    /** Offline JWT decoder and basic security risk inspection. */
    fun inspectJwt(token: String): String {
        val parts = token.trim().split(".")
        if (parts.size < 2) return "Invalid JWT: expected header.payload[.signature]"
        return try {
            val header = String(Base64.getUrlDecoder().decode(padBase64(parts[0])), Charsets.UTF_8)
            val payload = String(Base64.getUrlDecoder().decode(padBase64(parts[1])), Charsets.UTF_8)
            val warnings = ArrayList<String>()
            if (Regex("\"alg\"\\s*:\\s*\"none\"", RegexOption.IGNORE_CASE).containsMatchIn(header)) {
                warnings.add("CRITICAL: alg=none bypass risk!")
            }
            if (parts.size < 3 || parts[2].isBlank()) {
                warnings.add("WARN: Unsigned JWT (empty signature segment)")
            }
            val expMatch = Regex("\"exp\"\\s*:\\s*(\\d+)").find(payload)
            if (expMatch == null) {
                warnings.add("WARN: Missing exp claim (non-expiring token)")
            } else {
                val expSec = expMatch.groupValues[1].toLongOrNull() ?: 0L
                val nowSec = System.currentTimeMillis() / 1000L
                if (expSec < nowSec) warnings.add("INFO: Token expired ${(nowSec - expSec) / 60}m ago")
            }
            buildString {
                appendLine("HEADER : $header")
                appendLine("PAYLOAD: $payload")
                appendLine("SIG    : ${if (parts.size >= 3 && parts[2].isNotBlank()) "present (${parts[2].length} chars)" else "MISSING"}")
                if (warnings.isEmpty()) append("CHECKS : No obvious structural issues")
                else append("CHECKS :\n - " + warnings.joinToString("\n - "))
            }
        } catch (e: Exception) {
            "JWT decode failed: ${e.message}"
        }
    }

    /** Estimates Shannon entropy and approximate character-space password strength. */
    fun estimateEntropy(secret: String): String {
        if (secret.isEmpty()) return "0.0 bits (EMPTY)"
        val freq = HashMap<Char, Int>()
        secret.forEach { freq[it] = (freq[it] ?: 0) + 1 }
        var shannonPerChar = 0.0
        val len = secret.length.toDouble()
        freq.values.forEach { c ->
            val p = c / len
            shannonPerChar -= p * log2(p)
        }
        val totalShannon = shannonPerChar * len
        var pool = 0
        if (secret.any { it.isLowerCase() }) pool += 26
        if (secret.any { it.isUpperCase() }) pool += 26
        if (secret.any { it.isDigit() }) pool += 10
        if (secret.any { !it.isLetterOrDigit() }) pool += 32
        val poolBits = if (pool > 0) len * log2(pool.toDouble()) else 0.0
        val rating = when {
            poolBits < 40 -> "WEAK"
            poolBits < 60 -> "FAIR"
            poolBits < 80 -> "STRONG"
            else -> "EXCELLENT"
        }
        return "Len=${secret.length} | Pool=${"%.1f".format(poolBits)} bits | Shannon=${"%.1f".format(totalShannon)} bits | Rating=$rating"
    }

    /** RFC 6238 6-digit TOTP generator (HMAC-SHA1, 30s period) for hardware-style wrist 2FA. */
    fun generateTotp(base32Secret: String, epochSec: Long = System.currentTimeMillis() / 1000L, stepSec: Long = 30L): Pair<String, Int> {
        val key = base32Decode(base32Secret)
        val counter = epochSec / stepSec
        val msg = ByteBuffer.allocate(8).putLong(counter).array()
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(key, "HmacSHA1"))
        val digest = mac.doFinal(msg)
        val offset = digest[digest.size - 1].toInt() and 0x0F
        val binary = ((digest[offset].toInt() and 0x7F) shl 24) or
            ((digest[offset + 1].toInt() and 0xFF) shl 16) or
            ((digest[offset + 2].toInt() and 0xFF) shl 8) or
            (digest[offset + 3].toInt() and 0xFF)
        val code = (binary % 1_000_000).toString().padStart(6, '0')
        val remaining = (stepSec - (epochSec % stepSec)).toInt()
        return code to remaining
    }

    private fun padBase64(s: String): String {
        val rem = s.length % 4
        return if (rem == 0) s else s + "=".repeat(4 - rem)
    }

    private fun base32Decode(raw: String): ByteArray {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val clean = raw.uppercase().replace(Regex("[^A-Z2-7]"), "")
        require(clean.isNotEmpty()) { "Invalid Base32 secret" }
        var bits = 0
        var value = 0
        val out = ArrayList<Byte>()
        for (ch in clean) {
            val idx = alphabet.indexOf(ch)
            if (idx < 0) continue
            value = (value shl 5) or idx
            bits += 5
            if (bits >= 8) {
                out.add(((value shr (bits - 8)) and 0xFF).toByte())
                bits -= 8
            }
        }
        return out.toByteArray()
    }
}
