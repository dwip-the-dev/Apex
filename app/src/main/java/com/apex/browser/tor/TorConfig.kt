package com.apex.browser.tor

/**
 * Pure Tor configuration helpers: SOCKS endpoint validation, `.onion`
 * detection, and the GeckoView proxy preferences for the network engine.
 *
 * Tor traffic goes through a SOCKS5 proxy (Orbot by default at
 * 127.0.0.1:9050) with remote DNS, so `.onion` names are resolved by Tor
 * instead of leaking to the local DNS resolver. Bridges are configured
 * inside Orbot (or in a custom Tor daemon's torrc); Apex only needs the
 * SOCKS endpoint. See docs/TOR.md.
 */
object TorConfig {
    const val ORBOT_PACKAGE = "org.torproject.android"
    const val ORBOT_ALPHA_PACKAGE = "org.torproject.androidalpha"
    const val DEFAULT_HOST = "127.0.0.1"
    const val DEFAULT_PORT = 9050

    /** DuckDuckGo's onion service, offered as a one-tap onion shortcut. */
    const val DUCKDUCKGO_ONION =
        "duckduckgogg42xjoc72x3sjasowoarfbgcmvfimaftt6twagswzczad.onion"
    const val TOR_CHECK_URL = "https://check.torproject.org"

    /** Returns a cleaned host, or null when it cannot be a SOCKS endpoint. */
    fun normalizeHost(raw: String): String? {
        var host = raw.trim().lowercase()
        // Accept a pasted "socks5://host:port" style value.
        host = host.removePrefix("socks5://").removePrefix("socks4://").removePrefix("socks://")
        host = host.substringBefore('/').substringBefore('?').substringBefore('#')
        // Strip a trailing :port (the port is configured separately),
        // but leave a bracketed IPv6 literal alone.
        if (!host.startsWith("[") && host.count { it == ':' } == 1) {
            host = host.substringBefore(':')
        }
        host = host.trimEnd('.')
        if (host.isEmpty() || host.length > 253) return null
        if (host.any { it.isWhitespace() }) return null
        val allowed = host.all { c ->
            c in 'a'..'z' || c in '0'..'9' || c == '.' || c == '-' || c == '_' ||
                c == '[' || c == ']' || c == ':'
        }
        if (!allowed) return null
        return host
    }

    fun normalizePort(raw: Int): Int? = raw.takeIf { it in 1..65535 }

    fun normalizePort(raw: String): Int? = raw.trim().toIntOrNull()?.let { normalizePort(it) }

    /** Host part of a URL or bare host[:port][/path], lowercased, no port. */
    fun hostOf(urlOrHost: String): String {
        var s = urlOrHost.trim()
        val schemeEnd = s.indexOf("://")
        if (schemeEnd >= 0) s = s.substring(schemeEnd + 3)
        val at = s.lastIndexOf('@')
        if (at >= 0) s = s.substring(at + 1)
        s = s.substringBefore('/').substringBefore('?').substringBefore('#')
        if (!s.startsWith("[") && s.count { it == ':' } == 1) {
            s = s.substringBefore(':')
        }
        return s.trimEnd('.').trim().lowercase()
    }

    /**
     * True for any `.onion` name (v2 or v3). This is the fail-closed guard:
     * an onion name must never be sent to a local DNS resolver, so it is
     * blocked unless Tor routing is actually applied.
     */
    fun isOnionUrl(urlOrHost: String): Boolean = hostOf(urlOrHost).endsWith(".onion")

    /**
     * True only for syntactically valid onion addresses: a 16-char (v2) or
     * 56-char (v3) base32 label in front of `.onion`.
     */
    fun isValidOnionHost(host: String): Boolean {
        val name = hostOf(host)
        if (!name.endsWith(".onion")) return false
        val label = name.removeSuffix(".onion")
        if (label.length != 16 && label.length != 56) return false
        return label.all { it in 'a'..'z' || it in '2'..'7' }
    }

    /**
     * Schemeless `.onion` input is loaded over http://: onion transport is
     * already encrypted end-to-end by Tor, and many onion services have no
     * TLS certificate, so forcing https would break them.
     */
    fun withOnionScheme(input: String): String {
        val trimmed = input.trim()
        if (trimmed.contains("://")) return trimmed
        return if (isOnionUrl(trimmed)) "http://$trimmed" else trimmed
    }

    /**
     * Validates and normalizes pasted bridge lines. Returns the cleaned
     * multi-line text ("" when cleared), or null when any line is not a
     * plausible `transport host:port fingerprint [options...]` bridge.
     */
    fun normalizeBridgeLines(raw: String): String? {
        val lines = raw.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
        if (lines.isEmpty()) return ""
        if (lines.any { !isPlausibleBridgeLine(it) }) return null
        return lines.joinToString("\n").take(MAX_BRIDGE_LINES_CHARS)
    }

