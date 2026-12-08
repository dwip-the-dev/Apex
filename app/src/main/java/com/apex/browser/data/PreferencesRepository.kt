package com.apex.browser.data

import android.content.Context
import com.apex.browser.shields.ShieldStatsWindow
import com.apex.browser.tor.TorConfig
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Lightweight persistence built on [SharedPreferences] and kotlinx.serialization.
 *
 * Structured data (bookmarks, history, downloads, search engines) is stored as
 * JSON strings; simple settings are stored as individual preference entries.
 * In-memory [StateFlow]s keep the Compose UI reactive without needing a
 * database or DataStore.
 */
class PreferencesRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(STORE_NAME, Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        const val THEME_MODE = "theme_mode"
        const val HOMEPAGE = "homepage"
        const val DEFAULT_SEARCH_ENGINE_ID = "default_search_engine_id"
        const val SEARCH_SUGGESTIONS = "search_suggestions"
        const val SHIELDS_ENABLED = "shields_enabled"
        const val BLOCK_TRACKERS = "block_trackers"
        const val BLOCK_COOKIES = "block_cookies"
        const val BLOCK_FINGERPRINTING = "block_fingerprinting"
        const val HTTPS_ONLY = "https_only"
        const val WEB_FONTS_ENABLED = "web_fonts_enabled"
        const val DOH_ENABLED = "doh_enabled"
        const val FORCE_DARK_SITES = "force_dark_sites"
        const val JS_BLOCKED_HOSTS = "js_blocked_hosts"
        const val TOR_ENABLED = "tor_enabled"
        const val TOR_SOCKS_HOST = "tor_socks_host"
        const val TOR_SOCKS_PORT = "tor_socks_port"
        const val TOR_BRIDGE_LINES = "tor_bridge_lines"
        const val TOR_ISOLATE_PER_SITE = "tor_isolate_per_site"
        const val TOR_ENGINE_SOURCE = "tor_engine_source"

        const val BOOKMARKS = "bookmarks_json"
        const val HISTORY = "history_json"
        const val DOWNLOADS = "downloads_json"
        const val SEARCH_ENGINES = "search_engines_json"
        const val OPEN_TABS = "open_tabs_json"
        const val ACTIVE_TAB_INDEX = "active_tab_index"
        const val SHIELDS_STATS = "shields_stats_json"
    }

    // ---- Settings ----

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    // ---- Collections ----

    private val _bookmarks = MutableStateFlow(
        readList(Keys.BOOKMARKS, Bookmark.serializer()).sortedByDescending { it.createdAt }
    )
    val bookmarks: StateFlow<List<Bookmark>> = _bookmarks.asStateFlow()

    private val _history = MutableStateFlow(
        readList(Keys.HISTORY, HistoryEntry.serializer()).sortedByDescending { it.visitedAt }
    )
    val history: StateFlow<List<HistoryEntry>> = _history.asStateFlow()

    private val _downloads = MutableStateFlow(
        readList(Keys.DOWNLOADS, DownloadEntry.serializer()).sortedByDescending { it.createdAt }
    )
    val downloads: StateFlow<List<DownloadEntry>> = _downloads.asStateFlow()

    private val _searchEngines = MutableStateFlow(
        readList(Keys.SEARCH_ENGINES, SearchEngine.serializer()).ifEmpty { DEFAULT_SEARCH_ENGINES }
    )
    val searchEngines: StateFlow<List<SearchEngine>> = _searchEngines.asStateFlow()

    // M13: one mutex per collection so concurrent add/remove (download
    // polling, bookmark capture, seed writes racing on IO) cannot lose
    // updates by interleaving read-modify-write of the StateFlow value.
    private val bookmarksMutex = Mutex()
    private val historyMutex = Mutex()
    private val downloadsMutex = Mutex()
    private val searchEnginesMutex = Mutex()
    private val idLock = Any()
    private var lastGeneratedId = 0L

    /** Synchronous snapshot of the current settings (used at engine startup). */
    fun currentSettings(): AppSettings = readSettings()

    // ---- Open tab session (private tabs are intentionally never stored) ----

    fun readOpenTabs(): List<OpenTab> = readList(Keys.OPEN_TABS, OpenTab.serializer())

    fun readActiveTabIndex(): Int = prefs.getInt(Keys.ACTIVE_TAB_INDEX, 0)

    fun saveOpenTabs(tabs: List<OpenTab>, activeIndex: Int) {
        // H5: synchronous commit() so tab state survives process death
        // (apply() would lose the last snapshot on a hard kill/restart).
        prefs.edit()
            .putString(
                Keys.OPEN_TABS,
                json.encodeToString(ListSerializer(OpenTab.serializer()), tabs)
            )
            .putInt(Keys.ACTIVE_TAB_INDEX, activeIndex)
            .commit()
    }

    fun readShieldsStats(): ShieldsStats =
        prefs.getString(Keys.SHIELDS_STATS, null)?.let { raw ->
            runCatching { json.decodeFromString(ShieldsStats.serializer(), raw) }.getOrNull()
        } ?: ShieldsStats()

    fun saveShieldsStats(stats: ShieldsStats) {
        val bounded = stats.copy(
            trackersBlocked = stats.trackersBlocked.coerceAtLeast(0),
            adsBlocked = stats.adsBlocked.coerceAtLeast(0),
            httpsUpgrades = stats.httpsUpgrades.coerceAtLeast(0),
            bucketStartedAt = stats.bucketStartedAt.coerceAtLeast(0L),
            updatedAt = stats.updatedAt.coerceAtLeast(0L),
            series = ShieldStatsWindow.normalize(stats.series),
            adSeries = ShieldStatsWindow.normalize(stats.adSeries)
        )
        prefs.edit()
            .putString(Keys.SHIELDS_STATS, json.encodeToString(ShieldsStats.serializer(), bounded))
            .apply()
    }

    fun clearShieldsStats() {
        prefs.edit().remove(Keys.SHIELDS_STATS).apply()
    }

    fun recordHttpsUpgrade() {
        val current = readShieldsStats()
        val count = ShieldStatsWindow.increment(current.httpsUpgrades)
        saveShieldsStats(current.copy(httpsUpgrades = count, updatedAt = System.currentTimeMillis()))
    }

    suspend fun ensureSeeded() {
        if (!prefs.contains(Keys.SEARCH_ENGINES)) {
            writeList(Keys.SEARCH_ENGINES, DEFAULT_SEARCH_ENGINES, SearchEngine.serializer())
            _searchEngines.value = DEFAULT_SEARCH_ENGINES
        }
        if (!prefs.contains(Keys.HOMEPAGE)) {
            prefs.edit().putString(Keys.HOMEPAGE, "apex://newtab").apply()
        }
    }

    // ---- Settings setters ----

    suspend fun setThemeMode(value: Int) = updateSettings { it.copy(themeMode = value) }
    suspend fun setHomepage(value: String) = updateSettings { it.copy(homepage = value) }
    suspend fun setDefaultSearchEngineId(value: Long) =
        updateSettings { it.copy(defaultSearchEngineId = value) }

    suspend fun setSearchSuggestions(value: Boolean) =
        updateSettings { it.copy(searchSuggestions = value) }

    suspend fun setShieldsEnabled(value: Boolean) =
        updateSettings { it.copy(shieldsEnabled = value) }

    suspend fun setBlockTrackers(value: Boolean) =
        updateSettings { it.copy(blockTrackers = value) }

    suspend fun setBlockCookies(value: Boolean) =
        updateSettings { it.copy(blockCookies = value) }

    suspend fun setBlockFingerprinting(value: Boolean) =
        updateSettings { it.copy(blockFingerprinting = value) }

    suspend fun setHttpsOnly(value: Boolean) = updateSettings { it.copy(httpsOnly = value) }
    suspend fun setDohEnabled(value: Boolean) = updateSettings { it.copy(dohEnabled = value) }
    suspend fun setForceDarkSites(value: Boolean) =
        updateSettings { it.copy(forceDarkSites = value) }

    suspend fun setTorEnabled(value: Boolean) =
        updateSettings { it.copy(torEnabled = value) }

    suspend fun setTorSocks(host: String, port: Int) =
        updateSettings { it.copy(torSocksHost = host, torSocksPort = port) }

    suspend fun setTorBridgeLines(value: String) =
        updateSettings { it.copy(torBridgeLines = value) }

    suspend fun setTorIsolatePerSite(value: Boolean) =
        updateSettings { it.copy(torIsolatePerSite = value) }

    suspend fun setTorEngineSource(value: String) =
        updateSettings { it.copy(torEngineSource = value) }

    fun jsBlockedHosts(): Set<String> =
        prefs.getStringSet(Keys.JS_BLOCKED_HOSTS, emptySet())?.toSet() ?: emptySet()

    fun setJsBlockedHost(host: String, blocked: Boolean) {
        val updated = jsBlockedHosts().toMutableSet()
        if (blocked) updated += host else updated -= host
        prefs.edit().putStringSet(Keys.JS_BLOCKED_HOSTS, updated).apply()
    }
    suspend fun setWebFontsEnabled(value: Boolean) = updateSettings { it.copy(webFontsEnabled = value) }

    // ---- Bookmarks ----

    suspend fun addBookmark(title: String, url: String, text: String = "") {
        if (url.isBlank()) return
        bookmarksMutex.withLock {
            val current = _bookmarks.value.filterNot { it.url == url }
            val bookmark = Bookmark(
                id = nextId(),
                title = title.ifBlank { url },
                url = url,
                text = text.take(20_000)
            )
            val updated = (listOf(bookmark) + current).sortedByDescending { it.createdAt }
            _bookmarks.value = updated
            writeList(Keys.BOOKMARKS, updated, Bookmark.serializer())
        }
    }

    suspend fun removeBookmark(id: Long) {
        bookmarksMutex.withLock {
            val updated = _bookmarks.value.filterNot { it.id == id }
            _bookmarks.value = updated
            writeList(Keys.BOOKMARKS, updated, Bookmark.serializer())
        }
    }

    // ---- History ----

    suspend fun addHistory(title: String, url: String) {
        if (url.isBlank() || !url.startsWith("http")) return
        historyMutex.withLock {
            val current = _history.value
            if (current.firstOrNull()?.url == url) return@withLock
            val entry = HistoryEntry(
                id = nextId(),
                title = title.ifBlank { url },
                url = url
            )
            val updated = (listOf(entry) + current).take(1000)
            _history.value = updated
            writeList(Keys.HISTORY, updated, HistoryEntry.serializer())
        }
    }

    suspend fun removeHistory(id: Long) {
        historyMutex.withLock {
            val updated = _history.value.filterNot { it.id == id }
            _history.value = updated
            writeList(Keys.HISTORY, updated, HistoryEntry.serializer())
        }
    }

    suspend fun clearHistory() {
        historyMutex.withLock {
            _history.value = emptyList()
            prefs.edit().remove(Keys.HISTORY).apply()
        }
    }

    // ---- Downloads ----

    suspend fun addDownload(entry: DownloadEntry) {
        downloadsMutex.withLock {
            val updated = listOf(entry) + _downloads.value
            _downloads.value = updated
            writeList(Keys.DOWNLOADS, updated, DownloadEntry.serializer())
        }
    }

    suspend fun updateDownload(entry: DownloadEntry) {
        downloadsMutex.withLock {
            val updated = if (_downloads.value.any { it.id == entry.id }) {
                _downloads.value.map { if (it.id == entry.id) entry else it }
            } else {
                listOf(entry) + _downloads.value
            }.sortedByDescending { it.createdAt }
            _downloads.value = updated
            writeList(Keys.DOWNLOADS, updated, DownloadEntry.serializer())
        }
    }

    suspend fun removeDownload(id: Long) {
        downloadsMutex.withLock {
            val updated = _downloads.value.filterNot { it.id == id }
            _downloads.value = updated
            writeList(Keys.DOWNLOADS, updated, DownloadEntry.serializer())
        }
    }

    // ---- Search engines ----

    suspend fun addSearchEngine(name: String, searchUrl: String) {
        if (name.isBlank() || searchUrl.isBlank()) return
        searchEnginesMutex.withLock {
            val engine = SearchEngine(id = nextId(), name = name, searchUrl = searchUrl)
            val updated = _searchEngines.value + engine
            _searchEngines.value = updated
            writeList(Keys.SEARCH_ENGINES, updated, SearchEngine.serializer())
        }
    }

    suspend fun removeSearchEngine(id: Long) {
        val remaining = searchEnginesMutex.withLock {
            val remaining = _searchEngines.value.filterNot { it.id == id }
            _searchEngines.value = remaining
            writeList(Keys.SEARCH_ENGINES, remaining, SearchEngine.serializer())
            remaining
        }

        if (_settings.value.defaultSearchEngineId == id) {
            updateSettings { it.copy(defaultSearchEngineId = remaining.firstOrNull()?.id ?: 1L) }
        }
    }

    // ---- Helpers ----

    private fun readSettings(): AppSettings {
        return AppSettings(
            themeMode = prefs.getInt(Keys.THEME_MODE, 0),
            homepage = prefs.getString(Keys.HOMEPAGE, "apex://newtab") ?: "apex://newtab",
            defaultSearchEngineId = prefs.getLong(Keys.DEFAULT_SEARCH_ENGINE_ID, 1L),
            searchSuggestions = prefs.getBoolean(Keys.SEARCH_SUGGESTIONS, true),
            shieldsEnabled = prefs.getBoolean(Keys.SHIELDS_ENABLED, true),
            blockTrackers = prefs.getBoolean(Keys.BLOCK_TRACKERS, true),
            blockCookies = prefs.getBoolean(Keys.BLOCK_COOKIES, true),
            blockFingerprinting = prefs.getBoolean(Keys.BLOCK_FINGERPRINTING, true),
            httpsOnly = prefs.getBoolean(Keys.HTTPS_ONLY, false),
            webFontsEnabled = prefs.getBoolean(Keys.WEB_FONTS_ENABLED, true),
            dohEnabled = prefs.getBoolean(Keys.DOH_ENABLED, false),
            forceDarkSites = prefs.getBoolean(Keys.FORCE_DARK_SITES, false),
            torEnabled = prefs.getBoolean(Keys.TOR_ENABLED, false),
            // M9: revalidate persisted Tor fields on every read — a tampered
            // or legacy value must never reach Gecko prefs / the daemon.
            torSocksHost = TorConfig.normalizeHost(
                prefs.getString(Keys.TOR_SOCKS_HOST, TorConfig.DEFAULT_HOST)
                    ?: TorConfig.DEFAULT_HOST
            ) ?: TorConfig.DEFAULT_HOST,
            torSocksPort = prefs.getInt(Keys.TOR_SOCKS_PORT, TorConfig.DEFAULT_PORT)
                .let { TorConfig.normalizePort(it) ?: TorConfig.DEFAULT_PORT },
            torBridgeLines = TorConfig.normalizeBridgeLines(
                prefs.getString(Keys.TOR_BRIDGE_LINES, "") ?: ""
            ) ?: "",
            torIsolatePerSite = prefs.getBoolean(Keys.TOR_ISOLATE_PER_SITE, false),
            torEngineSource = (prefs.getString(Keys.TOR_ENGINE_SOURCE, "builtin") ?: "builtin")
                .takeIf { it == "builtin" || it == "orbot" } ?: "builtin"
        )
    }

    private fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        prefs.edit()
            .putInt(Keys.THEME_MODE, updated.themeMode)
            .putString(Keys.HOMEPAGE, updated.homepage)
            .putLong(Keys.DEFAULT_SEARCH_ENGINE_ID, updated.defaultSearchEngineId)
            .putBoolean(Keys.SEARCH_SUGGESTIONS, updated.searchSuggestions)
            .putBoolean(Keys.SHIELDS_ENABLED, updated.shieldsEnabled)
            .putBoolean(Keys.BLOCK_TRACKERS, updated.blockTrackers)
            .putBoolean(Keys.BLOCK_COOKIES, updated.blockCookies)
            .putBoolean(Keys.BLOCK_FINGERPRINTING, updated.blockFingerprinting)
            .putBoolean(Keys.HTTPS_ONLY, updated.httpsOnly)
            .putBoolean(Keys.WEB_FONTS_ENABLED, updated.webFontsEnabled)
            .putBoolean(Keys.DOH_ENABLED, updated.dohEnabled)
            .putBoolean(Keys.FORCE_DARK_SITES, updated.forceDarkSites)
            .putBoolean(Keys.TOR_ENABLED, updated.torEnabled)
            .putString(Keys.TOR_SOCKS_HOST, updated.torSocksHost)
            .putInt(Keys.TOR_SOCKS_PORT, updated.torSocksPort)
            .putString(Keys.TOR_BRIDGE_LINES, updated.torBridgeLines)
            .putBoolean(Keys.TOR_ISOLATE_PER_SITE, updated.torIsolatePerSite)
            .putString(Keys.TOR_ENGINE_SOURCE, updated.torEngineSource)
            .apply()
    }

    private fun <T> readList(key: String, serializer: KSerializer<T>): List<T> {
        val raw = prefs.getString(key, null)
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(serializer), raw)
        }.getOrDefault(emptyList())
    }

    private fun <T> writeList(key: String, list: List<T>, serializer: KSerializer<T>) {
        prefs.edit()
            .putString(key, json.encodeToString(ListSerializer(serializer), list))
            .apply()
    }

    // M13: monotonic, collision-free ids even when several coroutines (or a
    // fast clock) race — seeded above every existing id and the wall clock.
    private fun nextId(): Long = synchronized(idLock) {
        val maxExisting = maxOf(
            _bookmarks.value.maxOfOrNull { it.id } ?: 0L,
            _history.value.maxOfOrNull { it.id } ?: 0L,
            _downloads.value.maxOfOrNull { it.id } ?: 0L,
            _searchEngines.value.maxOfOrNull { it.id } ?: 0L
        )
        val candidate = maxOf(
            lastGeneratedId + 1,
            System.currentTimeMillis() * 1000L,
            maxExisting + 1
        )
        lastGeneratedId = candidate
        candidate
    }

    companion object {
        private const val STORE_NAME = "apex_preferences"
    }
}
