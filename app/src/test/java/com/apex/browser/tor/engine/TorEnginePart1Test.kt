package com.apex.browser.tor.engine

import com.apex.browser.tor.TorConfig
import com.apex.browser.tor.TorSocksClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringReader

class TorEnginePart1Test {

    @get:Rule
    val tempFolder = TemporaryFolder()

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
    fun copyWithProgressReportsCumulativeBytesAndTotal() {
        val data = ByteArray(20_000) { (it % 251).toByte() }
        val out = ByteArrayOutputStream()
        val reports = mutableListOf<Pair<Long, Long>>()
        val copied = TorBinaryInstaller.copyWithProgress(
            ByteArrayInputStream(data), out, data.size.toLong()
        ) { copiedBytes, total ->
            reports += copiedBytes to total
        }
        assertEquals(data.size.toLong(), copied)
        assertTrue(out.toByteArray().contentEquals(data))
        assertEquals(data.size.toLong(), reports.last().first)
        assertTrue(reports.all { it.second == data.size.toLong() })
        assertTrue(reports.zipWithNext().all { (a, b) -> b.first > a.first })
    }

    @Test
    fun copyWithProgressUnknownTotalStillReportsBytesCopied() {
        val reports = mutableListOf<Pair<Long, Long>>()
        val copied = TorBinaryInstaller.copyWithProgress(
            ByteArrayInputStream(byteArrayOf(1, 2, 3)), ByteArrayOutputStream(), -1L
        ) { copiedBytes, total ->
            reports += copiedBytes to total
        }
        assertEquals(3L, copied)
        assertEquals(listOf(3L to -1L), reports)
    }

    @Test
    fun extractExecutableReportsProgressAndWritesFileAtomically() {
        val dir = tempFolder.newFolder()
        val target = File(dir, "tor")
        val data = ByteArray(9_000) { 7 }
        val reports = mutableListOf<Pair<Long, Long>>()
        val ok = TorBinaryInstaller.extractExecutable(
            ByteArrayInputStream(data), target, data.size.toLong()
        ) { copiedBytes, total ->
            reports += copiedBytes to total
        }
        assertTrue(ok)
        assertTrue(target.readBytes().contentEquals(data))
        assertEquals(data.size.toLong(), reports.last().first)
        assertEquals(data.size.toLong(), reports.last().second)
        // Temp file was renamed into place, not left behind.
        assertEquals(listOf("tor"), dir.list()?.toList())
    }

    @Test
    fun deleteExtractedRemovesTorDataAndWritesRemovedMarker() {
        val filesDir = tempFolder.newFolder()
        val binaryDir = TorrcBuilder.binaryDir(filesDir).apply { mkdirs() }
        val binary = TorrcBuilder.binaryFile(filesDir).apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val marker = File(binaryDir, "tor.version").apply { writeText("arm64-v8a\n3\n") }
        val torrc = TorrcBuilder.torrcFile(filesDir).apply { writeText("SocksPort 9050\n") }
        val leftoverTemp = File(binaryDir, "tor.tmp-1234").apply { writeBytes(byteArrayOf(9)) }
        val unrelated = File(binaryDir, "keep.txt").apply { writeText("keep") }
        val dataFile = File(TorrcBuilder.dataDir(filesDir), "keys").apply {
            parentFile?.mkdirs()
            writeText("secret")
        }

        val deleted = TorBinaryInstaller.deleteExtracted(filesDir)

        assertFalse(binary.exists())
        assertFalse(marker.exists())
        assertFalse(torrc.exists())
        assertFalse(leftoverTemp.exists())
        assertFalse(dataFile.exists())
        assertFalse(TorrcBuilder.dataDir(filesDir).exists())
        assertTrue(unrelated.exists())
        assertTrue(TorBinaryInstaller.isRemoved(filesDir))
        assertTrue(deleted.contains(binary))
        assertTrue(deleted.contains(TorrcBuilder.dataDir(filesDir)))
    }

