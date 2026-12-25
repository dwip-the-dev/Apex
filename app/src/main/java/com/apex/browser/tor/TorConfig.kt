package com.apex.browser.tor

import java.text.Normalizer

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
            .substringBefore('\\')
        if (host.startsWith("[")) {
            // Bracketed IPv6 literal: "[::1]" or "[::1]:9050" -> "::1".
            // Unbalanced brackets (or junk after ']') are rejected.
            val close = host.indexOf(']')
            if (close < 0) return null
            val inside = host.substring(1, close)
            val rest = host.substring(close + 1)
            if (rest.isNotEmpty() && !rest.startsWith(":")) return null
            if (inside.isEmpty()) return null
            host = inside
        } else {
            if (host.contains('[') || host.contains(']')) return null
            // Strip a trailing :port (the port is configured separately).
            // Multiple colons mean a bare IPv6 literal, which is kept whole.
            if (host.count { it == ':' } == 1) {
                host = host.substringBefore(':')
            }
        }
        host = host.trimEnd('.')
        if (host.isEmpty() || host.length > 253) return null
        if (host.any { it.isWhitespace() }) return null
        val allowed = host.all { c ->
            c in 'a'..'z' || c in '0'..'9' || c == '.' || c == '-' || c == '_' || c == ':'
        }
        if (!allowed) return null
        return host
    }

    fun normalizePort(raw: Int): Int? = raw.takeIf { it in 1..65535 }

    fun normalizePort(raw: String): Int? = raw.trim().toIntOrNull()?.let { normalizePort(it) }

    /** Host part of a URL or bare host[:port][/path], lowercased, no port. */
    fun hostOf(urlOrHost: String): String {
        var s = urlOrHost.trim()
        // Strip a scheme separator ("https://", backslash variants such
        // as "https:\\", or a protocol-relative leading "//").
        val schemeColon = s.indexOf(':')
        if (schemeColon > 0 &&
            (s.getOrNull(schemeColon + 1) == '/' || s.getOrNull(schemeColon + 1) == '\\')
        ) {
            var start = schemeColon + 1
            while (start < s.length && (s[start] == '/' || s[start] == '\\')) start++
            s = s.substring(start)
        } else if (s.startsWith("//") || s.startsWith("\\\\")) {
            s = s.dropWhile { it == '/' || it == '\\' }
        }
        // Isolate the authority FIRST: strip path/query/fragment (and
        // backslash, which browsers treat as a path separator) before
        // looking for '@'. Otherwise an '@' in the path/query/fragment
        // (e.g. "https://example.com/@x.onion") would be mistaken for
        // userinfo and make the real host look like an onion name (or
        // hide a real onion host behind a fake one).
        s = s.substringBefore('/').substringBefore('\\')
            .substringBefore('?').substringBefore('#')
        val at = s.lastIndexOf('@')
        if (at >= 0) s = s.substring(at + 1)
        if (s.startsWith("[")) {
            val close = s.indexOf(']')
            if (close >= 0) s = s.substring(1, close)
        } else if (s.count { it == ':' } == 1) {
            s = s.substringBefore(':')
        }
        // Normalize label separators other resolvers accept: percent-encoded
        // dots (%2E, any case) and the Unicode full stops U+3002/U+FF0E.
        // Decoding here keeps the fail-closed .onion check from being
        // bypassed with an encoded dot, e.g. "abc%2Eonion".
        // NFKC maps fullwidth/compatibility forms (e.g. fullwidth letters
        // in "abc.ｏｎｉｏｎ" and halfwidth stop U+FF61 → U+3002) to their
        // ASCII equivalents, matching Gecko's domain-to-ASCII before it
        // resolves a name. It runs BEFORE the separator replacement because
        // NFKC produces U+3002 from U+FF61; otherwise "abc｡onion" would
        // slip past the .onion guard and reach the local resolver.
        s = Normalizer.normalize(s, Normalizer.Form.NFKC)
        s = s.replace('。', '.').replace('．', '.') // U+3002, U+FF0E
        // Percent-decode host-safe sequences: Gecko percent-decodes the
        // host before DNS, so "%61bc.onion", "abc.onio%6E" and even a
        // percent-encoded Unicode separator (%EF%BD%A1 = U+FF61 → "｡")
        // are onion names to it. Each run of %XX bytes is decoded as UTF-8
        // and NFKC-normalized; the result is accepted only when it is a
        // plain ASCII host label (letters/digits/dot/hyphen/underscore),
        // so reserved characters (%2F etc.) stay encoded.
        s = Regex("(%[0-9A-Fa-f]{2})+").replace(s) { match ->
            val seq = match.value
            val bytes = ByteArray(seq.length / 3) { i ->
                seq.substring(i * 3 + 1, i * 3 + 3).toInt(16).toByte()
            }
            val decoded = runCatching { String(bytes, Charsets.UTF_8) }.getOrNull()
                ?: return@replace match.value
            val normalized = Normalizer.normalize(decoded, Normalizer.Form.NFKC)
                .replace('。', '.').replace('．', '.').lowercase()
            if (normalized.isNotEmpty() && normalized.all { ch ->
                    ch in 'a'..'z' || ch in '0'..'9' ||
                        ch == '.' || ch == '-' || ch == '_'
                }
            ) {
                normalized
            } else {
                match.value
            }
        }
        // Percent-decoding can reveal Unicode separators (e.g. %EF%BD%A1 is
        // U+FF61): normalize once more so an encoded dot cannot hide an
        // .onion name either.
        s = Normalizer.normalize(s, Normalizer.Form.NFKC)
            .replace('。', '.').replace('．', '.')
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
        // Reject (never silently truncate) oversize bridge blobs.
        val joined = lines.joinToString("\n")
        if (joined.length > MAX_BRIDGE_LINES_CHARS) return null
        return joined
    }

    fun isPlausibleBridgeLine(line: String): Boolean {
        val parts = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.size < 3) return false
        val transport = parts[0].lowercase()
        // '_' is allowed so established transport names such as
        // "meek_lite" validate; the token still cannot contain
        // whitespace or torrc metacharacters.
        if (!transport.all {
                it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_'
            }
        ) return false
        // Third field is the bridge fingerprint/key; real lines carry a
        // long token there, so a short one is not a plausible bridge.
        if (parts[2].length < 16) return false
        // Second field is the bridge endpoint host:port.
        val endpoint = parts[1]
        val host: String
        val portText: String
        if (endpoint.startsWith("[")) {
            val close = endpoint.indexOf(']')
            if (close < 0) return false
            host = endpoint.substring(0, close + 1)
            val rest = endpoint.substring(close + 1)
            if (!rest.startsWith(":")) return false
            portText = rest.substring(1)
        } else {
            val colon = endpoint.lastIndexOf(':')
            if (colon <= 0) return false
            host = endpoint.substring(0, colon)
            portText = endpoint.substring(colon + 1)
        }
        val hostOk = if (host.startsWith("[")) {
            val inside = host.removeSurrounding("[", "]")
            inside.isNotEmpty() && inside.all { c ->
                c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' ||
                    c == ':' || c == '.' || c == '-' || c == '_'
            }
        } else {
            host.isNotBlank() && host.all { c ->
                c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' ||
                    c == '.' || c == '-' || c == '_'
            }
        }
        // A bare (unbracketed) host with stray colons is not a host token.
        if (!host.startsWith("[") && host.contains(':')) return false
        val port = portText.toIntOrNull()
        return hostOk && port != null && port in 1..65535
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
            val lines = bridgeLines.lines().map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
            if (lines.isNotEmpty()) {
                append("# Bridges need their transport binary installed and a\n")
                append("# ClientTransportPlugin <name> exec <path> line (obfs4proxy /\n")
                append("# snowflake-client). Apex's built-in tor installs these;\n")
                append("# a custom daemon needs them provided separately.\n")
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
        "co.in", "com.mx", "com.sg", "com.hk", "co.za", "com.pl", "com.tr",
        "gov.uk",
        // Public-suffix hosting domains: each project site is its own site.
        "github.io", "gitlab.io", "netlify.app", "vercel.app", "pages.dev"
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
        // YAML-escape the host for its double-quoted slot (backslash first,
        // then quotes and line breaks): a raw newline in the host would
        // terminate the quoted scalar and let the rest of the string be
        // parsed as further preferences (e.g. re-enabling direct
        // failover) instead of as part of the proxy host.
        val escapedHost = socksHost.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t")
        return buildString {
            append("  network.proxy.type: 1\n")
            append("  network.proxy.socks: \"$escapedHost\"\n")
            append("  network.proxy.socks_port: $socksPort\n")
            append("  network.proxy.socks_version: 5\n")
            append("  network.proxy.socks_remote_dns: true\n")
            // Extensions (the Shield torproxy) must be allowed to set the
            // per-site proxy; false here would kill extension proxying.
            append("  network.proxy.allow_extensions: true\n")
            append("  network.proxy.socks5_remote_dns: true\n")
            // Fail closed: GeckoView's default (network.proxy.failover_direct:
            // true) silently falls back to DIRECT when the SOCKS endpoint
            // is unreachable — verified on-device with tor stopped.
            append("  network.proxy.failover_direct: false\n")
            // HTTP/3 (QUIC) is UDP: it cannot traverse the TCP SOCKS
            // proxy, so Gecko would send it directly from the real IP.
            // Disabling it keeps every page load on the Tor route.
            append("  network.http.http3.enable: false\n")
            // WebRTC must not leak the real IP around the proxy.
            append("  media.peerconnection.ice.proxy_only: true\n")
            append("  media.peerconnection.ice.default_address_only: true\n")
            append("  network.connectivity-service.enabled: false\n")
        }
    }
}
