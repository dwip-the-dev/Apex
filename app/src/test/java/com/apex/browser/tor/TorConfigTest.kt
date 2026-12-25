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
        assertEquals("::1", TorConfig.normalizeHost("[::1]"))
        assertEquals("::1", TorConfig.normalizeHost("[::1]:9050"))
        assertEquals("::1", TorConfig.normalizeHost("::1"))
        assertEquals("2001:db8::1", TorConfig.normalizeHost("[2001:DB8::1]:9050"))
    }

    @Test
    fun rejectsBadHostsPortsAndUnbalancedBrackets() {
        assertNull(TorConfig.normalizeHost(""))
        assertNull(TorConfig.normalizeHost("not a host"))
        assertNull(TorConfig.normalizeHost("bad host!"))
        assertNull(TorConfig.normalizeHost("[::1"))
        assertNull(TorConfig.normalizeHost("::1]"))
        assertNull(TorConfig.normalizeHost("[::1]junk"))
        assertNull(TorConfig.normalizeHost("[]"))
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
        assertEquals("::1", TorConfig.hostOf("http://[::1]:9050/x"))
    }

    @Test
    fun hostOfIsNotFooledByAtSignsOutsideTheAuthority() {
        // '@' in path/query/fragment (or after a backslash) is not
        // userinfo: the authority must be isolated before splitting.
        assertEquals("example.com", TorConfig.hostOf("https://example.com/@evil.onion"))
        assertEquals("example.com", TorConfig.hostOf("https://example.com/?u=@evil.onion"))
        assertEquals("example.com", TorConfig.hostOf("https://example.com#@evil.onion"))
        assertEquals("example.com", TorConfig.hostOf("https://example.com\\@evil.onion"))
        assertEquals("abc.onion", TorConfig.hostOf("https://abc.onion\\@example.com"))
        assertEquals("abc.onion", TorConfig.hostOf("https:\\\\abc.onion\\@example.com"))
        assertEquals("example.com", TorConfig.hostOf("//example.com/@evil.onion"))
        assertFalse(TorConfig.isOnionUrl("https://example.com/@evil.onion"))
        assertFalse(TorConfig.isOnionUrl("https://example.com/?u=@evil.onion"))
        // A real '@' inside the authority is still userinfo.
        assertTrue(TorConfig.isOnionUrl("https://user:pw@abc.onion:8080/x"))
        assertEquals("good.onion", TorConfig.hostOf("https://user@evil.com@good.onion/"))
        assertEquals("good.com", TorConfig.hostOf("https://evil.onion@good.com/"))
        assertFalse(TorConfig.isOnionUrl("https://evil.onion@good.com/"))
    }

    @Test
    fun hostOfDecodesEncodedAndUnicodeLabelDots() {
        // %2E (either case) and U+3002/U+FF0E are label separators to
        // other resolvers, so the fail-closed guard must see them.
        assertEquals("abc.onion", TorConfig.hostOf("http://abc%2Eonion/"))
        assertEquals("abc.onion", TorConfig.hostOf("http://abc%2eonion/"))
        assertTrue(TorConfig.isOnionUrl("http://abc%2Eonion/"))
        assertEquals("abc.onion", TorConfig.hostOf("http://abc。onion/"))
        assertEquals("abc.onion", TorConfig.hostOf("http://abc．onion/"))
        // Halfwidth stop U+FF61 becomes U+3002 under NFKC, so it must be
        // normalized BEFORE the separator replacement to catch "abc｡onion".
        assertEquals("abc.onion", TorConfig.hostOf("http://abc｡onion/"))
        assertTrue(TorConfig.isOnionUrl("http://abc｡onion/"))
        // Percent-encoded halfwidth stop (%EF%BD%A1) decoded then normalized.
        assertEquals("abc.onion", TorConfig.hostOf("http://abc%EF%BD%A1onion/"))
        assertTrue(TorConfig.isOnionUrl("http://abc%EF%BD%A1onion/"))
        // Fullwidth letters.
        assertEquals("abc.onion", TorConfig.hostOf("http://ａｂｃ.onion/"))
        assertTrue(TorConfig.isOnionUrl("http://ａｂｃ.onion/"))
        // Encoded dots in the path do not invent an onion host.
        assertFalse(TorConfig.isOnionUrl("https://example.com/abc%2Eonion"))
    }

    @Test
    fun geckoProxyPrefsSwitchBetweenTorAndDirect() {
        val tor = TorConfig.geckoProxyPrefs(true, "127.0.0.1", 9050)
        assertTrue(tor.contains("network.proxy.type: 1"))
        assertTrue(tor.contains("network.proxy.socks_port: 9050"))
        assertTrue(tor.contains("socks_remote_dns: true"))
        // Extensions must be able to set the per-site proxy.
        assertTrue(tor.contains("network.proxy.allow_extensions: true"))
        assertFalse(tor.contains("network.proxy.allow_extensions: false"))
        // WebRTC/ICE must not leak the real IP around the proxy.
        assertTrue(tor.contains("media.peerconnection.ice.proxy_only: true"))
        assertTrue(tor.contains("media.peerconnection.ice.default_address_only: true"))
        assertTrue(tor.contains("network.connectivity-service.enabled: false"))
        assertEquals("  network.proxy.type: 0\n", TorConfig.geckoProxyPrefs(false, "127.0.0.1", 9050))
        // Direct mode carries none of the Tor-on prefs.
        assertFalse(TorConfig.geckoProxyPrefs(false, "127.0.0.1", 9050).contains("allow_extensions"))
    }

    @Test
    fun geckoProxyPrefsEscapeTheSocksHost() {
        val tor = TorConfig.geckoProxyPrefs(true, "ho\"st\\name", 9050)
        assertTrue(tor.contains("network.proxy.socks: \"ho\\\"st\\\\name\""))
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
        assertFalse(TorConfig.isPlausibleBridgeLine("obfs4 noporthere abcdefghijklmnop"))
        assertFalse(TorConfig.isPlausibleBridgeLine("obfs4 192.0.2.10:notaport abcdefghijklmnop"))
        // Fingerprint (3rd token) must be at least 16 chars.
        assertFalse(TorConfig.isPlausibleBridgeLine("obfs4 192.0.2.10:443 ABC"))
        assertFalse(TorConfig.isPlausibleBridgeLine("obfs4 192.0.2.10:443 ABCDEF012345678"))
        assertTrue(TorConfig.isPlausibleBridgeLine("obfs4 192.0.2.10:443 ABCDEF0123456789"))
        // Host token must use valid host characters.
        assertFalse(TorConfig.isPlausibleBridgeLine("obfs4 bad!host:443 ABCDEF0123456789"))
        assertFalse(TorConfig.isPlausibleBridgeLine("obfs4 ho|st:443 ABCDEF0123456789"))
        assertTrue(TorConfig.isPlausibleBridgeLine("obfs4 bridge.example.com:443 ABCDEF0123456789"))
        assertTrue(TorConfig.isPlausibleBridgeLine("obfs4 [2001:db8::1]:443 ABCDEF0123456789"))

        assertEquals(
            "$obfs4\n$snowflake",
            TorConfig.normalizeBridgeLines("# comment\n\n$obfs4\n  $snowflake  \n")
        )
        assertEquals("", TorConfig.normalizeBridgeLines("  \n# only a comment\n"))
        assertNull(TorConfig.normalizeBridgeLines("not a bridge line"))
        assertNull(TorConfig.normalizeBridgeLines("$obfs4\nbogus"))
        // Short-fingerprint lines are rejected, not stored.
        assertNull(TorConfig.normalizeBridgeLines("obfs4 192.0.2.10:443 ABC cert=xyz"))
    }

    @Test
    fun oversizeBridgeLinesAreRejectedNotTruncated() {
        val obfs4 = "obfs4 192.0.2.10:443 ABCDEF0123456789 cert=xyz iat-mode=0"
        val oversize = buildString { repeat(500) { append(obfs4).append("\n") } }
        assertTrue(oversize.length > 20_000)
        assertNull(TorConfig.normalizeBridgeLines(oversize))
        // Just under the cap still validates.
        val under = buildString { repeat(10) { append(obfs4).append("\n") } }
        assertTrue(TorConfig.normalizeBridgeLines(under) != null)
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
        // The snippet must say the transport binary is needed.
        assertTrue(snippet.contains("ClientTransportPlugin"))

        val plain = TorConfig.torrcSnippet("", 9150)
        assertTrue(plain.contains("SocksPort 9150"))
        assertFalse(plain.contains("UseBridges 1"))
    }

    @Test
    fun torrcSnippetStripsCommentLines() {
        val snippet = TorConfig.torrcSnippet(
            "# a user comment\nobfs4 192.0.2.10:443 ABCDEF0123456789 cert=xyz\n# trailing",
            9050
        )
        assertFalse(snippet.contains("# a user comment"))
        assertFalse(snippet.contains("# trailing"))
        assertTrue(snippet.contains("Bridge obfs4 192.0.2.10:443 ABCDEF0123456789 cert=xyz"))
    }

    @Test
    fun registrableDomainCoversGovUkAndHostingSuffixes() {
        assertEquals("example.gov.uk", TorConfig.registrableDomain("https://www.example.gov.uk/"))
        assertEquals("example.gov.uk", TorConfig.registrableDomain("https://example.gov.uk/"))
        assertEquals("project.github.io", TorConfig.registrableDomain("https://project.github.io/"))
        assertEquals("project.github.io", TorConfig.registrableDomain("https://www.project.github.io/"))
        assertEquals("project.gitlab.io", TorConfig.registrableDomain("https://project.gitlab.io/"))
        assertEquals("app.netlify.app", TorConfig.registrableDomain("https://sub.app.netlify.app/"))
        assertEquals("app.vercel.app", TorConfig.registrableDomain("https://sub.app.vercel.app/"))
        assertEquals("site.pages.dev", TorConfig.registrableDomain("https://sub.site.pages.dev/"))
        // Isolation follows the registrable domain on hosting suffixes too.
        assertTrue(
            TorConfig.isolationUsername("https://a.project.github.io/") !=
                TorConfig.isolationUsername("https://b.other.github.io/")
        )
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
