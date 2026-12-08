package com.apex.browser.tor.engine

import java.io.File

/**
 * Builds the torrc for Apex's built-in tor daemon. The tor binary ships
 * in the APK (see TorBinaryInstaller); this is pure string building so
 * it is fully unit-testable.
 */
object TorrcBuilder {

    const val CONTROL_PORT = 9051

    /**
     * Control port for a given SOCKS port: 9051 by default, but 9052
     * when the SOCKS listener itself owns 9051 (no port collision).
     */
    fun controlPortFor(socksPort: Int): Int =
        if (socksPort == CONTROL_PORT) CONTROL_PORT + 1 else CONTROL_PORT

    /** "host:port" with IPv6 hosts bracketed, e.g. "[::1]:9050". */
    fun formatHostPort(host: String, port: Int): String {
        val bare = host.trim().removeSurrounding("[", "]")
        return if (bare.contains(':')) "[$bare]:$port" else "$bare:$port"
    }

    data class Request(
        val dataDirectory: File,
        val socksHost: String,
        val socksPort: Int,
        val bridgeLines: String = "",
        val isolatePerSite: Boolean = false,
        val logFile: File? = null,
        /** Pluggable transports available to tor: name -> exec path. */
        val clientTransports: Map<String, String> = emptyMap()
    )

    fun build(request: Request): String = buildString {
        append("DataDirectory ").append(request.dataDirectory.absolutePath).append("\n")
        // The built-in daemon's SOCKS listener always binds loopback,
        // regardless of the (possibly LAN/custom) settings host: Apex's
        // own traffic reaches it locally, and a non-loopback listener
        // would expose the proxy to the whole network.
        append("SocksPort ").append(formatHostPort("127.0.0.1", request.socksPort))
        if (request.isolatePerSite) append(" IsolateSOCKSAuth")
        append("\n")
        append("ControlPort 127.0.0.1:").append(controlPortFor(request.socksPort)).append("\n")
        append("CookieAuthentication 1\n")
        // No SocksDNSPort/DNSPort lines: nothing consumes them (remote
        // DNS is the SOCKS default), and fixed ports only risk collisions.
        // No Log-file line either: the supervisor redirects the process
        // output to the log file (single logging channel).
        request.clientTransports.entries.sortedBy { it.key }.forEach { (name, execPath) ->
            append("ClientTransportPlugin ").append(name)
                .append(" exec ").append(execPath).append("\n")
        }
        val bridges = request.bridgeLines.lines().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
        if (bridges.isNotEmpty()) {
            append("UseBridges 1\n")
            bridges.forEach { append("Bridge ").append(it).append("\n") }
        }
        // NOTE: no DetectSuspend here — Guardian's Android tor build in
        // the APK rejects it as an unknown option (fatal config error,
        // verified on device).
        append("DisableNetwork 0\n")
    }

    /** Directory holding the bundled tor binary (installed from assets). */
    fun binaryDir(filesDir: File): File = File(filesDir, "tor")

    fun binaryFile(filesDir: File): File = File(binaryDir(filesDir), "tor")

    /** Daemon state (keys, caches, cookie) — separate from the binary. */
    fun dataDir(filesDir: File): File = File(filesDir, "tor-data")

    fun torrcFile(filesDir: File): File = File(binaryDir(filesDir), "torrc")

    fun logFile(filesDir: File): File = File(dataDir(filesDir), "tor.log")

    fun controlCookieFile(filesDir: File): File =
        File(dataDir(filesDir), "control_auth_cookie")
}
