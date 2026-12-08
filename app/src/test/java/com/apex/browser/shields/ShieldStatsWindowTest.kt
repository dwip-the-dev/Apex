package com.apex.browser.shields

import com.apex.browser.data.ShieldsStats
import org.junit.Assert.assertEquals
import org.junit.Test

class ShieldStatsWindowTest {
    @Test
    fun expiredWindowClearsBucketsButKeepsLifetimeTotals() {
        val stats = ShieldsStats(
            trackersBlocked = 12,
            adsBlocked = 8,
            series = List(24) { 3 },
            bucketStartedAt = 1_000L,
            updatedAt = 1_000L
        )

        val aged = ShieldStatsWindow.age(stats, now = 1_000L + ShieldStatsWindow.WINDOW_MS)

        assertEquals(12, aged.trackersBlocked)
        assertEquals(8, aged.adsBlocked)
        assertEquals(List(24) { 0 }, aged.series)
    }

    @Test
    fun corruptedNegativeBucketsAreClampedAndFutureBucketStartResetsWindow() {
        val stats = ShieldsStats(
            trackersBlocked = -9,
            adsBlocked = 6,
            series = listOf(-4, 3),
            bucketStartedAt = 50_000L,
            updatedAt = 1_000L
        )

        val aged = ShieldStatsWindow.age(stats, now = 2_000L)

        assertEquals(0, aged.trackersBlocked)
        assertEquals(6, aged.adsBlocked)
        assertEquals(List(24) { 0 }, aged.series)
        assertEquals(2_000L, aged.bucketStartedAt)
    }

    @Test
    fun futureTimestampResetsWindowWithoutChangingTotals() {
        val stats = ShieldsStats(
            trackersBlocked = 4,
            series = List(24) { 1 },
            bucketStartedAt = 10_000L,
            updatedAt = 10_000L
        )

        val aged = ShieldStatsWindow.age(stats, now = 9_000L)

        assertEquals(4, aged.trackersBlocked)
        assertEquals(List(24) { 0 }, aged.series)
        assertEquals(9_000L, aged.bucketStartedAt)
    }

    @Test
    fun normalizesShortAndOverlongBucketLists() {
        assertEquals(List(23) { 0 } + listOf(7), ShieldStatsWindow.normalize(listOf(-5, 7)))
        assertEquals((2..25).toList(), ShieldStatsWindow.normalize(List(25) { it + 1 }))
    }

    @Test
    fun clampsCounterOverflowOnEventUpdates() {
        assertEquals(Int.MAX_VALUE, ShieldStatsWindow.increment(Int.MAX_VALUE))
        assertEquals(2, ShieldStatsWindow.increment(1))
    }

    @Test
    fun advancesByElapsedQuarterHourBuckets() {
        val stats = ShieldsStats(
            series = List(24) { it },
            bucketStartedAt = 1L,
            updatedAt = 1L
        )

        val aged = ShieldStatsWindow.age(stats, now = 1L + 2 * ShieldStatsWindow.BUCKET_MS)

        assertEquals((2..23).toList() + listOf(0, 0), aged.series)
        assertEquals(1L + 2 * ShieldStatsWindow.BUCKET_MS, aged.bucketStartedAt)
    }

    @Test
    fun agesAdSeriesAlongsideTotalSeries() {
        val stats = ShieldsStats(
            series = List(24) { it },
            adSeries = List(24) { it * 2 },
            bucketStartedAt = 1L,
            updatedAt = 1L
        )

        val aged = ShieldStatsWindow.age(stats, now = 1L + ShieldStatsWindow.BUCKET_MS)

        assertEquals((1..23).toList() + listOf(0), aged.series)
        assertEquals((2..46 step 2).toList() + listOf(0), aged.adSeries)
    }

    @Test
    fun missingAdSeriesFromOlderStorageIsPaddedAndReset() {
        val aged = ShieldStatsWindow.age(
            ShieldsStats(series = listOf(1, 2, 3), bucketStartedAt = 1L, updatedAt = 1L),
            now = 2L
        )

        assertEquals(List(24) { 0 }, aged.adSeries)
    }
}