    fun isPlausibleBridgeLine(line: String): Boolean {
        val parts = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.size < 3) return false
        val transport = parts[0].lowercase()
        if (!transport.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }) return false
        // Second field is the bridge endpoint host:port.
        val endpoint = parts[1]
        val colon = endpoint.lastIndexOf(':')
        val host = endpoint.substring(0, colon.coerceAtLeast(0))
        val port = endpoint.substring(colon + 1).toIntOrNull()
        return colon > 0 && host.isNotBlank() && port != null && port in 1..65535
    }

    /** Transport names used by the given bridge lines (first token each). */
    fun bridgeTransports(bridgeLines: String): Set<String> =
        bridgeLines.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                line.split(Regex("\\s+")).firstOrNull()?.lowercase()?.takeIf { it.isNotEmpty() }
            }
            .toSet()

    /** Ready-to-paste torrc for a custom Tor daemon using these bridges. */
    fun torrcSnippet(bridgeLines: String, socksPort: Int, isolatePerSite: Boolean = false): String =
        buildString {
            append("SocksPort ").append(socksPort)
            if (isolatePerSite) append(" IsolateSOCKSAuth")
            append("\n")
            val lines = bridgeLines.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isNotEmpty()) {
                append("UseBridges 1\n")
                lines.forEach { append("Bridge ").append(it).append("\n") }
            } else {
                append("# No bridges saved yet: paste bridge lines in Apex\n")
                append("# Settings > Network engine, or run without bridges.\n")
            }
        }

    // ---- Per-site circuit isolation ----

    private val MULTI_LABEL_SUFFIXES = setOf(
        "co.uk", "org.uk", "ac.uk", "com.au", "net.au", "org.au",
        "co.jp", "com.br", "co.nz", "com.cn", "co.kr", "com.tw",
        "co.in", "com.mx", "com.sg", "com.hk", "co.za", "com.pl", "com.tr"
    )

    /**
     * Registrable domain (eTLD+1, approximated): the identity a site's
     * requests are isolated under. Onion hosts keep their full name, IPs
     * and single labels pass through unchanged.
     */
    fun registrableDomain(urlOrHost: String): String {
        val host = hostOf(urlOrHost)
        if (host.isEmpty()) return host
        if (host.endsWith(".onion")) return host
        if (host.all { it in '0'..'9' || it == '.' }) return host // IPv4 literal
        val labels = host.split('.').filter { it.isNotEmpty() }
        if (labels.size <= 2) return host
        val lastTwo = labels.takeLast(2).joinToString(".")
        return if (lastTwo in MULTI_LABEL_SUFFIXES && labels.size >= 3) {
            labels.takeLast(3).joinToString(".")
        } else {
            lastTwo
        }
    }

    /**
     * Stable per-site SOCKS username for circuit isolation
     * (Tor `IsolateSOCKSAuth` separates circuits by auth identity).
     * The Shield extension's torproxy.js mirrors this algorithm.
     */
    fun isolationUsername(urlOrHost: String): String {
        val root = registrableDomain(urlOrHost).ifBlank { "unknown" }
        var hash = 2166136261L
        for (c in root) {
            hash = hash xor (c.code.toLong() and 0xFF)
            hash = (hash * 16777619L) and 0xFFFFFFFFL
        }
        return "apex-" + hash.toString(36)
    }

    private const val MAX_BRIDGE_LINES_CHARS = 20_000

    /**
     * Gecko TRR (DNS-over-HTTPS) mode: 2 = DoH only, 0 = off. Tor always
     * wins over DoH — DNS must stay inside the proxy, never leak out.
     */
    fun trrMode(dohEnabled: Boolean, torEnabled: Boolean): Int =
        if (dohEnabled && !torEnabled) 2 else 0

    /**
     * Gecko `network.proxy.*` preference lines for the runtime config file.
     * Manual proxy (type 1) + SOCKS5 + remote DNS when Tor is on; type 0
     * (direct, no proxy) when it is off.
     */
    fun geckoProxyPrefs(torEnabled: Boolean, socksHost: String, socksPort: Int): String {
        if (!torEnabled) return "  network.proxy.type: 0\n"
        return buildString {
            append("  network.proxy.type: 1\n")
            append("  network.proxy.socks: \"$socksHost\"\n")
            append("  network.proxy.socks_port: $socksPort\n")
            append("  network.proxy.socks_version: 5\n")
            append("  network.proxy.socks_remote_dns: true\n")
            append("  network.proxy.allow_extensions: false\n")
        }
    }
}
