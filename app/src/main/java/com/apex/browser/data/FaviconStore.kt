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
    private val inFlight = mutableSetOf<String>()

    init {
        runCatching {
            if (!cacheDir.exists()) cacheDir.mkdirs()
        }
        scope.launch { prune() }
    }

    /** Null until resolved; the UI shows a letter fallback meanwhile. */
    fun icon(url: String): ImageBitmap? {
        val host = hostOf(url) ?: return null
        icons[host]?.let { return it }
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
        if (icons.containsKey(host)) return
        request(host, preferredIconUrl = normalizeIconUrl(iconUrl))
    }

    private fun request(host: String, preferredIconUrl: String? = null) {
        if (!inFlight.add(host)) return
        scope.launch {
            try {
                val bytes = preferredIconUrl?.let { fetch(it) }
                    ?: fetch("https://$host/favicon.ico")
                val decoded = bytes?.let { withContext(Dispatchers.IO) { decode(it) } }
                if (decoded != null) {
                    val file = cachedFile(host)
                    withContext(Dispatchers.IO) { runCatching { file.writeBytes(bytes) } }
                    withContext(Dispatchers.Main) { icons[host] = decoded }
                }
            } finally {
                withContext(Dispatchers.Main) { inFlight.remove(host) }
            }
        }
    }

    private fun fetch(url: String): ByteArray? = runCatching {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Accept", "image/*")
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
            if (connection.contentLengthLong > MAX_ICON_BYTES) return@runCatching null
            connection.inputStream.use { stream ->
                val buffer = ByteArray(MAX_ICON_BYTES)
                var read = 0
                while (read < buffer.size) {
                    val count = stream.read(buffer, read, buffer.size - read)
                    if (count <= 0) break
                    read += count
                }
                buffer.copyOf(read)
            }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private fun decode(bytes: ByteArray): ImageBitmap? = runCatching {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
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
        const val USER_AGENT =
            "Mozilla/5.0 (Android 14; Mobile; rv:126.0) Gecko/126.0 Firefox/126.0"
    }
}
