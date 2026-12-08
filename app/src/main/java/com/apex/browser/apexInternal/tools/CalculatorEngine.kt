package com.apex.browser.apexInternal.tools

/** Small arithmetic evaluator for the calculator tool (no scripting deps). */
object CalculatorEngine {
    fun evaluate(expression: String): Double {
        val parser = Parser(expression.replace("×", "*").replace("÷", "/").replace(",", "."))
        val result = parser.parseExpression()
        parser.expectEnd()
        if (result.isNaN() || result.isInfinite()) throw IllegalArgumentException("Invalid result")
        return result
    }

    private class Parser(private val text: String) {
        private var index = 0

        fun expectEnd() {
            skipSpaces()
            if (index < text.length) throw IllegalArgumentException("Unexpected character")
        }

        fun parseExpression(): Double {
            var value = parseTerm()
            while (true) {
                skipSpaces()
                value = when (peek()) {
                    '+' -> { index++; value + parseTerm() }
                    '-' -> { index++; value - parseTerm() }
                    else -> return value
                }
            }
        }

        private fun parseTerm(): Double {
            var value = parseFactor()
            while (true) {
                skipSpaces()
                value = when (peek()) {
                    '*' -> { index++; value * parseFactor() }
                    '/' -> {
                        index++
                        val divisor = parseFactor()
                        if (divisor == 0.0) throw IllegalArgumentException("Division by zero")
                        value / divisor
                    }
                    '%' -> { index++; value % parseFactor() }
                    else -> return value
                }
            }
        }

        private fun parseFactor(): Double {
            skipSpaces()
            return when (peek()) {
                '-' -> { index++; -parseFactor() }
                '+' -> { index++; parseFactor() }
                '(' -> {
                    index++
                    val value = parseExpression()
                    skipSpaces()
                    if (peek() != ')') throw IllegalArgumentException("Missing )")
                    index++
                    value
                }
                else -> parseNumber()
            }
        }

        private fun parseNumber(): Double {
            skipSpaces()
            val start = index
            var seenDot = false
            while (index < text.length) {
                val c = text[index]
                if (c.isDigit()) {
                    index++
                } else if (c == '.' && !seenDot) {
                    seenDot = true
                    index++
                } else break
            }
            if (start == index) throw IllegalArgumentException("Expected a number")
            return text.substring(start, index).toDoubleOrNull()
                ?: throw IllegalArgumentException("Invalid number")
        }

        private fun peek(): Char? = text.getOrNull(index)
        private fun skipSpaces() {
            while (index < text.length && text[index].isWhitespace()) index++
        }
    }
}

