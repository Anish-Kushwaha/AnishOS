package com.anishexperiments.anishos.kernel

import kotlin.math.pow

/**
 * Safe recursive-descent math evaluator for the native AnishOS Calc (`bc`) app.
 * Supports +, -, *, /, %, ^, parentheses, decimals, and 0x / 0b literals.
 */
object CalcEngine {
    fun evaluate(expression: String): Result<Double> = runCatching {
        val parser = Parser(expression.replace(" ", ""))
        val v = parser.parseExpression()
        if (!parser.isEnd()) throw IllegalArgumentException("Unexpected char: '${parser.peek()}'")
        v
    }

    fun formatProgrammer(value: Double): String {
        val clean = if (value % 1.0 == 0.0) value.toLong().toString() else "%.6f".format(value).trimEnd('0').trimEnd('.')
        val longVal = value.toLong()
        return buildString {
            appendLine("DEC : $clean")
            appendLine("HEX : 0x${java.lang.Long.toHexString(longVal).uppercase()}")
            append("BIN : 0b${java.lang.Long.toBinaryString(longVal)}")
        }
    }

    private class Parser(private val s: String) {
        private var pos = 0
        fun isEnd() = pos >= s.length
        fun peek(): Char = if (isEnd()) '\u0000' else s[pos]
        private fun next(): Char = s[pos++]

        fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    match('+') -> x + parseTerm()
                    match('-') -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                x = when {
                    match('*') -> x * parseFactor()
                    match('/') -> {
                        val d = parseFactor()
                        if (d == 0.0) throw ArithmeticException("Division by zero")
                        x / d
                    }
                    match('%') -> x % parseFactor()
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            if (match('+')) return parseFactor()
            if (match('-')) return -parseFactor()
            var x = when {
                match('(') -> {
                    val inner = parseExpression()
                    if (!match(')')) throw IllegalArgumentException("Missing closing ')'")
                    inner
                }
                else -> parseNumber()
            }
            if (match('^')) x = x.pow(parseFactor())
            return x
        }

        private fun parseNumber(): Double {
            if (s.startsWith("0x", pos, ignoreCase = true)) {
                pos += 2
                val start = pos
                while (!isEnd() && (peek().isDigit() || peek().lowercaseChar() in 'a'..'f')) pos++
                return s.substring(start, pos).toLong(16).toDouble()
            }
            if (s.startsWith("0b", pos, ignoreCase = true)) {
                pos += 2
                val start = pos
                while (!isEnd() && (peek() == '0' || peek() == '1')) pos++
                return s.substring(start, pos).toLong(2).toDouble()
            }
            val start = pos
            while (!isEnd() && (peek().isDigit() || peek() == '.')) pos++
            if (start == pos) throw IllegalArgumentException("Expected number at position $pos")
            return s.substring(start, pos).toDouble()
        }

        private fun match(c: Char): Boolean {
            if (!isEnd() && s[pos] == c) {
                pos++
                return true
            }
            return false
        }
    }
}
