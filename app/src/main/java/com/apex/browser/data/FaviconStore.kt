package com.apex.browser.data

import android.graphics.BitmapFactory
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Collections

/**
 * Small on-disk favicon cache.
 *
 * GeckoView has no page-icon API, so the icon is fetched from the site itself
 * (declared icon when the page reports one, otherwise /favicon.ico), decoded
 * once, and kept in memory plus a bounded private-storage cache.
 */
class FaviconStore(private val cacheDir: File) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val icons = mutableStateMapOf<String, ImageBitmap>()
    // M15: thread-safe in-flight set + session negative cache of failures.
    private val inFlight: MutableSet<String> =
        Collections.synchronizedSet(mutableSetOf<String>())
    private val failedAt: MutableMap<String, Long> =
        Collections.synchronizedMap(mutableMapOf<String, Long>())

    /**
     * Runtime gate consulted before any direct network fetch: while Tor
     * routing is applied no favicon may be fetched outside the proxy (a
     * direct connection would leak the real IP and the visited host).
     * Wired by the view model to `tor.routingApplied()`.
     */
    @Volatile
    private var networkGate: () -> Boolean = { false }

    fun setNetworkGate(gate: () -> Boolean) {
        networkGate = gate
    }

    private fun directFetchAllowed(): Boolean = !networkGate()

    init {
        runCatching {
            if (!cacheDir.exists()) cacheDir.mkdirs()
        }
        scope.launch { prune() }
    }

    /**
     * Null until resolved; the UI shows a letter fallback meanwhile.
     * .onion hosts are never fetched (C1/C5: a direct HTTPS favicon fetch
     * would leak the onion name to local DNS / bypass Tor). For a private
     * tab ([isPrivate]) only an already-decoded in-memory icon is returned —
     * no network or disk fetch is started on its behalf.
     */
    fun icon(url: String, isPrivate: Boolean = false): ImageBitmap? {
        val host = hostOf(url) ?: return null
        if (host.endsWith(".onion")) return null
        icons[host]?.let { return it }
        if (isPrivate || !directFetchAllowed()) return null
        if (recentlyFailed(host)) return null
        if (host in inFlight) return null
        val cached = cachedFile(host)
        if (cached.exists() && cached.length() > 0) {
            inFlight += host
            scope.launch {
                var decoded: ImageBitmap? = null
                try {
                    decoded = withContext(Dispatchers.IO) {
                        runCatching { decode(cached.readBytes()) }.getOrNull()
                    }
                    val ready = decoded
                    if (ready != null) {
                        withContext(Dispatchers.Main) { icons[host] = ready }
                        withContext(Dispatchers.IO) {
                            runCatching { cached.setLastModified(System.currentTimeMillis()) }
                        }
                    } else {
                        withContext(Dispatchers.IO) { runCatching { cached.delete() } }
                    }
                } finally {
                    withContext(Dispatchers.Main) { inFlight.remove(host) }
                }
                if (decoded == null) request(host)
            }
            return null
        }
        request(host)
        return null
    }

    fun rememberDeclaredIcon(url: String, iconUrl: String) {
        val host = hostOf(url) ?: return
        if (host.endsWith(".onion")) return
        if (!directFetchAllowed()) return
        if (icons.containsKey(host)) return
        request(host, preferredIconUrl = normalizeIconUrl(iconUrl))
    }

    private fun recentlyFailed(host: String): Boolean {
        val at = failedAt[host] ?: return false
        return System.currentTimeMillis() - at < NEGATIVE_CACHE_TTL_MS
    }

    private fun request(host: String, preferredIconUrl: String? = null) {
        if (host.endsWith(".onion")) return
        if (!directFetchAllowed()) return
        if (recentlyFailed(host)) return
        if (!inFlight.add(host)) return
        scope.launch {
            try {
                val bytes = preferredIconUrl?.let { fetch(it) }
                    ?: fetch("https://$host/favicon.ico")
                val decoded = bytes?.let { withContext(Dispatchers.IO) { decode(it) } }
                if (decoded != null) {
                    failedAt.remove(host)
                    val file = cachedFile(host)
                    withContext(Dispatchers.IO) { runCatching { file.writeBytes(bytes) } }
                    withContext(Dispatchers.Main) {
                        // Bound the in-memory map so a long session cannot
                        // retain an unbounded number of bitmaps.
                        while (icons.size >= MAX_MEMORY_ICONS) {
                            val oldest = icons.keys.firstOrNull() ?: break
                            icons.remove(oldest)
                        }
                        icons[host] = decoded
                    }
                } else {
                    // M15: negative-cache so a dead host is not refetched on
                    // every recomposition for the rest of the session window.
                    failedAt[host] = System.currentTimeMillis()
                }
            } finally {
                withContext(Dispatchers.Main) { inFlight.remove(host) }
            }
        }
    }

    private fun fetch(initialUrl: String): ByteArray? = runCatching {
        if (!directFetchAllowed()) return@runCatching null
        var current = initialUrl
        for (hop in 0..MAX_REDIRECTS) {
            // Defense in depth: never open a direct connection to an onion
            // name or a non-web scheme, even via a page-declared icon URL or
            // a redirect hop.
            val parsed = runCatching { URI(current) }.getOrNull() ?: return@runCatching null
            val scheme = parsed.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") return@runCatching null
            if (parsed.host?.lowercase()?.endsWith(".onion") == true) return@runCatching null
            val connection = URL(current).openConnection() as HttpURLConnection
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept", "image/*")
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location") ?: return@runCatching null
                    current = runCatching { URI(current).resolve(location).toString() }
                        .getOrNull() ?: return@runCatching null
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK) return@runCatching null
                return@runCatching readIcon(connection)
            } finally {
                connection.disconnect()
            }
        }
        null
    }.getOrNull()

    private fun readIcon(connection: HttpURLConnection): ByteArray? {
            if (connection.contentLengthLong > MAX_ICON_BYTES) return null
            return connection.inputStream.use { stream ->
                val buffer = ByteArray(MAX_ICON_BYTES)
                var read = 0
                while (read < buffer.size) {
                    val count = stream.read(buffer, read, buffer.size - read)
                    if (count < 0) break
                    if (count == 0) continue
                    read += count
                }
                // L23: a completely full buffer may mean truncation — probe
                // for one more byte; more data means reject, not a torn icon.
                if (read == buffer.size && stream.read() != -1) {
                    return null
                }
                buffer.copyOf(read)
            }
    }

    // H9: bound the decode — reject oversized images outright and sample
    // down so a favicon can never allocate a full-size bitmap.
    private fun decode(bytes: ByteArray): ImageBitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        if (bounds.outWidth > MAX_DECODE_DIMENSION ||
            bounds.outHeight > MAX_DECODE_DIMENSION
        ) {
            return@runCatching null
        }
        var sampleSize = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / sampleSize > TARGET_DECODE_DIMENSION) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }.getOrNull()

    private suspend fun prune() = withContext(Dispatchers.IO) {
        runCatching {
            val files = cacheDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
            files.drop(MAX_CACHED_ICONS).forEach { it.delete() }
        }
    }

    private fun cachedFile(host: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(host.toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(32)
        return File(cacheDir, "$digest.icon")
    }

    private fun hostOf(url: String): String? = runCatching {
        URI(url).host?.takeIf { it.isNotBlank() }?.lowercase()
    }.getOrNull()

    private fun normalizeIconUrl(iconUrl: String): String? = runCatching {
        val parsed = URI(iconUrl)
        if (parsed.isAbsolute) iconUrl else null
    }.getOrNull()

    private companion object {
        const val TIMEOUT_MS = 6_000
        const val MAX_ICON_BYTES = 160 * 1024
        const val MAX_CACHED_ICONS = 120
        const val MAX_DECODE_DIMENSION = 512
        const val TARGET_DECODE_DIMENSION = 64
        const val NEGATIVE_CACHE_TTL_MS = 15 * 60 * 1000L
        const val MAX_MEMORY_ICONS = 96
        const val MAX_REDIRECTS = 3
        const val USER_AGENT =
            "Mozilla/5.0 (Android 14; Mobile; rv:126.0) Gecko/126.0 Firefox/126.0"
    }
}
