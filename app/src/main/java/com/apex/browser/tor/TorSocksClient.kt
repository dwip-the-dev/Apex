package com.apex.browser.tor

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Verifies a SOCKS5 endpoint really exits through Tor: SOCKS5 greeting,
 * CONNECT to check.torproject.org by domain name (remote DNS, the same
 * way `.onion` names are resolved), then the Tor check API for the exit
 * IP. A reachable proxy that is not Tor is reported as such — never
 * silently treated as a success.
 */
object TorSocksClient {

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

            // CONNECT to check.torproject.org:443 by domain name (remote
            // DNS). Port 80 only returns a 301 to HTTPS, so the JSON
            // confirmation can never arrive over plain HTTP.
            val name = "check.torproject.org".toByteArray(Charsets.US_ASCII)
            val request = ByteArrayOutputStream().apply {
                write(0x05); write(0x01); write(0x00); write(0x03)
                write(name.size)
                write(name)
                write(0x01); write(0xBB) // 443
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
                else -> return@withContext TorTestResult(
                    false,
                    message = "Proxy sent an unknown address type " +
                        "(${head[3].toInt() and 0xFF}) — not a SOCKS5 reply"
                )
            }

            // TLS-wrap the SOCKS tunnel, then ask over HTTPS.
            val tlsSocket = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                .createSocket(socket, "check.torproject.org", 443, true) as SSLSocket
            tlsSocket.soTimeout = 10_000
            // A raw SSLSocket validates the certificate chain but not
            // that the certificate was issued for check.torproject.org.
            // Without endpoint identification any SOCKS endpoint (a
            // non-Tor proxy, or a local app squatting on the SOCKS port
            // while tor is down) could present a self-signed cert for
            // that name and forge an {"IsTor":true} reply. Require
            // HTTPS endpoint identification against the peer host.
            tlsSocket.sslParameters = tlsSocket.sslParameters.apply {
                endpointIdentificationAlgorithm = "HTTPS"
            }
            tlsSocket.startHandshake()
            val tlsInput = tlsSocket.inputStream
            val tlsOutput = tlsSocket.outputStream
            tlsOutput.write(
                ("GET /api/ip HTTP/1.1\r\nHost: check.torproject.org\r\n" +
                    "User-Agent: ApexTorCheck\r\nConnection: close\r\n\r\n").toByteArray(Charsets.US_ASCII)
            )
            tlsOutput.flush()
            val body = readUpTo(
                tlsInput, 32 * 1024,
                deadlineNanos = System.nanoTime() + READ_DEADLINE_MS * 1_000_000L
            ).toString(Charsets.UTF_8)
            parseCheckResponse(body)
        } catch (c: CancellationException) {
            throw c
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

    /**
     * Interprets the Tor check response. Confirmation requires BOTH a
     * 200 reply AND `"IsTor":true` in the body: trusting the body alone
     * would let any HTTP error page (or proxy-injected content) that
     * happens to contain that string pass as a successful Tor check,
     * and would present an exit IP lifted from an error page as real.
     * Pure, so it can be unit-tested without a network.
     */
    internal fun parseCheckResponse(body: String): TorTestResult {
        val statusCode = Regex("""^HTTP/\d+(?:\.\d+)?\s+(\d{3})\b""")
            .find(body)?.groupValues?.get(1)?.toIntOrNull()
        val httpOk = statusCode == 200
        val exitIp = if (httpOk) {
            Regex(""""IP"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1)
        } else {
            null
        }
        val isTor = httpOk && Regex(""""IsTor"\s*:\s*true""").containsMatchIn(body)
        return TorTestResult(
            reachable = statusCode != null,
            torConfirmed = isTor,
            exitIp = exitIp,
            message = when {
                isTor -> "Tor confirmed"
                httpOk -> "Proxy reachable, but Tor check did not confirm Tor"
                statusCode != null -> "Tor check service returned HTTP $statusCode"
                else -> "Proxy connected, but no reply from the Tor check service"
            }
        )
    }

    private fun readFully(input: InputStream, buffer: ByteArray) {
        var offset = 0
        while (offset < buffer.size) {
            val read = input.read(buffer, offset, buffer.size - offset)
            if (read < 0) throw EOFException("proxy closed the connection")
            offset += read
        }
    }

    private suspend fun readUpTo(
        input: InputStream,
        limit: Int,
        deadlineNanos: Long
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(4096)
        while (out.size() < limit) {
            currentCoroutineContext().ensureActive()
            if (System.nanoTime() >= deadlineNanos) break
            val read = input.read(chunk)
            if (read < 0) break
            out.write(chunk, 0, read)
        }
        return out.toByteArray()
    }

    private const val READ_DEADLINE_MS = 15_000L
}
