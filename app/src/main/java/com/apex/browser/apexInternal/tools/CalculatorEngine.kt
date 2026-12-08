package com.apex.browser.apexInternal.tools

/** Small arithmetic evaluator for the calculator tool (no scripting deps). */
object CalculatorEngine {

    /** Maximum accepted expression length; longer input is rejected cleanly. */
    const val MAX_INPUT_LENGTH = 512

    /** Maximum recursion depth for nested parentheses / unary operators. */
    const val MAX_DEPTH = 64

    fun evaluate(expression: String): Double {
        if (expression.isBlank()) throw IllegalArgumentException("Empty expression")
        if (expression.length > MAX_INPUT_LENGTH) {
            throw IllegalArgumentException("Expression too long")
        }
        val parser = Parser(expression.replace("×", "*").replace("÷", "/").replace(",", "."))
        val result = parser.parseExpression()
        parser.expectEnd()
        if (result.isNaN() || result.isInfinite()) throw IllegalArgumentException("Invalid result")
        return result
    }

    private class Parser(private val text: String) {
        private var index = 0
        private var depth = 0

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
                    '%' -> {
                        index++
                        val divisor = parseFactor()
                        if (divisor == 0.0) throw IllegalArgumentException("Division by zero")
                        value % divisor
                    }
                    else -> return value
                }
            }
        }

        private fun parseFactor(): Double {
            skipSpaces()
            return when (peek()) {
                '-' -> {
                    index++
                    enterNested()
                    try {
                        -parseFactor()
                    } finally {
                        depth--
                    }
                }
                '+' -> {
                    index++
                    enterNested()
                    try {
                        parseFactor()
                    } finally {
                        depth--
                    }
                }
                '(' -> {
                    enterNested()
                    try {
                        index++
                        val value = parseExpression()
                        skipSpaces()
                        if (peek() != ')') throw IllegalArgumentException("Missing )")
                        index++
                        value
                    } finally {
                        depth--
                    }
                }
                else -> parseNumber()
            }
        }

        /**
         * Enters one recursion level for a nested factor, rejecting input
         * nested beyond [MAX_DEPTH] with a clean error instead of
         * overflowing the stack on inputs like "((((...))))" or a long
         * run of unary minuses. Callers decrement [depth] in a finally.
         */
        private fun enterNested() {
            if (depth >= MAX_DEPTH) {
                throw IllegalArgumentException("Expression too deeply nested")
            }
            depth++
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
