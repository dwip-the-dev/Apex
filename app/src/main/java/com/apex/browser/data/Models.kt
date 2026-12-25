package com.apex.browser.data

import kotlinx.serialization.Serializable

@Serializable
data class Bookmark(
    val id: Long = 0L,
    val title: String,
    val url: String,
    val createdAt: Long = System.currentTimeMillis(),
    /** Extracted page text captured when the bookmark was saved. */
    val text: String = ""
)

/** Saved for later (Safari-style Reading List); text is captured on-device. */
@Serializable
data class ReadingItem(
    val id: Long = 0L,
    val title: String,
    val url: String,
    val addedAt: Long = System.currentTimeMillis(),
    val text: String = ""
)

@Serializable
data class HistoryEntry(
    val id: Long = 0L,
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

@Serializable
data class DownloadEntry(
    val id: Long = 0L,
    val systemId: Long = -1L,
    val fileName: String,
    val url: String,
    val createdAt: Long = System.currentTimeMillis(),
    /** queued, downloading, paused, completed, failed or cancelled. */
    val status: String = "queued",
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val mimeType: String? = null,
    val error: String? = null,
    /** Local file for streamed downloads; null for DownloadManager transfers. */
    val localUri: String? = null,
    val referer: String? = null
)

@Serializable
data class SearchEngine(
    val id: Long = 0L,
    val name: String,
    val searchUrl: String,
    val isDefault: Boolean = false
)

/**
 * Settings → Backup & restore file format (local JSON export of the
 * user's own data — never uploaded anywhere). Only bookmarks, history and
 * search engines are exported; cookies, passwords and private tabs are
 * deliberately excluded.
 */
@Serializable
data class ApexBackup(
    val format: String = FORMAT,
    val version: Int = 1,
    val exportedAt: Long = 0L,
    val bookmarks: List<Bookmark> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val searchEngines: List<SearchEngine> = emptyList(),
    val readingList: List<ReadingItem> = emptyList()
) {
    companion object {
        const val FORMAT = "apex-backup"
    }
}

data class AppSettings(
    val themeMode: Int = 0,
    val homepage: String = "apex://newtab",
    val defaultSearchEngineId: Long = 1L,
    val searchSuggestions: Boolean = true,
    val shieldsEnabled: Boolean = true,
    val blockTrackers: Boolean = true,
    val blockCookies: Boolean = true,
    val blockFingerprinting: Boolean = true,
    val httpsOnly: Boolean = false,
    val webFontsEnabled: Boolean = true,
    val dohEnabled: Boolean = false,
    val forceDarkSites: Boolean = false,
    val torEnabled: Boolean = false,
    /** SOCKS5 endpoint of the Tor daemon (Orbot by default). */
    val torSocksHost: String = "127.0.0.1",
    val torSocksPort: Int = 9050,
    /** User-pasted bridge lines, handed to Orbot/custom tor via clipboard+torrc. */
    val torBridgeLines: String = "",
    /** Separate Tor circuit per site via per-site SOCKS identity (experimental). */
    val torIsolatePerSite: Boolean = false,
    /** "builtin" (in-app daemon, the default since Part 4) or "orbot" (external Tor app). */
    val torEngineSource: String = "builtin"
)

@Serializable
data class OpenTab(
    val url: String = "",
    val isPrivate: Boolean = false,
    /** Serialized GeckoSession.SessionState for full history restore. */
    val state: String = ""
)

@Serializable
data class ShieldsStats(
    val trackersBlocked: Int = 0,
    val adsBlocked: Int = 0,
    val httpsUpgrades: Int = 0,
    /** Blocked requests per time bucket, oldest first (real dashboard data). */
    val series: List<Int> = List(24) { 0 },
    /** Ads blocked per time bucket, aligned with [series]. */
    val adSeries: List<Int> = List(24) { 0 },
    val bucketStartedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

val DEFAULT_SEARCH_ENGINES = listOf(
    SearchEngine(1L, "DuckDuckGo", "https://duckduckgo.com/?q=%s", true),
    SearchEngine(2L, "Google", "https://www.google.com/search?q=%s"),
    SearchEngine(3L, "Bing", "https://www.bing.com/search?q=%s"),
    SearchEngine(4L, "Brave Search", "https://search.brave.com/search?q=%s"),
    SearchEngine(5L, "Startpage", "https://www.startpage.com/sp/search?q=%s")
)
