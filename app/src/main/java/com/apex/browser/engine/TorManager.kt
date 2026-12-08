package com.apex.browser.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.apex.browser.data.TorConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket

data class TorTestResult(
    val reachable: Boolean,
    /** Tor Project check confirmed this SOCKS endpoint exits through Tor. */
    val torConfirmed: Boolean = false,
    val exitIp: String? = null,
    val message: String = ""
)

/**
 * Talks to Orbot (the standard Tor daemon app on Android): launches it,
 * asks it to start Tor, and verifies a SOCKS5 endpoint really exits
 * through Tor. Bridges (obfs4/snowflake/meek) and circuit building are
 * Orbot's job; Apex just routes GeckoView through its SOCKS port.
 */
object TorManager {

    fun isOrbotInstalled(context: Context): Boolean {
        val pm = context.packageManager
        return listOf(TorConfig.ORBOT_PACKAGE, TorConfig.ORBOT_ALPHA_PACKAGE).any { pkg ->
            runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        }
    }

    fun orbotLaunchIntent(context: Context): Intent? {
        val pm = context.packageManager
        for (pkg in listOf(TorConfig.ORBOT_PACKAGE, TorConfig.ORBOT_ALPHA_PACKAGE)) {
            pm.getLaunchIntentForPackage(pkg)?.let { return it }
        }
        return null
    }

    /**
     * Asks Orbot to start Tor via its documented broadcast action. Returns
     * false when Orbot is not installed; the user can always open Orbot
     * and press Start (or enable "Start on boot" / VPN-less proxy mode).
     */
    fun requestTorStart(context: Context): Boolean {
        if (!isOrbotInstalled(context)) return false
        val intent = Intent("org.torproject.android.intent.ACTION_START").apply {
            setPackage(TorConfig.ORBOT_PACKAGE)
            addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
        }
        return runCatching {
            context.sendBroadcast(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * SOCKS5 handshake + CONNECT to check.torproject.org, then asks the
     * Tor check API for the exit IP. Remote DNS is used (hostname is sent
     * to the proxy), so this also proves `.onion`-style resolution works.
     */
    suspend fun testSocks(host: String, port: Int): TorTestResult = withContext(Dispatchers.IO) {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host, port), 6_000)
            socket.soTimeout = 10_000
            val input = socket.getInputStream()
            val output = socket.getOutputStream()

            // Greeting: SOCKS5, one method (no authentication).
            output.write(byteArrayOf(0x05, 0x01, 0x00))
            output.flush()
            val greeting = ByteArray(2).also { readFully(input, it) }
            if (greeting[0] != 0x05.toByte() || greeting[1] != 0x00.toByte()) {
                return@withContext TorTestResult(false, message = "Proxy refused SOCKS5")
            }

            // CONNECT to check.torproject.org:80 by domain name (remote DNS).
            val name = "check.torproject.org".toByteArray(Charsets.US_ASCII)
            val request = ByteArrayOutputStream().apply {
                write(0x05); write(0x01); write(0x00); write(0x03)
                write(name.size)
                write(name)
                write(0); write(80)
            }.toByteArray()
            output.write(request)
            output.flush()

            val head = ByteArray(4).also { readFully(input, it) }
            if (head[1] != 0.toByte()) {
                return@withContext TorTestResult(
                    false,
                    message = "Tor proxy refused the connection (code ${head[1]})"
                )
            }
            // Consume the bound address that follows the reply header.
            when (head[3].toInt() and 0xFF) {
                0x01 -> readFully(input, ByteArray(6)) // IPv4 + port
                0x03 -> {
                    val lenBuf = ByteArray(1).also { readFully(input, it) }
                    readFully(input, ByteArray((lenBuf[0].toInt() and 0xFF) + 2))
                }
                0x04 -> readFully(input, ByteArray(18)) // IPv6 + port
            }

            output.write(
                ("GET /api/ip HTTP/1.0\r\nHost: check.torproject.org\r\n" +
                    "User-Agent: ApexTorCheck\r\n\r\n").toByteArray(Charsets.US_ASCII)
            )
            output.flush()
            val body = readUpTo(input, 32 * 1024).toString(Charsets.UTF_8)
            val exitIp = Regex(""""IP"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1)
            val isTor = Regex(""""IsTor"\s*:\s*true""").containsMatchIn(body)
            val httpOk = body.startsWith("HTTP/")
            TorTestResult(
                reachable = httpOk,
                torConfirmed = isTor,
                exitIp = exitIp,
                message = when {
                    isTor -> "Tor confirmed"
                    httpOk -> "Proxy reachable, but Tor check did not confirm Tor"
                    else -> "Proxy connected, but no reply from the Tor check service"
                }
            )
        } catch (t: Throwable) {
            TorTestResult(
                reachable = false,
                message = "Cannot reach $host:$port (${t.javaClass.simpleName}). " +
                    "Start Orbot and wait until Tor is connected."
            )
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun readFully(input: java.io.InputStream, buffer: ByteArray) {
        var offset = 0
        while (offset < buffer.size) {
            val read = input.read(buffer, offset, buffer.size - offset)
            if (read < 0) throw java.io.EOFException("proxy closed the connection")
            offset += read
        }
    }

    private fun readUpTo(input: java.io.InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(4096)
        while (out.size() < limit) {
            val read = input.read(chunk)
            if (read < 0) break
            out.write(chunk, 0, read)
        }
        return out.toByteArray()
    }
}
