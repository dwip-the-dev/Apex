package com.apex.browser.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CleanLinkTest {

    @Test
    fun stripsUtmAndClickIdsKeepsContentParams() {
        assertEquals(
            "https://example.com/page?id=42&q=hello",
            CleanLink.clean("https://example.com/page?utm_source=x&id=42&fbclid=abc&q=hello&gclid=xyz")
        )
    }

    @Test
    fun dropsEmptyQueryAndPreservesFragment() {
        assertEquals(
            "https://example.com/page#section",
            CleanLink.clean("https://example.com/page?utm_medium=m#section")
        )
        assertEquals(
            "https://example.com/page?id=1#frag",
            CleanLink.clean("https://example.com/page?id=1&utm_campaign=c#frag")
        )
    }

    @Test
    fun leavesCleanUrlsUntouched() {
        assertEquals(
            "https://example.com/a/b?x=1&y=2",
            CleanLink.clean("https://example.com/a/b?x=1&y=2")
        )
        assertEquals("https://example.com/noquery", CleanLink.clean("https://example.com/noquery"))
        assertEquals("apex://tools", CleanLink.clean("apex://tools"))
    }

    @Test
    fun stripsCaseInsensitivelyAndValuelessParams() {
        assertEquals(
            "https://e.com/?keep=1",
            CleanLink.clean("https://e.com/?UTM_SOURCE=x&keep=1&mc_cid")
        )
    }
}
