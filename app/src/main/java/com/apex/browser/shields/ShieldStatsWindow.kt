package com.apex.browser.shields

import com.apex.browser.data.ShieldsStats

/** Pure rolling-window policy for the local privacy dashboard. */
internal object ShieldStatsWindow {
    const val BUCKET_COUNT = 24
    const val BUCKET_MS = 15 * 60 * 1000L
    const val WINDOW_MS = BUCKET_COUNT * BUCKET_MS

    fun age(stats: ShieldsStats, now: Long): ShieldsStats {
        val series = normalize(stats.series)
        val timestampInvalid = stats.bucketStartedAt <= 0L || stats.updatedAt <= 0L ||
            now < stats.updatedAt || now < stats.bucketStartedAt
        val expired = !timestampInvalid && now - stats.updatedAt >= WINDOW_MS
        if (timestampInvalid || expired) {
            return normalized(stats.copy(
                series = List(BUCKET_COUNT) { 0 },
                adSeries = List(BUCKET_COUNT) { 0 },
                bucketStartedAt = now,
                updatedAt = now
            ))
        }

        val elapsed = ((now - stats.bucketStartedAt) / BUCKET_MS).coerceAtLeast(0L)
        val agedSeries = shift(series, elapsed)
        val agedAds = shift(normalize(stats.adSeries), elapsed)
        val normalizedStart = stats.bucketStartedAt + elapsed * BUCKET_MS
        return normalized(stats.copy(
            series = agedSeries,
            adSeries = agedAds,
            bucketStartedAt = normalizedStart
        ))
    }

    private fun shift(series: List<Int>, elapsed: Long): List<Int> = when {
            elapsed >= BUCKET_COUNT -> List(BUCKET_COUNT) { 0 }
            elapsed > 0L -> series.drop(elapsed.toInt()) + List(elapsed.toInt()) { 0 }
            else -> series
    }

    fun normalize(values: List<Int>): List<Int> {
        val bounded = values.takeLast(BUCKET_COUNT).map { it.coerceAtLeast(0) }
        return List(BUCKET_COUNT - bounded.size) { 0 } + bounded
    }

    fun increment(value: Int): Int =
        (value.toLong() + 1L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    private fun normalized(stats: ShieldsStats) = stats.copy(
        trackersBlocked = stats.trackersBlocked.coerceAtLeast(0),
        adsBlocked = stats.adsBlocked.coerceAtLeast(0),
        httpsUpgrades = stats.httpsUpgrades.coerceAtLeast(0),
        series = normalize(stats.series),
        adSeries = normalize(stats.adSeries),
        bucketStartedAt = stats.bucketStartedAt.coerceAtLeast(0L),
        updatedAt = stats.updatedAt.coerceAtLeast(0L)
    )
}
