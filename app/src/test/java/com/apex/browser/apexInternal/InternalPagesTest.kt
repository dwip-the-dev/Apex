package com.apex.browser.apexInternal

import com.apex.browser.apexInternal.tools.CalculatorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class InternalPagesTest {

    @Test
    fun calculatorEvaluatesArithmetic() {
        assertEquals(14.0, CalculatorEngine.evaluate("2+3*4"), 1e-9)
        assertEquals(20.0, CalculatorEngine.evaluate("(2+3)*4"), 1e-9)
        assertEquals(2.5, CalculatorEngine.evaluate("10/4"), 1e-9)
        assertEquals(-3.0, CalculatorEngine.evaluate("-(1+2)"), 1e-9)
        assertEquals(1.0, CalculatorEngine.evaluate("10%3"), 1e-9)
        assertEquals(0.5, CalculatorEngine.evaluate(".5"), 1e-9)
    }

    @Test
    fun calculatorRejectsInvalidInput() {
        assertThrows(IllegalArgumentException::class.java) {
            CalculatorEngine.evaluate("2+")
        }
        assertThrows(IllegalArgumentException::class.java) {
            CalculatorEngine.evaluate("1/0")
        }
        assertThrows(IllegalArgumentException::class.java) {
            CalculatorEngine.evaluate("(2+3")
        }
        assertThrows(IllegalArgumentException::class.java) {
            CalculatorEngine.evaluate("abc")
        }
    }

    @Test
    fun calculatorRejectsModuloByZeroLikeDivisionByZero() {
        val division = assertThrows(IllegalArgumentException::class.java) {
            CalculatorEngine.evaluate("1/0")
        }
        val modulo = assertThrows(IllegalArgumentException::class.java) {
            CalculatorEngine.evaluate("5%0")
        }
        assertEquals("Division by zero", division.message)
        assertEquals("Division by zero", modulo.message)
    }

    @Test
    fun calculatorRejectsDeepNestingWithoutStackOverflow() {
        val deepParens = "(".repeat(200) + "1" + ")".repeat(200)
        assertThrows(IllegalArgumentException::class.java) {
            CalculatorEngine.evaluate(deepParens)
        }
        val deepUnary = "-".repeat(200) + "1"
        assertThrows(IllegalArgumentException::class.java) {
            CalculatorEngine.evaluate(deepUnary)
        }
        // Nesting within the cap still evaluates normally.
        assertEquals(1.0, CalculatorEngine.evaluate("((((1))))"), 1e-9)
        assertEquals(1.0, CalculatorEngine.evaluate("--1"), 1e-9)
    }

    @Test
    fun calculatorRejectsEmptyAndMalformedNumbers() {
        assertThrows(IllegalArgumentException::class.java) {
            CalculatorEngine.evaluate("")
        }
        assertThrows(IllegalArgumentException::class.java) {
            CalculatorEngine.evaluate("   ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            CalculatorEngine.evaluate(".")
        }
        assertThrows(IllegalArgumentException::class.java) {
            CalculatorEngine.evaluate("1..2")
        }
    }

    @Test
    fun calculatorHandlesLargeMultiplication() {
        val result = CalculatorEngine.evaluate("999999999*999999999")
        assertTrue(result.isFinite())
        // 999999999^2 = 999999998000000001 exactly; doubles near 1e18
        // cannot represent every integer, so allow a small tolerance.
        assertEquals(999999998000000001.0, result, 1024.0)
    }

    @Test
    fun calculatorRejectsOverlongInput() {
        val tooLong = "1".repeat(CalculatorEngine.MAX_INPUT_LENGTH + 1)
        assertThrows(IllegalArgumentException::class.java) {
            CalculatorEngine.evaluate(tooLong)
        }
    }

    @Test
    fun apexRoutingCanonicalizesInternalUrls() {
        assertEquals("apex://home", canonicalApexUrl("apex://newtab"))
        assertEquals("apex://home", canonicalApexUrl("APEX://HOME/"))
        assertEquals("apex://tools", canonicalApexUrl("apex://tools"))
        assertEquals("apex://games", canonicalApexUrl(" apex://games "))
        assertEquals("apex://docs", canonicalApexUrl("apex://docs"))
        assertEquals("apex://changelog", canonicalApexUrl("apex://changelog"))
        assertNull(canonicalApexUrl("apex://unknown"))
        assertNull(canonicalApexUrl("https://example.com"))
        assertNull(canonicalApexUrl("example.com"))
    }

    @Test
    fun apexPageDetection() {
        assertEquals(ApexPage.HOME, apexPageFor("apex://home"))
        assertEquals(ApexPage.HOME, apexPageFor("apex://newtab"))
        assertEquals(ApexPage.TOOLS, apexPageFor("apex://tools"))
        assertEquals(ApexPage.GAMES, apexPageFor("apex://games"))
        assertEquals(ApexPage.DOCS, apexPageFor("apex://docs"))
        assertEquals(ApexPage.CHANGELOG, apexPageFor("apex://changelog"))
        assertEquals(ApexPage.NONE, apexPageFor("https://example.com"))
        assertEquals(ApexPage.NONE, apexPageFor(null))
        assertEquals(ApexPage.NONE, apexPageFor(""))
    }
}
