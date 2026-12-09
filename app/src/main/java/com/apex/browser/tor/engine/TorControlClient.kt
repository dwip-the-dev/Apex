package com.apex.browser.tor.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Minimal Tor control-protocol client (cookie authentication):
 * bootstrap progress, NEWNYM circuit rotation, and clean shutdown.
 * Reply parsing is pure/static so it can be unit-tested.
 */
class TorControlClient(
    private val host: String = "127.0.0.1",
    private val port: Int = TorrcBuilder.CONTROL_PORT,
    private val cookieFile: () -> File?
) {

    /**
     * Parsed `status/bootstrap-phase` value, or null while unreachable.
     * Cancellation is rethrown, not reported as "unreachable": wrapping
     * the `withContext` in runCatching would swallow it and let a
     * cancelled bootstrap watch keep polling until its next delay.
     */
    suspend fun bootstrapProgress(): Int? = try {
        withContext(Dispatchers.IO) {
            command("GETINFO status/bootstrap-phase")
                ?.let { parseBootstrapProgress(it) }
        }
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        null
    }

    /** Asks Tor to build a fresh circuit (new exit). */
    suspend fun signalNewNym(): Boolean = try {
        withContext(Dispatchers.IO) { command("SIGNAL NEWNYM") != null }
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        false
    }

    /** Asks Tor to shut down cleanly. */
    suspend fun signalShutdown() {
        try {
            withContext(Dispatchers.IO) { command("SIGNAL SHUTDOWN") }
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            // Best effort: the caller falls back to destroying the process.
        }
    }

    private fun command(line: String): String? {
        val cookie = cookieFile()?.takeIf { it.isFile }
            ?.readBytes()?.joinToString("") { "%02X".format(it) }
            ?: return null
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), 3_000)
            socket.soTimeout = 5_000
            val writer = socket.getOutputStream().bufferedWriter()
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            fun send(text: String) {
                writer.write(text)
                writer.newLine()
                writer.flush()
            }
            send("AUTHENTICATE $cookie")
            readReply(reader) ?: return null
            send(line)
            return readReply(reader)
        }
    }

    companion object {
        /**
         * Reads one control reply: lines `NNN-text`, final `NNN text`
         * (typically `250 OK` or `250 key=value`). Returns the payload
         * lines joined, or null on an error reply/EOF.
         */
        fun readReply(reader: BufferedReader): String? {
            val payload = mutableListOf<String>()
            while (true) {
                val line = reader.readLine() ?: return null
                if (line.length < 4) return null
                val code = line.substring(0, 3).toIntOrNull() ?: return null
                val separator = line[3]
                val body = line.substring(4)
                if (code >= 400) return null
                if (body.isNotBlank()) payload += body
                if (separator == ' ') break
            }
            return payload.joinToString("\n").ifBlank { "OK" }
        }

        /** Extracts `PROGRESS=45` from a bootstrap-phase payload. */
        fun parseBootstrapProgress(payload: String): Int? {
            val match = Regex("""PROGRESS=(\d{1,3})""").find(payload) ?: return null
            return match.groupValues[1].toIntOrNull()?.coerceIn(0, 100)
        }
    }
}
