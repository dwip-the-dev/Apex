package com.apex.browser.apexInternal.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonToolsTest {

    @Test
    fun minifyPreservesCommaSpaceInsideStrings() {
        // Regression: the old minifier did a raw replace(", ", ",") on the
        // serialized text, corrupting string values such as "x, y".
        assertEquals("{\"a\":\"x, y\"}", JsonTools.minify("{\"a\": \"x, y\"}"))
        assertEquals(
            "{\"a\":\"x, y\",\"b\":[1,2]}",
            JsonTools.minify("{ \"a\" : \"x, y\" , \"b\" : [ 1 , 2 ] }")
        )
    }

    @Test
    fun formatPreservesCommaSpaceInsideStrings() {
        val formatted = JsonTools.format("{\"a\":\"x, y\"}")
        assertTrue(formatted.contains("\"a\": \"x, y\""))
    }

    @Test
    fun formatPrettyPrintsWithTwoSpaceIndent() {
        val expected = listOf(
            "{",
            "  \"a\": [",
            "    1,",
            "    2",
            "  ]",
            "}"
        ).joinToString("\n")
        assertEquals(expected, JsonTools.format("{\"a\":[1,2]}"))
    }

    @Test
    fun topLevelScalarsFormatAndMinify() {
        assertEquals("[1,2]", JsonTools.minify("[1, 2]"))
        assertEquals("\"hi\"", JsonTools.format("  \"hi\"  "))
        assertEquals("\"hi\"", JsonTools.minify("\"hi\""))
        assertEquals("42", JsonTools.format("42"))
        assertEquals("42", JsonTools.minify(" 42 "))
        assertEquals("true", JsonTools.format("true"))
        assertEquals("false", JsonTools.minify("false"))
        assertEquals("null", JsonTools.format("null"))
        assertEquals("null", JsonTools.minify("null"))
        assertEquals("3.5", JsonTools.minify("3.5"))
    }

    @Test
    fun topLevelArrayPrettyPrints() {
        val formatted = JsonTools.format("[1,2]")
        assertEquals("[\n  1,\n  2\n]", formatted)
    }

    @Test
    fun emptyContainersStayCompact() {
        assertEquals("{}", JsonTools.format("{}"))
        assertEquals("[]", JsonTools.format("[]"))
        assertEquals("{}", JsonTools.minify("{ }"))
        assertEquals("[]", JsonTools.minify("[ ]"))
    }

    @Test
    fun nestedNullsAndEscapesRoundTrip() {
        assertEquals(
            "{\"a\":null,\"b\":\"x \\\"y\\\"\"}",
            JsonTools.minify("{\"a\": null, \"b\": \"x \\\"y\\\"\"}")
        )
        assertEquals(
            "[null,true]",
            JsonTools.minify("[null, true]")
        )
    }

    @Test
    fun invalidJsonIsRejected() {
        assertThrows(Exception::class.java) { JsonTools.format("") }
        assertThrows(Exception::class.java) { JsonTools.format("{") }
        assertThrows(Exception::class.java) { JsonTools.format("{\"a\":}") }
        assertThrows(Exception::class.java) { JsonTools.minify("[1,2") }
        assertThrows(Exception::class.java) { JsonTools.format("not json") }
        assertThrows(Exception::class.java) { JsonTools.format("{\"a\":1} trailing") }
        assertThrows(Exception::class.java) { JsonTools.minify("[1,2] [3]") }
    }

    @Test
    fun formatThenMinifyRoundTrips() {
        val source = "{\"b\":1,\"a\":[true,null,\"x, y\"]}"
        val pretty = JsonTools.format(source)
        assertEquals(JsonTools.minify(source), JsonTools.minify(pretty))
        // Key order is platform-dependent (JVM org.json uses a HashMap,
        // Android preserves insertion order) — only require both keys.
        assertTrue(pretty.contains("\"b\""))
        assertTrue(pretty.contains("\"a\""))
    }
}
