package com.apex.browser.tor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.File
import java.io.StringReader

class TorEnginePart1Test {

    @Test
    fun torrcContainsSocksControlAndDataDir() {
        val torrc = TorrcBuilder.build(
            TorrcBuilder.Request(
                dataDirectory = File("/data/data/app/tor-data"),
                socksHost = "127.0.0.1",
                socksPort = 9050,
                logFile = File("/data/data/app/tor-data/tor.log")
            )
        )
        assertTrue(torrc.contains("DataDirectory /data/data/app/tor-data"))
        assertTrue(torrc.contains("SocksPort 127.0.0.1:9050"))
        assertTrue(torrc.contains("ControlPort 127.0.0.1:9051"))
        assertTrue(torrc.contains("CookieAuthentication 1"))
        // Logging is a single channel (stdout redirected to the log file
        // by the supervisor), so no Log-file line in the torrc.
        assertFalse(torrc.contains("Log notice file"))
        // Unused DNS listener lines are not emitted.
        assertFalse(torrc.contains("SocksDNSPort"))
        assertFalse(torrc.contains("DNSPort"))
        assertTrue(torrc.contains("DisableNetwork 0"))
        assertTrue(!torrc.contains("UseBridges"))
    }

    @Test
    fun socksPortAlwaysBindsLoopback() {
        // Whatever host is configured, the built-in daemon listens on
        // loopback only.
        for (host in listOf("203.0.113.9", "192.168.1.20", "::1", "[::1]", "0.0.0.0")) {
            val torrc = TorrcBuilder.build(
                TorrcBuilder.Request(
                    dataDirectory = File("/x"),
                    socksHost = host,
                    socksPort = 9050
                )
            )
            assertTrue("host=$host: $torrc", torrc.contains("SocksPort 127.0.0.1:9050"))
        }
    }

    @Test
    fun controlPortAvoidsSocksPortCollision() {
        assertEquals(9051, TorrcBuilder.controlPortFor(9050))
        assertEquals(9051, TorrcBuilder.controlPortFor(9052))
        assertEquals(9052, TorrcBuilder.controlPortFor(9051))

        val torrc = TorrcBuilder.build(
            TorrcBuilder.Request(
                dataDirectory = File("/x"),
                socksHost = "127.0.0.1",
                socksPort = 9051
            )
        )
        assertTrue(torrc.contains("SocksPort 127.0.0.1:9051"))
        assertTrue(torrc.contains("ControlPort 127.0.0.1:9052"))
        assertFalse(torrc.contains("ControlPort 127.0.0.1:9051"))
    }

    @Test
    fun ipv6HostsAreBracketedInHostPortFormatting() {
        assertEquals("[::1]:9050", TorrcBuilder.formatHostPort("::1", 9050))
        assertEquals("[2001:db8::1]:9050", TorrcBuilder.formatHostPort("[2001:db8::1]", 9050))
        assertEquals("127.0.0.1:9050", TorrcBuilder.formatHostPort("127.0.0.1", 9050))
        assertEquals("127.0.0.1:9052", TorrcBuilder.formatHostPort("127.0.0.1", 9052))
    }

    @Test
    fun torrcStripsBridgeCommentLines() {
        val torrc = TorrcBuilder.build(
            TorrcBuilder.Request(
                dataDirectory = File("/x"),
                socksHost = "127.0.0.1",
                socksPort = 9050,
                bridgeLines = "# user comment\nobfs4 192.0.2.10:443 ABCDEF0123456789 cert=xyz\n\n# another\nsnowflake 192.0.2.20:443 fingerprint0123456789"
            )
        )
        assertFalse(torrc.contains("# user comment"))
        assertFalse(torrc.contains("# another"))
        assertTrue(torrc.contains("Bridge obfs4 192.0.2.10:443 ABCDEF0123456789 cert=xyz"))
        assertTrue(torrc.contains("Bridge snowflake 192.0.2.20:443 fingerprint0123456789"))
    }

    @Test
    fun torrcAddsBridgesAndIsolationWhenRequested() {
        val torrc = TorrcBuilder.build(
            TorrcBuilder.Request(
                dataDirectory = File("/x"),
                socksHost = "127.0.0.1",
                socksPort = 9050,
                bridgeLines = "obfs4 192.0.2.10:443 ABC cert=xyz\n\nsnowflake 192.0.2.20:443 FP",
                isolatePerSite = true
            )
        )
        assertTrue(torrc.contains("SocksPort 127.0.0.1:9050 IsolateSOCKSAuth"))
        assertTrue(torrc.contains("UseBridges 1"))
        assertTrue(torrc.contains("Bridge obfs4 192.0.2.10:443 ABC cert=xyz"))
        assertTrue(torrc.contains("Bridge snowflake 192.0.2.20:443 FP"))
    }

    @Test
    fun controlReplyParsingHandlesMultiLineAndErrors() {
        val ok = BufferedReader(
            StringReader("250-status/bootstrap-phase=PROGRESS=45 TAG=x\n250 OK\n")
        )
        assertEquals(
            "OK",
            TorControlClient.readReply(
                BufferedReader(StringReader("250 OK\n"))
            )
        )
        val info = TorControlClient.readReply(ok)
        assertEquals(45, TorControlClient.parseBootstrapProgress(info ?: ""))

        assertNull(
            TorControlClient.readReply(BufferedReader(StringReader("552 Unrecognized\n")))
        )
        assertNull(
            TorControlClient.readReply(BufferedReader(StringReader("")))
        )
    }

    @Test
    fun bootstrapProgressParsing() {
        assertEquals(
            100,
            TorControlClient.parseBootstrapProgress("status/bootstrap-phase=PROGRESS=100 TAG=done")
        )
        assertEquals(
            0,
            TorControlClient.parseBootstrapProgress("PROGRESS=0 TAG=starting")
        )
        assertNull(TorControlClient.parseBootstrapProgress("no progress here"))
    }

    @Test
    fun torrcAddsBridgePluginLinesForInstalledTransports() {
        val torrc = TorrcBuilder.build(
            TorrcBuilder.Request(
                dataDirectory = File("/x"),
                socksHost = "127.0.0.1",
                socksPort = 9050,
                bridgeLines = "obfs4 192.0.2.10:443 ABC cert=xyz",
                clientTransports = mapOf(
                    "snowflake" to "/data/tor/snowflake-client",
                    "obfs4" to "/data/tor/obfs4proxy"
                )
            )
        )
        // Sorted by transport name for deterministic torrc output.
        val obfs4At = torrc.indexOf("ClientTransportPlugin obfs4 exec /data/tor/obfs4proxy")
        val snowAt = torrc.indexOf("ClientTransportPlugin snowflake exec /data/tor/snowflake-client")
        assertTrue(obfs4At >= 0)
        assertTrue(snowAt > obfs4At)
        assertTrue(torrc.contains("Bridge obfs4 192.0.2.10:443 ABC cert=xyz"))
    }

    @Test
    fun enginePathsLiveUnderFilesDir() {
        val files = File("/data/data/com.apex.browser/files")
        assertEquals(File(files, "tor/tor"), TorrcBuilder.binaryFile(files))
        assertEquals(File(files, "tor-data"), TorrcBuilder.dataDir(files))
        assertEquals(File(files, "tor/torrc"), TorrcBuilder.torrcFile(files))
        assertEquals(
            File(files, "tor-data/control_auth_cookie"),
            TorrcBuilder.controlCookieFile(files)
        )
    }
}
