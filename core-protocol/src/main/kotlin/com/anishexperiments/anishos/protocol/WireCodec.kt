package com.anishexperiments.anishos.protocol

/**
 * Deterministic, zero-dependency key/value wire codec safe for Wear OS Data Layer
 * payloads and JVM unit tests. Escapes backslashes, newlines, carriage returns,
 * and equals signs so arbitrary shell output, notes, and scripts round-trip cleanly.
 */
object WireCodec {
    fun encode(fields: Map<String, String>): String {
        val sb = StringBuilder()
        fields.forEach { (k, v) ->
            sb.append(escape(k)).append('=').append(escape(v)).append('\n')
        }
        return sb.toString()
    }

    fun decode(payload: String): Map<String, String> {
        if (payload.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        var i = 0
        val len = payload.length
        while (i < len) {
            val keyBuf = StringBuilder()
            var foundEq = false
            while (i < len) {
                val ch = payload[i++]
                if (ch == '\\' && i < len) {
                    keyBuf.append(unescapeChar(payload[i++]))
                } else if (ch == '=') {
                    foundEq = true
                    break
                } else if (ch == '\n') {
                    break
                } else {
                    keyBuf.append(ch)
                }
            }
            if (!foundEq) continue
            val valBuf = StringBuilder()
            while (i < len) {
                val ch = payload[i++]
                if (ch == '\\' && i < len) {
                    valBuf.append(unescapeChar(payload[i++]))
                } else if (ch == '\n') {
                    break
                } else {
                    valBuf.append(ch)
                }
            }
            out[keyBuf.toString()] = valBuf.toString()
        }
        return out
    }

    fun encodeList(items: List<String>): String =
        items.joinToString("\u001F") { escapePipe(it) }

    fun decodeList(raw: String): List<String> {
        if (raw.isEmpty()) return emptyList()
        val result = ArrayList<String>()
        val buf = StringBuilder()
        var i = 0
        while (i < raw.length) {
            val ch = raw[i++]
            if (ch == '\\' && i < raw.length) {
                buf.append(raw[i++])
            } else if (ch == '\u001F') {
                result.add(buf.toString())
                buf.clear()
            } else {
                buf.append(ch)
            }
        }
        result.add(buf.toString())
        return result
    }

    private fun escape(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (ch in s) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '=' -> sb.append("\\=")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun unescapeChar(ch: Char): Char = when (ch) {
        'n' -> '\n'
        'r' -> '\r'
        '=' -> '='
        '\\' -> '\\'
        else -> ch
    }

    private fun escapePipe(s: String): String =
        s.replace("\\", "\\\\").replace("\u001F", "\\\u001F")
}
