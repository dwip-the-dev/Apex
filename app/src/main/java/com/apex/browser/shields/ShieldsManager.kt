package com.apex.browser.shields

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import com.apex.browser.data.ShieldsStats
import java.net.URI

/**
 * Tracks the content-blocking events reported by GeckoView.
 *
 * GeckoView performs the actual network filtering (Enhanced Tracking
 * Protection); this class only aggregates the results for the Shields UI.
 */
class ShieldsManager {

    private val _stats = mutableStateOf(ShieldsStats())
    private val buckets = MutableList(24) { 0 }
    private var bucketStart = System.currentTimeMillis()
    val stats: State<ShieldsStats> get() = _stats

    fun onBlocked(uri: String) {
        val host = runCatching { URI(uri).host }.getOrNull().orEmpty()
        val now = System.currentTimeMillis()
        if (now - bucketStart >= 15_000L) {
            buckets.removeAt(0)
            buckets.add(0)
            bucketStart = now
        }
        buckets[buckets.lastIndex] = buckets[buckets.lastIndex] + 1

        val current = _stats.value
        _stats.value = if (isAdHost(host)) {
            current.copy(
                adsBlocked = current.adsBlocked + 1,
                series = buckets.toList()
            )
        } else {
            current.copy(
                trackersBlocked = current.trackersBlocked + 1,
                series = buckets.toList()
            )
        }
    }

    fun reset() {
        buckets.fill(0)
        bucketStart = System.currentTimeMillis()
        _stats.value = ShieldsStats()
    }

    private fun isAdHost(host: String): Boolean {
        val value = host.lowercase()
        return value.contains("doubleclick") ||
            value.contains("googlesyndication") ||
            value.contains("adservice") ||
            value.contains("adsystem") ||
            value.contains("adnxs") ||
            value.contains("criteo") ||
            value.contains("taboola") ||
            value.contains("outbrain")
    }
}
