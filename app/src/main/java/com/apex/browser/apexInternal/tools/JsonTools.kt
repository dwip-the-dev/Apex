package com.apex.browser.apexInternal.tools

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Pure JSON parsing / pretty-printing / minifying for the JSON tool.
 *
 * Parsing uses [JSONTokener.nextValue], so any top-level JSON value is
 * accepted (object, array, string, number, boolean, null), not just
 * objects/arrays. Trailing non-whitespace content after the value is
 * rejected.
 *
 * Formatting and minifying walk the parsed value tree and write it back
 * out. Minifying therefore never touches the inside of string literals:
 * a comma followed by a space inside a string (e.g. "x, y") is preserved,
 * unlike a naive `replace(", ", ",")` on the raw text. Key order is the
 * order org.json kept for the parsed object (insertion order on Android).
 */
object JsonTools {

    /** Parses [text] as a single JSON value. Throws [JSONException] on invalid input. */
    fun parse(text: String): Any? {
        val tokener = JSONTokener(text)
        val value = tokener.nextValue()
        // org.json's tokener is lenient: a bare word ("not json") parses
        // as a String. Strict JSON requires quoted strings — reject any
        // String the source didn't open with a double quote.
        if (value is String && !text.trimStart().startsWith("\"")) {
            throw JSONException("Unquoted string literal is not valid JSON")
        }
        ensureNoTrailingContent(tokener)
        // Normalize the top-level null sentinel to a plain Kotlin null;
        // nested nulls inside containers still arrive as JSONObject.NULL
        // and are handled by the writers below.
        return if (value === JSONObject.NULL) null else value
    }

    /** Pretty-prints [text] with a 2-space indent. Throws [JSONException] on invalid input. */
    fun format(text: String): String {
        val out = StringBuilder()
        writePretty(parse(text), 0, out)
        return out.toString()
    }

    /** Minifies [text] by parsing it and writing the value back compactly. String contents are untouched. */
    fun minify(text: String): String {
        val out = StringBuilder()
        writeCompact(parse(text), out)
        return out.toString()
    }

    private fun ensureNoTrailingContent(tokener: JSONTokener) {
        // Walk any remaining characters: whitespace is fine, anything
        // else means the input held more than one JSON value. End-of-input
        // conventions differ by platform (Android throws from next(),
        // the JVM build returns '\u0000'); tokener.more() bounds the loop
        // either way, and more() exists in both implementations.
        // Do not use more() here: on Android's org.json more() itself
        // advances the tokener (and it is not consistent across builds).
        // Consume one character at a time until end-of-input.
        while (true) {
            val c = try {
                tokener.next()
            } catch (e: JSONException) {
                return
            }
            if (c == '\u0000') return
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t') continue
            throw JSONException("Trailing content after JSON value at character '$c'")
        }
    }

    private fun isNullValue(value: Any?): Boolean =
        value == null || value === JSONObject.NULL

    private fun writeScalar(value: Any, out: StringBuilder) {
        when (value) {
            is String -> out.append(JSONObject.quote(value))
            is Number, is Boolean -> out.append(value.toString())
            else -> out.append(JSONObject.quote(value.toString()))
        }
    }

    private fun writeCompact(value: Any?, out: StringBuilder) {
        when {
            isNullValue(value) -> out.append("null")
            value is JSONObject -> {
                out.append('{')
                var first = true
                val keys = value.keys()
                while (keys.hasNext()) {
                    if (!first) out.append(',')
                    first = false
                    val key = keys.next()
                    out.append(JSONObject.quote(key)).append(':')
                    writeCompact(value.get(key), out)
                }
                out.append('}')
            }
            value is JSONArray -> {
                out.append('[')
                for (i in 0 until value.length()) {
                    if (i > 0) out.append(',')
                    writeCompact(value.get(i), out)
                }
                out.append(']')
            }
            else -> writeScalar(value as Any, out)
        }
    }

    private fun writePretty(value: Any?, indent: Int, out: StringBuilder) {
        val pad = "  ".repeat(indent)
        val childPad = "  ".repeat(indent + 1)
        when {
            isNullValue(value) -> out.append("null")
            value is JSONObject -> {
                if (value.length() == 0) {
                    out.append("{}")
                } else {
                    out.append("{\n")
                    var first = true
                    val keys = value.keys()
                    while (keys.hasNext()) {
                        if (!first) out.append(",\n")
                        first = false
                        val key = keys.next()
                        out.append(childPad)
                            .append(JSONObject.quote(key))
                            .append(": ")
                        writePretty(value.get(key), indent + 1, out)
                    }
                    out.append('\n').append(pad).append('}')
                }
            }
            value is JSONArray -> {
                if (value.length() == 0) {
                    out.append("[]")
                } else {
                    out.append("[\n")
                    for (i in 0 until value.length()) {
                        if (i > 0) out.append(",\n")
                        out.append(childPad)
                        writePretty(value.get(i), indent + 1, out)
                    }
                    out.append('\n').append(pad).append(']')
                }
            }
            else -> writeScalar(value as Any, out)
        }
    }
}