    @Test
    fun transportsDeleteExtractedRemovesBinariesAndMarkersOnlyExtracted() {
        val filesDir = tempFolder.newFolder()
        val binaryDir = TorrcBuilder.binaryDir(filesDir).apply { mkdirs() }
        val removed = mutableListOf<File>()
        for (transport in TorPluggableTransports.REGISTRY) {
            removed += File(binaryDir, transport.binaryName).apply { writeBytes(byteArrayOf(1)) }
            removed += File(binaryDir, transport.binaryName + ".version")
                .apply { writeText("arm64-v8a\n1\n") }
        }
        val unrelated = File(binaryDir, "keep.txt").apply { writeText("keep") }

        val deleted = TorPluggableTransports.deleteExtracted(filesDir)

        assertTrue(removed.all { !it.exists() })
        assertEquals(removed.toSet(), deleted.toSet())
        assertTrue(unrelated.exists())
    }

    @Test
    fun hostOfDecodesPercentEncodedLettersAndFullwidthOnionNames() {
        // Gecko percent-decodes the host before DNS, so a literal
        // ".onion" suffix check alone would miss these and send the
        // onion name to the local resolver when Tor is off.
        assertEquals("abc.onion", TorConfig.hostOf("http://%61bc.onion/"))
        assertTrue(TorConfig.isOnionUrl("http://abc.onio%6E/"))
        assertTrue(TorConfig.isOnionUrl("http://abc%2Eonion/"))
        // Fullwidth "onion" (U+FF4F U+FF4E U+FF49 U+FF4F U+FF4E) is
        // mapped to ASCII by domain-to-ASCII/NFKC.
        assertTrue(
            TorConfig.isOnionUrl("http://abc.\uFF4F\uFF4E\uFF49\uFF4F\uFF4E/")
        )
        // Decoding happens after authority isolation: an encoded dot
        // in the path does not invent an onion host.
        assertEquals("example.com", TorConfig.hostOf("https://example.com/%2Eonion"))
        assertFalse(TorConfig.isOnionUrl("https://example.com/%2Eonion"))
    }

    @Test
    fun geckoProxyPrefsEscapeHostLineBreaksAndDisableHttp3ForTor() {
        val tor = TorConfig.geckoProxyPrefs(true, "ho\nst", 9050)
        // The newline must be an escape sequence, not a literal line
        // break that would end the quoted YAML scalar.
        assertTrue(tor.contains("\"ho\\nst\""))
        assertFalse(tor.contains("\"ho\nst\""))
        // QUIC/UDP cannot traverse the TCP SOCKS proxy.
        assertTrue(tor.contains("network.http.http3.enable: false"))
        val direct = TorConfig.geckoProxyPrefs(false, "127.0.0.1", 9050)
        assertFalse(direct.contains("http3"))
    }

    @Test
    fun bridgeLinesAcceptUnderscoreTransportNames() {
        assertTrue(
            TorConfig.isPlausibleBridgeLine(
                "meek_lite 192.0.2.10:443 ABCDEF0123456789"
            )
        )
        assertEquals(
            "meek_lite 192.0.2.10:443 ABCDEF0123456789",
            TorConfig.normalizeBridgeLines(
                "meek_lite 192.0.2.10:443 ABCDEF0123456789\n"
            )
        )
    }

    @Test
    fun torCheckResponseRequiresHttp200ForConfirmation() {
        val ok = TorSocksClient.parseCheckResponse(
            "HTTP/1.1 200 OK\r\n\r\n{\"IsTor\":true,\"IP\":\"203.0.113.7\"}"
        )
        assertTrue(ok.torConfirmed)
        assertTrue(ok.reachable)
        assertEquals("203.0.113.7", ok.exitIp)

        // A non-200 reply must not confirm Tor even if its body says
        // IsTor:true (error pages / injected content), and an IP
        // lifted from such a body must not be presented as the exit IP.
        val err = TorSocksClient.parseCheckResponse(
            "HTTP/1.1 403 Forbidden\r\n\r\n{\"IsTor\":true,\"IP\":\"203.0.113.7\"}"
        )
        assertFalse(err.torConfirmed)
        assertTrue(err.reachable)
        assertNull(err.exitIp)

        // 200 from a non-Tor exit: reachable, IP shown, not confirmed.
        val noTor = TorSocksClient.parseCheckResponse(
            "HTTP/1.1 200 OK\r\n\r\n{\"IsTor\":false,\"IP\":\"198.51.100.9\"}"
        )
        assertFalse(noTor.torConfirmed)
        assertTrue(noTor.reachable)
        assertEquals("198.51.100.9", noTor.exitIp)

        val garbage = TorSocksClient.parseCheckResponse("not http at all")
        assertFalse(garbage.reachable)
        assertFalse(garbage.torConfirmed)
        assertNull(garbage.exitIp)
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
