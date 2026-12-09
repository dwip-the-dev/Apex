package com.apex.browser.download

import org.junit.Assert.assertEquals
import org.junit.Test

class ApexDownloadManagerTest {

    @Test
    fun percentIsBoundedAndUnknownWithoutTotal() {
        assertEquals(-1, ApexDownloadManager.percentOf(10L, -1L))
        assertEquals(-1, ApexDownloadManager.percentOf(10L, 0L))
        assertEquals(0, ApexDownloadManager.percentOf(0L, 100L))
        assertEquals(42, ApexDownloadManager.percentOf(42L, 100L))
        // Overshoot (more bytes than Content-Length) is unknown, not a
        // misleading clamped 100%.
        assertEquals(-1, ApexDownloadManager.percentOf(150L, 100L))
    }

    @Test
    fun etaUsesCeilingDivision() {
        assertEquals(-1L, ApexDownloadManager.etaSeconds(0L, 100L, 0L))
        assertEquals(-1L, ApexDownloadManager.etaSeconds(100L, 100L, 10L))
        assertEquals(10L, ApexDownloadManager.etaSeconds(0L, 100L, 10L))
        assertEquals(4L, ApexDownloadManager.etaSeconds(90L, 100L, 3L))
    }

    @Test
    fun formattingCoversBytesAndDurations() {
        assertEquals("512 B", ApexDownloadManager.formatBytes(512L))
        assertEquals("1.5 KB", ApexDownloadManager.formatBytes(1536L))
        assertEquals("2.0 MB", ApexDownloadManager.formatBytes(2L * 1024L * 1024L))
        assertEquals("45s", ApexDownloadManager.formatEta(45L))
        assertEquals("2m", ApexDownloadManager.formatEta(120L))
        assertEquals("2m 5s", ApexDownloadManager.formatEta(125L))
        assertEquals("1h 2m", ApexDownloadManager.formatEta(3720L))
    }
}
