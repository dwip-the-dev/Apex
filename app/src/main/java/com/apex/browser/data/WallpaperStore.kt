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
import java.net.URL
import kotlin.math.max

/**
 * Random Unsplash home wallpapers, fetched from the Unsplash CDN and cached
 * on disk. Images are decoded downsampled to keep memory bounded, and only
 * the two most recent bitmaps are held in memory. When a fetch fails the UI
 * falls back to a bundled wallpaper, so the home page always has art behind
 * it, including offline.
 */
class WallpaperStore(private val cacheDir: File) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bitmaps = mutableStateMapOf<Int, ImageBitmap>()
    private val inFlight = mutableSetOf<Int>()

    init {
        runCatching {
            if (!cacheDir.exists()) cacheDir.mkdirs()
        }
        scope.launch { prune() }
    }

    /** Null until resolved; the UI shows a bundled fallback meanwhile. */
    fun image(index: Int): ImageBitmap? {
        val normalized = normalize(index)
        bitmaps[normalized]?.let { return it }
        if (normalized in inFlight) return null
        val cached = cachedFile(normalized)
        if (cached.exists() && cached.length() > 0) {
            inFlight += normalized
            scope.launch {
                try {
                    val decoded = withContext(Dispatchers.IO) {
                        runCatching { decodeSampled(cached.readBytes()) }.getOrNull()
                    }
                    if (decoded != null) {
                        publish(normalized, decoded)
                        withContext(Dispatchers.IO) {
                            runCatching { cached.setLastModified(System.currentTimeMillis()) }
                        }
                    } else {
                        withContext(Dispatchers.IO) { runCatching { cached.delete() } }
                        fetchAndPublish(normalized)
                    }
                } finally {
                    withContext(Dispatchers.Main) { inFlight.remove(normalized) }
                }
            }
            return null
        }
        fetchInBackground(normalized)
        return null
    }

    private fun fetchInBackground(index: Int) {
        if (!inFlight.add(index)) return
        scope.launch {
            try {
                fetchAndPublish(index)
            } finally {
                withContext(Dispatchers.Main) { inFlight.remove(index) }
            }
        }
    }

    private suspend fun fetchAndPublish(index: Int) {
        val bytes = fetch(WALLPAPER_URLS[index]) ?: return
        val decoded = withContext(Dispatchers.IO) { decodeSampled(bytes) } ?: return
        withContext(Dispatchers.IO) {
            runCatching { cachedFile(index).writeBytes(bytes) }
        }
        publish(index, decoded)
    }

    private suspend fun publish(index: Int, bitmap: ImageBitmap) {
        withContext(Dispatchers.Main) {
            bitmaps[index] = bitmap
            while (bitmaps.size > MAX_MEMORY_BITMAPS) {
                val oldest = bitmaps.keys.firstOrNull { it != index } ?: break
                bitmaps.remove(oldest)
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
            if (connection.contentLengthLong > MAX_IMAGE_BYTES) return@runCatching null
            connection.inputStream.use { stream ->
                val buffer = ByteArray(MAX_IMAGE_BYTES)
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

    private fun decodeSampled(bytes: ByteArray): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        val longest = max(bounds.outWidth, bounds.outHeight)
        while (longest / (sampleSize * 2) >= MAX_DECODED_DIMENSION) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }

    private suspend fun prune() = withContext(Dispatchers.IO) {
        runCatching {
            val files = cacheDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
            files.drop(MAX_CACHED_FILES).forEach { it.delete() }
        }
    }

    private fun cachedFile(index: Int): File = File(cacheDir, "wallpaper_$index.img")

    private fun normalize(index: Int): Int =
        floorMod(index, WALLPAPER_URLS.size)

    private fun floorMod(value: Int, modulo: Int): Int {
        val result = value % modulo
        return if (result < 0) result + modulo else result
    }

    companion object {
        val WALLPAPER_URLS: List<String> = listOf(
            "1506905925346-21bda4d32df4",
            "1469474968028-56623f02e42e",
            "1441974231531-c6227db76b6e",
            "1470071459604-3b5ec3a7fe05",
            "1519681393784-d120267933ba",
            "1501785888041-af3ef285b470",
            "1472214103451-9374bd1c798e",
            "1507525428034-b723cf961d3e",
            "1518837695005-2083093ee35b",
            "1439405326854-014607f694d7",
            "1493246507139-91e80dad9974",
            "1476514525535-07fb3b4ae5f1",
            "1500530855697-b586d89ba3ee",
            "1499002238440-d264edd596ec",
            "1518495973542-4542c06a5843",
            "1447752875215-b2761acb3c5d",
            "1433086966358-54859d0ed716",
            "1501594907352-04cda38ebc29",
            "1483728642387-6c3bdd6c93e5",
            "1454496522488-7a8e488e8606",
            "1465146344425-f00d5f5c8f07",
            "1470252649378-9c29740c9fa8",
            "1419242902214-272b3f66ee7a",
            "1531366936337-7c912a4589a7"
        ).map { id -> "https://images.unsplash.com/photo-$id?auto=format&fit=crop&w=1440&q=80" }

        val WALLPAPER_COUNT: Int = WALLPAPER_URLS.size

        private const val TIMEOUT_MS = 10_000
        private const val MAX_IMAGE_BYTES = 4 * 1024 * 1024
        private const val MAX_DECODED_DIMENSION = 1600
        private const val MAX_MEMORY_BITMAPS = 2
        private const val MAX_CACHED_FILES = 36
        private const val USER_AGENT =
            "Mozilla/5.0 (Android 14; Mobile; rv:126.0) Gecko/126.0 Firefox/126.0"
    }
}
