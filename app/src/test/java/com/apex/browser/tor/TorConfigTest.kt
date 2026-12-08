package com.apex.browser.tor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TorConfigTest {

    @Test
    fun builtInDaemonIsTheDefaultEngineSource() {
        assertEquals("builtin", com.apex.browser.data.AppSettings().torEngineSource)
    }

    @Test
    fun normalizesHostsAndStripsPortsAndSchemes() {
        assertEquals("127.0.0.1", TorConfig.normalizeHost(" 127.0.0.1 "))
        assertEquals("127.0.0.1", TorConfig.normalizeHost("127.0.0.1:9050"))
        assertEquals("localhost", TorConfig.normalizeHost("socks5://localhost:9050"))
        assertEquals("my.tor.host", TorConfig.normalizeHost("MY.TOR.HOST."))
        assertEquals("[::1]", TorConfig.normalizeHost("[::1]"))
    }

    @Test
    fun rejectsBadHostsAndPorts() {
        assertNull(TorConfig.normalizeHost(""))
        assertNull(TorConfig.normalizeHost("not a host"))
        assertNull(TorConfig.normalizeHost("bad host!"))
        assertEquals(9050, TorConfig.normalizePort(9050))
        assertNull(TorConfig.normalizePort(0))
        assertNull(TorConfig.normalizePort(65536))
        assertNull(TorConfig.normalizePort(-1))
        assertEquals(8118, TorConfig.normalizePort("8118"))
        assertNull(TorConfig.normalizePort("eighty"))
    }

    @Test
    fun detectsOnionUrlsLooselyForTheFailClosedGuard() {
        assertTrue(TorConfig.isOnionUrl("http://duckduckgogg42xjoc72x3sjasowoarfbgcmvfimaftt6twagswzczad.onion/path"))
        assertTrue(TorConfig.isOnionUrl("example.onion"))
        assertTrue(TorConfig.isOnionUrl("https://user:pw@abc.onion:8080/x?q=1"))
        assertTrue(TorConfig.isOnionUrl("ABC.ONION."))
        assertFalse(TorConfig.isOnionUrl("https://example.com/onion"))
        assertFalse(TorConfig.isOnionUrl("https://onion.example.com/"))
        assertFalse(TorConfig.isOnionUrl("notonion.com"))
    }

    @Test
    fun validatesOnionAddressShapes() {
        // 56-char v3 label (base32: a-z, 2-7).
        assertTrue(TorConfig.isValidOnionHost("a".repeat(56) + ".onion"))
        // 16-char v2 label.
        assertTrue(TorConfig.isValidOnionHost("abcdefgh23456723.onion"))
        assertFalse(TorConfig.isValidOnionHost("short.onion"))
        // '0', '1', '8', '9' are not in the onion base32 alphabet.
        assertFalse(TorConfig.isValidOnionHost("a".repeat(55) + "0.onion"))
        assertFalse(TorConfig.isValidOnionHost("example.com"))
    }

    @Test
    fun schemelessOnionInputGetsHttpScheme() {
        assertEquals("http://abc.onion/path", TorConfig.withOnionScheme("abc.onion/path"))
        assertEquals("https://abc.onion/", TorConfig.withOnionScheme("https://abc.onion/"))
        assertEquals("example.com", TorConfig.withOnionScheme("example.com"))
    }

    @Test
    fun hostOfHandlesUrlsUserinfoAndPorts() {
        assertEquals("example.com", TorConfig.hostOf("https://user@example.com:8443/a?b=c"))
        assertEquals("example.com", TorConfig.hostOf("example.com:8080/x"))
        assertEquals("abc.onion", TorConfig.hostOf("http://abc.onion"))
    }

    @Test
    fun geckoProxyPrefsSwitchBetweenTorAndDirect() {
        val tor = TorConfig.geckoProxyPrefs(true, "127.0.0.1", 9050)
        assertTrue(tor.contains("network.proxy.type: 1"))
        assertTrue(tor.contains("network.proxy.socks_port: 9050"))
        assertTrue(tor.contains("socks_remote_dns: true"))
        assertEquals("  network.proxy.type: 0\n", TorConfig.geckoProxyPrefs(false, "127.0.0.1", 9050))
    }

    @Test
    fun torAlwaysWinsOverDoh() {
        assertEquals(2, TorConfig.trrMode(dohEnabled = true, torEnabled = false))
        assertEquals(0, TorConfig.trrMode(dohEnabled = true, torEnabled = true))
        assertEquals(0, TorConfig.trrMode(dohEnabled = false, torEnabled = false))
    }

    @Test
    fun bridgeLinesAreValidatedAndNormalized() {
        val obfs4 = "obfs4 192.0.2.10:443 ABCDEF0123456789 cert=xyz iat-mode=0"
        val snowflake = "snowflake 192.0.2.20:443 fingerprint0123456789"
        assertTrue(TorConfig.isPlausibleBridgeLine(obfs4))
        assertTrue(TorConfig.isPlausibleBridgeLine(snowflake))
        assertFalse(TorConfig.isPlausibleBridgeLine("hello world"))
        assertFalse(TorConfig.isPlausibleBridgeLine("obfs4 noporthere abc"))
        assertFalse(TorConfig.isPlausibleBridgeLine("obfs4 192.0.2.10:notaport abc"))

        assertEquals(
            "$obfs4\n$snowflake",
            TorConfig.normalizeBridgeLines("# comment\n\n$obfs4\n  $snowflake  \n")
        )
        assertEquals("", TorConfig.normalizeBridgeLines("  \n# only a comment\n"))
        assertNull(TorConfig.normalizeBridgeLines("not a bridge line"))
        assertNull(TorConfig.normalizeBridgeLines("$obfs4\nbogus"))
    }

    @Test
    fun bridgeTransportsExtractedFromLines() {
        assertEquals(
            setOf("obfs4", "snowflake"),
            TorConfig.bridgeTransports(
                "obfs4 192.0.2.10:443 ABC cert=xyz\n# comment\nsnowflake 192.0.2.20:443 FP\nOBFS4 192.0.2.30:443 DEF"
            )
        )
        assertEquals(emptySet<String>(), TorConfig.bridgeTransports(""))
        assertEquals(emptySet<String>(), TorConfig.bridgeTransports("# only comments\n\n"))
    }

    @Test
    fun torrcSnippetIncludesBridgesWhenPresent() {
        val snippet = TorConfig.torrcSnippet("obfs4 192.0.2.10:443 ABC cert=xyz", 9050)
        assertTrue(snippet.contains("SocksPort 9050"))
        assertTrue(snippet.contains("UseBridges 1"))
        assertTrue(snippet.contains("Bridge obfs4 192.0.2.10:443 ABC cert=xyz"))

        val plain = TorConfig.torrcSnippet("", 9150)
        assertTrue(plain.contains("SocksPort 9150"))
        assertFalse(plain.contains("UseBridges 1"))
    }

    @Test
    fun registrableDomainGroupsSubdomainsAndMultiLabelSuffixes() {
        assertEquals("example.com", TorConfig.registrableDomain("https://www.example.com/a"))
        assertEquals("example.com", TorConfig.registrableDomain("cdn.images.example.com"))
        assertEquals("example.co.uk", TorConfig.registrableDomain("https://shop.example.co.uk/"))
        assertEquals("example.com", TorConfig.registrableDomain("example.com"))
        assertEquals("localhost", TorConfig.registrableDomain("localhost:8080"))
        assertEquals("127.0.0.1", TorConfig.registrableDomain("http://127.0.0.1:9050"))
        assertEquals(
            "xyz.abc.onion",
            TorConfig.registrableDomain("http://xyz.abc.onion/path")
        )
    }

    @Test
    fun isolationUsernameIsStablePerSiteAndDistinctAcrossSites() {
        val a = TorConfig.isolationUsername("https://www.example.com/a")
        assertEquals(a, TorConfig.isolationUsername("https://cdn.example.com/b"))
        assertEquals(a, TorConfig.isolationUsername("example.com"))
        assertTrue(a.startsWith("apex-"))
        assertTrue(a != TorConfig.isolationUsername("https://other.org/"))
        assertTrue(
            TorConfig.isolationUsername("http://a.onion") !=
                TorConfig.isolationUsername("http://b.onion")
        )
    }
}
