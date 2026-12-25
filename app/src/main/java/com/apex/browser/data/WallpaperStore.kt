package com.apex.browser.data

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import kotlin.math.max
import kotlin.random.Random

/**
 * Unlimited random home wallpapers from Pexels.
 *
 * Each seed deterministically derives a search query, page and photo index,
 * so revisiting a seed shows the same photo, while new random seeds keep
 * drawing from Pexels' full library instead of a fixed bundled set. The key
 * arrives via BuildConfig (CI secret / local gradle property); it is never
 * stored in source control. Without a key — or if Pexels fails — a seeded
 * Picsum URL keeps the home page random and working offline-first via the
 * bundled fallback in the UI.
 */
class WallpaperStore(
    private val cacheDir: File,
    private val apiKey: String
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bitmaps = mutableStateMapOf<Int, ImageBitmap>()
    private val credits = mutableStateMapOf<Int, String>()
    // M15: thread-safe in-flight set + session negative cache of failures.
    private val inFlight: MutableSet<Int> =
        Collections.synchronizedSet(mutableSetOf<Int>())
    private val failedAt: MutableMap<Int, Long> =
        Collections.synchronizedMap(mutableMapOf<Int, Long>())

    init {
        runCatching {
            if (!cacheDir.exists()) cacheDir.mkdirs()
        }
        scope.launch { prune() }
    }

    /**
     * Null until resolved; the UI shows a bundled fallback meanwhile.
     * [suppressRemoteFetch] (private tab / Tor routing, threaded from
     * BrowserScreen) allows memory/disk cache hits only — starting a
     * Pexels/Picsum fetch for a private tab or under Tor would be a direct
     * network request outside Gecko (C1c).
     */
    fun image(seed: Int, suppressRemoteFetch: Boolean = false): ImageBitmap? {
        bitmaps[seed]?.let { return it }
        if (seed in inFlight) return null
        if (recentlyFailed(seed)) return null
        val cached = cachedFile(seed)
        if (cached.exists() && cached.length() > 0) {
            inFlight += seed
            scope.launch {
                try {
                    val decoded = withContext(Dispatchers.IO) {
                        runCatching { decodeSampled(cached.readBytes()) }.getOrNull()
                    }
                    if (decoded != null) {
                        publish(seed, decoded, credit = null)
                        withContext(Dispatchers.IO) {
                            runCatching { cached.setLastModified(System.currentTimeMillis()) }
                        }
                    } else {
                        withContext(Dispatchers.IO) { runCatching { cached.delete() } }
                        if (!suppressRemoteFetch) fetchAndPublish(seed)
                    }
                } finally {
                    withContext(Dispatchers.Main) { inFlight.remove(seed) }
                }
            }
            return null
        }
        if (!suppressRemoteFetch) fetchInBackground(seed)
        return null
    }

    fun credit(seed: Int): String? = credits[seed]

    private fun recentlyFailed(seed: Int): Boolean {
        val at = failedAt[seed] ?: return false
        return System.currentTimeMillis() - at < NEGATIVE_CACHE_TTL_MS
    }

    private fun fetchInBackground(seed: Int) {
        if (recentlyFailed(seed)) return
        if (!inFlight.add(seed)) return
        scope.launch {
            try {
                fetchAndPublish(seed)
            } finally {
                withContext(Dispatchers.Main) { inFlight.remove(seed) }
            }
        }
    }

    private suspend fun fetchAndPublish(seed: Int) {
        val pexels = if (apiKey.isNotBlank()) fetchPexelsPhoto(seed) else null
        val url = pexels?.first ?: fallbackUrl(seed)
        var fetchedBytes = fetchBytes(url)
        if (fetchedBytes == null && pexels != null) {
            fetchedBytes = fetchBytes(fallbackUrl(seed))
        }
        val bytes = fetchedBytes ?: run {
            failedAt[seed] = System.currentTimeMillis()
            return
        }
        val decoded = withContext(Dispatchers.IO) {
            // A hostile or corrupt image must never crash the app: decode
            // failures (OOM/IllegalArgument) fall back to the plain seed.
            runCatching { decodeSampled(bytes) }.getOrNull()
        } ?: run {
            failedAt[seed] = System.currentTimeMillis()
            return
        }
        failedAt.remove(seed)
        withContext(Dispatchers.IO) {
            runCatching { cachedFile(seed).writeBytes(bytes) }
        }
        publish(seed, decoded, credit = pexels?.second)
    }

    private suspend fun publish(seed: Int, bitmap: ImageBitmap, credit: String?) {
        withContext(Dispatchers.Main) {
            bitmaps[seed] = bitmap
            if (!credit.isNullOrBlank()) credits[seed] = credit
            while (bitmaps.size > MAX_MEMORY_BITMAPS) {
                val oldest = bitmaps.keys.firstOrNull { it != seed } ?: break
                bitmaps.remove(oldest)
                credits.remove(oldest)
            }
        }
    }

    /** Returns the photo image URL and photographer name for [seed]. */
    private fun fetchPexelsPhoto(seed: Int): Pair<String, String>? {
        val random = Random(seed.toLong())
        repeat(3) {
            val query = QUERIES[random.nextInt(QUERIES.size)]
            val page = 1 + random.nextInt(MAX_PAGE)
            val apiUrl = "https://api.pexels.com/v1/search?query=${Uri.encode(query)}" +
                "&orientation=portrait&per_page=80&page=$page"
            val text = fetchText(apiUrl) ?: return null
            val photos = runCatching { JSONObject(text).optJSONArray("photos") }.getOrNull()
            if (photos != null && photos.length() > 0) {
                val photo = photos.optJSONObject(random.nextInt(photos.length())) ?: return@repeat
                val src = photo.optJSONObject("src") ?: return@repeat
                val imageUrl = listOf("portrait", "large2x", "large", "original")
                    .firstNotNullOfOrNull { key ->
                        src.optString(key).takeIf { it.isNotBlank() }
                    } ?: return@repeat
                val photographer = photo.optString("photographer").takeIf { it.isNotBlank() }
                return imageUrl to (photographer ?: "Pexels")
            }
        }
        return null
    }

    private fun fallbackUrl(seed: Int): String =
        "https://picsum.photos/seed/apex-$seed/1440/2560"

    private fun fetchText(url: String): String? = runCatching {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Authorization", apiKey)
        connection.setRequestProperty("Accept", "application/json")
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
            connection.inputStream.use { stream ->
                val buffer = ByteArray(MAX_TEXT_BYTES)
                var read = 0
                while (read < buffer.size) {
                    val count = stream.read(buffer, read, buffer.size - read)
                    if (count < 0) break
                    if (count == 0) continue
                    read += count
                }
                // L23: full buffer may be truncation — probe one more byte.
                if (read == buffer.size && stream.read() != -1) {
                    return@runCatching null
                }
                String(buffer, 0, read, Charsets.UTF_8)
            }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private fun fetchBytes(url: String): ByteArray? = runCatching {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Accept", "image/*")
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
            if (connection.contentLengthLong > MAX_IMAGE_BYTES) return@runCatching null
            connection.inputStream.use { stream ->
                val buffer = ByteArray(MAX_IMAGE_BYTES)
                var read = 0
                while (read < buffer.size) {
                    val count = stream.read(buffer, read, buffer.size - read)
                    if (count < 0) break
                    if (count == 0) continue
                    read += count
                }
                if (read == buffer.size && stream.read() != -1) {
                    return@runCatching null
                }
                buffer.copyOf(read)
            }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private fun decodeSampled(bytes: ByteArray): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        // Reject absurd headers outright so the sample loop cannot overflow.
        if (bounds.outWidth > MAX_DECODE_DIMENSION || bounds.outHeight > MAX_DECODE_DIMENSION) {
            return null
        }
        var sampleSize = 1
        val longest = max(bounds.outWidth, bounds.outHeight)
        while (longest / (sampleSize * 2) >= MAX_DECODED_DIMENSION) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }

    private suspend fun prune() = withContext(Dispatchers.IO) {
        runCatching {
            val files = cacheDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
            files.drop(MAX_CACHED_FILES).forEach { it.delete() }
        }
    }

    private fun cachedFile(seed: Int): File =
        File(cacheDir, "wallpaper_${seed.toUInt()}.img")

    companion object {
        private val QUERIES = listOf(
            "nature landscape",
            "mountains",
            "ocean beach",
            "forest",
            "desert",
            "waterfall",
            "sunset sky",
            "city night",
            "snow mountains",
            "lake reflection",
            "dark moody nature",
            "wildflowers field"
        )
        private const val MAX_PAGE = 400
        private const val TIMEOUT_MS = 10_000
        private const val MAX_TEXT_BYTES = 1024 * 1024
        private const val MAX_IMAGE_BYTES = 6 * 1024 * 1024
        private const val MAX_DECODED_DIMENSION = 1600
        private const val MAX_DECODE_DIMENSION = 8192
        private const val MAX_MEMORY_BITMAPS = 2
        private const val MAX_CACHED_FILES = 48
        private const val NEGATIVE_CACHE_TTL_MS = 15 * 60 * 1000L
        private const val USER_AGENT =
            "Mozilla/5.0 (Android 14; Mobile; rv:161.0) Gecko/161.0 Firefox/161.0"
    }
}
