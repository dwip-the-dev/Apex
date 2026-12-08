package com.apex.browser.apexInternal

import com.apex.browser.apexInternal.tools.CalculatorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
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
    fun apexRoutingCanonicalizesInternalUrls() {
        assertEquals("apex://home", canonicalApexUrl("apex://newtab"))
        assertEquals("apex://home", canonicalApexUrl("APEX://HOME/"))
        assertEquals("apex://tools", canonicalApexUrl("apex://tools"))
        assertEquals("apex://games", canonicalApexUrl(" apex://games "))
        assertEquals("apex://home", canonicalApexUrl("apex://unknown"))
        assertNull(canonicalApexUrl("https://example.com"))
        assertNull(canonicalApexUrl("example.com"))
    }

    @Test
    fun apexPageDetection() {
        assertEquals(ApexPage.HOME, apexPageFor("apex://home"))
        assertEquals(ApexPage.HOME, apexPageFor("apex://newtab"))
        assertEquals(ApexPage.TOOLS, apexPageFor("apex://tools"))
        assertEquals(ApexPage.GAMES, apexPageFor("apex://games"))
        assertEquals(ApexPage.NONE, apexPageFor("https://example.com"))
        assertEquals(ApexPage.NONE, apexPageFor(null))
        assertEquals(ApexPage.NONE, apexPageFor(""))
    }
}
