package com.apex.browser.tor.engine

import java.io.File

/**
 * Builds the torrc for Apex's built-in tor daemon (Part 1 of the
 * bundled engine; the tor binary itself ships in Part 2). Pure string
 * building so it is fully unit-testable.
 */
object TorrcBuilder {

    const val CONTROL_PORT = 9051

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
        append("SocksPort ").append(request.socksHost).append(":").append(request.socksPort)
        if (request.isolatePerSite) append(" IsolateSOCKSAuth")
        append("\n")
        append("ControlPort 127.0.0.1:").append(CONTROL_PORT).append("\n")
        append("CookieAuthentication 1\n")
        // Remote DNS over the proxy is the default for SOCKS listeners;
        // make it explicit so .onion names never hit the system resolver.
        append("SocksDNSPort 127.0.0.1:9053\n")
        append("DNSPort 127.0.0.1:9053\n")
        request.clientTransports.entries.sortedBy { it.key }.forEach { (name, execPath) ->
            append("ClientTransportPlugin ").append(name)
                .append(" exec ").append(execPath).append("\n")
        }
        val bridges = request.bridgeLines.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (bridges.isNotEmpty()) {
            append("UseBridges 1\n")
            bridges.forEach { append("Bridge ").append(it).append("\n") }
        }
        request.logFile?.let { log ->
            append("Log notice file ").append(log.absolutePath).append("\n")
        }
        // Phones suspend aggressively; don't let tor give up on wake.
        append("DetectSuspend 0\n")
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
