package com.apex.browser.shields

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import com.apex.browser.data.PreferencesRepository
import com.apex.browser.data.ShieldsStats
import java.net.URI

/**
 * Tracks the content-blocking events reported by GeckoView.
 *
 * GeckoView performs the actual network filtering (Enhanced Tracking
 * Protection); this class only aggregates the results for the Shields UI.
 */
class ShieldsManager(private val preferences: PreferencesRepository) {

    private val initial = ShieldStatsWindow.age(preferences.readShieldsStats(), System.currentTimeMillis())
    private val _stats = mutableStateOf(initial)
    private val buckets = initial.series.toMutableList()
    private val adBuckets = initial.adSeries.toMutableList()
    private var bucketStart = initial.bucketStartedAt
    private var lastPersistedAt = 0L
    val stats: State<ShieldsStats> get() = _stats

    fun onBlocked(uri: String) {
        val host = runCatching { URI(uri).host }.getOrNull().orEmpty()
        val now = System.currentTimeMillis()
        advanceBuckets(now)
        buckets[buckets.lastIndex] = buckets[buckets.lastIndex] + 1
        val isAd = isAdHost(host)
        if (isAd) adBuckets[adBuckets.lastIndex] = adBuckets[adBuckets.lastIndex] + 1

        val current = _stats.value
        _stats.value = (if (isAd) {
            current.copy(
                adsBlocked = ShieldStatsWindow.increment(current.adsBlocked),
                series = buckets.toList(),
                adSeries = adBuckets.toList(),
                bucketStartedAt = bucketStart
            )
        } else {
            current.copy(
                trackersBlocked = ShieldStatsWindow.increment(current.trackersBlocked),
                series = buckets.toList(),
                adSeries = adBuckets.toList(),
                bucketStartedAt = bucketStart
            )
        }).copy(updatedAt = now)
        if (now - lastPersistedAt >= PERSIST_INTERVAL_MS) {
            preferences.saveShieldsStats(_stats.value)
            lastPersistedAt = now
        }
    }

    /**
     * M14: single-owner HTTPS-upgrade counting. Going through the manager
     * (instead of a separate prefs read-modify-write in the VM) keeps the
     * in-memory [stats] and the persisted snapshot from rolling each other
     * back when blocked-tracker writes interleave.
     */
    fun recordHttpsUpgrade() {
        val now = System.currentTimeMillis()
        _stats.value = _stats.value.copy(
            httpsUpgrades = ShieldStatsWindow.increment(_stats.value.httpsUpgrades),
            updatedAt = now
        )
        preferences.saveShieldsStats(_stats.value)
        lastPersistedAt = now
    }

    fun reset() {
        buckets.fill(0)
        adBuckets.fill(0)
        bucketStart = System.currentTimeMillis()
        _stats.value = ShieldsStats(bucketStartedAt = bucketStart, updatedAt = bucketStart)
        preferences.clearShieldsStats()
        lastPersistedAt = bucketStart
    }

    private fun advanceBuckets(now: Long) {
        val elapsedBuckets = ((now - bucketStart) / BUCKET_DURATION_MS).toInt()
        if (elapsedBuckets <= 0) return
        if (elapsedBuckets >= BUCKET_COUNT) {
            buckets.fill(0)
            adBuckets.fill(0)
        } else repeat(elapsedBuckets) {
            buckets.removeAt(0)
            buckets.add(0)
            adBuckets.removeAt(0)
            adBuckets.add(0)
        }
        bucketStart += elapsedBuckets * BUCKET_DURATION_MS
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

    private companion object {
        const val BUCKET_COUNT = ShieldStatsWindow.BUCKET_COUNT
        const val BUCKET_DURATION_MS = ShieldStatsWindow.BUCKET_MS
        const val PERSIST_INTERVAL_MS = 30_000L
    }
}
