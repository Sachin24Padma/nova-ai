package com.nova.ai.util

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Offline expression evaluator: + - * / % ^, parentheses, unary minus, constants
 * (pi, e) and functions sqrt, abs, sin, cos, tan (degrees), log (base 10), ln.
 */
object Calculator {

    class CalcException(message: String) : Exception(message)

    fun evaluate(expression: String): Double {
        val parser = Parser(
            expression.replace("×", "*").replace("÷", "/").replace("−", "-").replace(",", "").lowercase(),
        )
        val value = parser.parseExpression()
        parser.skipSpaces()
        if (parser.pos < parser.text.length) throw CalcException("Unexpected '${parser.text[parser.pos]}' at position ${parser.pos + 1}")
        if (value.isNaN() || value.isInfinite()) throw CalcException("Result is undefined (division by zero or invalid input)")
        return value
    }

    fun format(value: Double): String =
        if (value == Math.rint(value) && abs(value) < 1e15) value.toLong().toString()
        else String.format(java.util.Locale.US, "%.10f", value).trimEnd('0').trimEnd('.')

    private class Parser(val text: String) {
        var pos = 0

        fun skipSpaces() {
            while (pos < text.length && text[pos].isWhitespace()) pos++
        }

        private fun eat(ch: Char): Boolean {
            skipSpaces()
            if (pos < text.length && text[pos] == ch) {
                pos++
                return true
            }
            return false
        }

        fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    eat('+') -> x + parseTerm()
                    eat('-') -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                x = when {
                    eat('*') -> x * parseFactor()
                    eat('/') -> {
                        val d = parseFactor()
                        if (d == 0.0) throw CalcException("Division by zero")
                        x / d
                    }
                    eat('%') -> x % parseFactor()
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            if (eat('+')) return parseFactor()
            if (eat('-')) return -parseFactor()
            var x = parsePrimary()
            if (eat('^')) x = x.pow(parseFactor())
            return x
        }

        private fun parsePrimary(): Double {
            skipSpaces()
            if (eat('(')) {
                val x = parseExpression()
                if (!eat(')')) throw CalcException("Missing ')'")
                return x
            }
            val start = pos
            if (pos < text.length && (text[pos].isDigit() || text[pos] == '.')) {
                while (pos < text.length && (text[pos].isDigit() || text[pos] == '.')) pos++
                if (pos < text.length && text[pos] == 'e' && pos + 1 < text.length && (text[pos + 1].isDigit() || text[pos + 1] == '-' || text[pos + 1] == '+')) {
                    pos += 2
                    while (pos < text.length && text[pos].isDigit()) pos++
                }
                return text.substring(start, pos).toDoubleOrNull() ?: throw CalcException("Bad number '${text.substring(start, pos)}'")
            }
            if (pos < text.length && text[pos].isLetter()) {
                while (pos < text.length && text[pos].isLetter()) pos++
                val name = text.substring(start, pos)
                return when (name) {
                    "pi" -> Math.PI
                    "e" -> Math.E
                    else -> {
                        val arg = parseFactor()
                        when (name) {
                            "sqrt" -> if (arg < 0) throw CalcException("sqrt of a negative number") else sqrt(arg)
                            "abs" -> abs(arg)
                            "sin" -> sin(Math.toRadians(arg))
                            "cos" -> cos(Math.toRadians(arg))
                            "tan" -> tan(Math.toRadians(arg))
                            "log" -> log10(arg)
                            "ln" -> ln(arg)
                            else -> throw CalcException("Unknown function '$name'")
                        }
                    }
                }
            }
            if (pos >= text.length) throw CalcException("Expression ended unexpectedly")
            throw CalcException("Unexpected '${text[pos]}' at position ${pos + 1}")
        }
    }
}
