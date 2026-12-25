package com.apex.browser.data

import android.content.Context
import com.apex.browser.apexInternal.canonicalApexUrl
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
        const val READING_LIST = "reading_list_json"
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

    private val _readingList = MutableStateFlow(
        readList(Keys.READING_LIST, ReadingItem.serializer()).sortedByDescending { it.addedAt }
    )
    val readingList: StateFlow<List<ReadingItem>> = _readingList.asStateFlow()

    private val _history = MutableStateFlow(
        readList(Keys.HISTORY, HistoryEntry.serializer()).sortedByDescending { it.visitedAt }
    )
    val history: StateFlow<List<HistoryEntry>> = _history.asStateFlow()

    private val _downloads = MutableStateFlow(
        readList(Keys.DOWNLOADS, DownloadEntry.serializer()).sortedByDescending { it.createdAt }
    )
    val downloads: StateFlow<List<DownloadEntry>> = _downloads.asStateFlow()

    private val _searchEngines = MutableStateFlow(
        // Stored templates are revalidated on every load: a tampered or
        // corrupt entry (non-http(s) scheme, missing host, oversize)
        // must never become the URL the omnibox loads for a search.
        readList(Keys.SEARCH_ENGINES, SearchEngine.serializer())
            .mapNotNull { sanitizeSearchEngine(it) }
            .ifEmpty { DEFAULT_SEARCH_ENGINES }
    )
    val searchEngines: StateFlow<List<SearchEngine>> = _searchEngines.asStateFlow()

    // M13: one mutex per collection so concurrent add/remove (download
    // polling, bookmark capture, seed writes racing on IO) cannot lose
    // updates by interleaving read-modify-write of the StateFlow value.
    private val bookmarksMutex = Mutex()
    private val readingListMutex = Mutex()
    private val historyMutex = Mutex()
    private val downloadsMutex = Mutex()
    private val searchEnginesMutex = Mutex()
    // Settings updates are read-modify-write of the StateFlow value;
    // without a lock two concurrent setters lose one update.
    private val settingsMutex = Mutex()
    private val idLock = Any()
    private val jsHostsLock = Any()
    private val statsLock = Any()
    private var lastGeneratedId = 0L

    /** Synchronous snapshot of the current settings (used at engine startup). */
    fun currentSettings(): AppSettings = readSettings()

    // ---- Open tab session (private tabs are intentionally never stored) ----

    fun readOpenTabs(): List<OpenTab> =
        // Legacy/corrupt snapshots may contain private tabs; never
        // restore them into a normal session.
        readList(Keys.OPEN_TABS, OpenTab.serializer()).filterNot { it.isPrivate }

    fun readActiveTabIndex(): Int = prefs.getInt(Keys.ACTIVE_TAB_INDEX, 0)

    fun saveOpenTabs(tabs: List<OpenTab>, activeIndex: Int) {
        // Privacy invariant enforced at the persistence boundary:
        // private tabs are never written, whatever the caller passed,
        // and the active index is remapped onto the kept prefix.
        val kept = tabs.filterNot { it.isPrivate }.take(MAX_STORED_TABS)
        val boundedIndex = activeIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
        val remapped = (tabs.take(boundedIndex + 1).count { !it.isPrivate } - 1)
            .coerceIn(0, (kept.size - 1).coerceAtLeast(0))
        // H5: synchronous commit() so tab state survives process death
        // (apply() would lose the last snapshot on a hard kill/restart).
        prefs.edit()
            .putString(
                Keys.OPEN_TABS,
                json.encodeToString(ListSerializer(OpenTab.serializer()), kept)
            )
            .putInt(Keys.ACTIVE_TAB_INDEX, remapped)
            .commit()
    }

    fun readShieldsStats(): ShieldsStats =
        prefs.getString(Keys.SHIELDS_STATS, null)?.let { raw ->
            runCatching { json.decodeFromString(ShieldsStats.serializer(), raw) }.getOrNull()
        } ?: ShieldsStats()

    fun saveShieldsStats(stats: ShieldsStats) {
        synchronized(statsLock) {
            writeShieldsStatsLocked(stats)
        }
    }

    private fun writeShieldsStatsLocked(stats: ShieldsStats) {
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
        // Read-modify-write must be atomic or concurrent increments land
        // on the same snapshot and one is lost.
        synchronized(statsLock) {
            val current = readShieldsStats()
            val count = ShieldStatsWindow.increment(current.httpsUpgrades)
            saveShieldsStats(current.copy(httpsUpgrades = count, updatedAt = System.currentTimeMillis()))
        }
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

    suspend fun setThemeMode(value: Int) =
        updateSettings { it.copy(themeMode = value.coerceIn(0, 3)) }
    suspend fun setHomepage(value: String) =
        updateSettings { it.copy(homepage = sanitizeHomepage(value)) }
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

    // Write-side validation mirrors readSettings(): values reach the
    // StateFlow (and from there Gecko prefs / the Tor daemon / the
    // Shield port) immediately, long before any restart re-reads them.
    suspend fun setTorSocks(host: String, port: Int) =
        updateSettings {
            it.copy(
                torSocksHost = TorConfig.normalizeHost(host) ?: TorConfig.DEFAULT_HOST,
                torSocksPort = TorConfig.normalizePort(port) ?: TorConfig.DEFAULT_PORT
            )
        }

    suspend fun setTorBridgeLines(value: String) =
        updateSettings {
            // Invalid input keeps the previous value instead of silently
            // clearing bridges the user already had configured.
            it.copy(torBridgeLines = TorConfig.normalizeBridgeLines(value) ?: it.torBridgeLines)
        }

    suspend fun setTorIsolatePerSite(value: Boolean) =
        updateSettings { it.copy(torIsolatePerSite = value) }

    suspend fun setTorEngineSource(value: String) =
        updateSettings {
            it.copy(
                torEngineSource = value.takeIf { src -> src == "builtin" || src == "orbot" }
                    ?: "builtin"
            )
        }

    fun jsBlockedHosts(): Set<String> =
        prefs.getStringSet(Keys.JS_BLOCKED_HOSTS, emptySet())
            ?.map { it.trim().lowercase().trimEnd('.') }
            ?.filter { it.isNotEmpty() }
            ?.toSet() ?: emptySet()

    fun setJsBlockedHost(host: String, blocked: Boolean) {
        val clean = host.trim().lowercase().trimEnd('.')
        if (clean.isEmpty()) return
        // String-set read-modify-write, serialized against itself.
        synchronized(jsHostsLock) {
            val updated = jsBlockedHosts().toMutableSet()
            if (blocked) updated += clean else updated -= clean
            prefs.edit().putStringSet(Keys.JS_BLOCKED_HOSTS, updated).apply()
        }
    }
    suspend fun setWebFontsEnabled(value: Boolean) = updateSettings { it.copy(webFontsEnabled = value) }

    // ---- Bookmarks ----

    suspend fun addBookmark(title: String, url: String, text: String = "") {
        if (url.isBlank() || url.length > MAX_STORED_URL_LENGTH) return
        bookmarksMutex.withLock {
            val current = _bookmarks.value.filterNot { it.url == url }
            val bookmark = Bookmark(
                id = nextId(),
                // Page titles are untrusted input: strip controls and cap
                // length before they are persisted and later rendered
                // (history/bookmark surfaces must never carry raw
                // markup-shaped multi-KB strings).
                title = sanitizeTitle(title, url),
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

    // ---- Reading list (iOS Safari-style "save for later") ----

    suspend fun addReadingItem(title: String, url: String, text: String = "") {
        val lower = url.lowercase()
        if (url.isBlank() || url.length > MAX_STORED_URL_LENGTH ||
            !(lower.startsWith("http://") || lower.startsWith("https://"))
        ) return
        readingListMutex.withLock {
            val current = _readingList.value.filterNot { it.url == url }
            val item = ReadingItem(
                id = nextId(),
                title = sanitizeTitle(title, url),
                url = url,
                text = text.take(20_000)
            )
            val updated = (listOf(item) + current)
                .sortedByDescending { it.addedAt }
                .take(MAX_READING_ITEMS)
            _readingList.value = updated
            writeList(Keys.READING_LIST, updated, ReadingItem.serializer())
        }
    }

    suspend fun removeReadingItem(id: Long) {
        readingListMutex.withLock {
            val updated = _readingList.value.filterNot { it.id == id }
            _readingList.value = updated
            writeList(Keys.READING_LIST, updated, ReadingItem.serializer())
        }
    }

    suspend fun clearReadingList() {
        readingListMutex.withLock {
            _readingList.value = emptyList()
            prefs.edit().remove(Keys.READING_LIST).apply()
        }
    }

    // ---- History ----

    suspend fun addHistory(title: String, url: String) {
        // Scheme check is exact ("http://" / "https://"), not a bare
        // "http" prefix that "httpx:"-style inputs would pass.
        val lowerUrl = url.lowercase()
        if (url.isBlank() || url.length > MAX_STORED_URL_LENGTH ||
            !(lowerUrl.startsWith("http://") || lowerUrl.startsWith("https://"))
        ) return
        historyMutex.withLock {
            val current = _history.value
            if (current.firstOrNull()?.url == url) return@withLock
            val entry = HistoryEntry(
                id = nextId(),
                title = sanitizeTitle(title, url),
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
            // Bounded like history: the JSON blob lives in
            // SharedPreferences and is re-parsed on every cold start.
            val updated = (listOf(entry) + _downloads.value).take(MAX_STORED_DOWNLOADS)
            _downloads.value = updated
            writeList(Keys.DOWNLOADS, updated, DownloadEntry.serializer())
        }
    }

    suspend fun updateDownload(entry: DownloadEntry) {
        downloadsMutex.withLock {
            // Update-only: an absent id means the row was removed after the
            // caller's snapshot; re-inserting would resurrect deleted rows.
            // New downloads enter through addDownload.
            if (_downloads.value.none { it.id == entry.id }) return@withLock
            val updated = _downloads.value
                .map { if (it.id == entry.id) entry else it }
                .sortedByDescending { it.createdAt }.take(MAX_STORED_DOWNLOADS)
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
        val candidate = sanitizeSearchEngine(
            SearchEngine(id = 0L, name = name, searchUrl = searchUrl)
        ) ?: return
        searchEnginesMutex.withLock {
            val engine = candidate.copy(id = nextId())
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

    // ---- Backup & restore ----

    /** Exports bookmarks, history and search engines as a local JSON file. */
    suspend fun exportBackup(): String {
        val bookmarks = bookmarksMutex.withLock { _bookmarks.value }
        val history = historyMutex.withLock { _history.value }
        val engines = searchEnginesMutex.withLock { _searchEngines.value }
        val reading = readingListMutex.withLock { _readingList.value }
        val backup = ApexBackup(
            exportedAt = System.currentTimeMillis(),
            bookmarks = bookmarks.take(MAX_BACKUP_BOOKMARKS),
            history = history.take(MAX_BACKUP_HISTORY),
            searchEngines = engines,
            readingList = reading.take(MAX_BACKUP_READING)
        )
        return json.encodeToString(ApexBackup.serializer(), backup)
    }

    /**
     * Merges a backup file into the local collections. Every record is
     * revalidated (http/https URLs only, sanitized titles, sanitized search
     * engine templates, new local ids) and de-duplicated by URL, so a
     * tampered file can never inject a dangerous URL or overwrite data.
     * Returns a human-readable summary; throws on an invalid file.
     */
    suspend fun importBackup(raw: String): String {
        if (raw.length > MAX_BACKUP_BYTES) {
            throw IllegalArgumentException("Backup file is too large")
        }
        val backup = runCatching {
            json.decodeFromString(ApexBackup.serializer(), raw)
        }.getOrNull() ?: throw IllegalArgumentException("Not an Apex backup file")
        if (backup.format != ApexBackup.FORMAT) {
            throw IllegalArgumentException("Not an Apex backup file")
        }

        fun safeHttpUrl(url: String): Boolean {
            if (url.isBlank() || url.length > MAX_STORED_URL_LENGTH) return false
            val lower = url.lowercase()
            if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
            return url.none { it < ' ' }
        }

        val importedBookmarks = backup.bookmarks.take(MAX_BACKUP_BOOKMARKS)
            .filter { safeHttpUrl(it.url) }
            .map {
                Bookmark(
                    id = nextId(),
                    title = sanitizeTitle(it.title, it.url),
                    url = it.url,
                    createdAt = it.createdAt.takeIf { t -> t > 0L }
                        ?: System.currentTimeMillis(),
                    text = it.text.take(20_000)
                )
            }
        val importedHistory = backup.history.take(MAX_BACKUP_HISTORY)
            .filter { safeHttpUrl(it.url) }
            .map {
                HistoryEntry(
                    id = nextId(),
                    title = sanitizeTitle(it.title, it.url),
                    url = it.url,
                    visitedAt = it.visitedAt.takeIf { t -> t > 0L }
                        ?: System.currentTimeMillis()
                )
            }
        val importedEngines = backup.searchEngines
            .take(MAX_BACKUP_ENGINES)
            .mapNotNull { sanitizeSearchEngine(it.copy(id = 0L)) }
        val importedReading = backup.readingList
            .take(MAX_BACKUP_READING)
            .filter { safeHttpUrl(it.url) }
            .map {
                ReadingItem(
                    id = nextId(),
                    title = sanitizeTitle(it.title, it.url),
                    url = it.url,
                    addedAt = it.addedAt.takeIf { t -> t > 0L }
                        ?: System.currentTimeMillis(),
                    text = it.text.take(20_000)
                )
            }

        var addedBookmarks = 0
        var addedHistory = 0
        var addedEngines = 0
        var addedReading = 0

        bookmarksMutex.withLock {
            val known = _bookmarks.value.map { it.url }.toSet()
            val fresh = importedBookmarks.filter { it.url !in known }
            addedBookmarks = fresh.size
            if (fresh.isNotEmpty()) {
                val updated = (fresh + _bookmarks.value)
                    .sortedByDescending { it.createdAt }
                    .take(MAX_BACKUP_BOOKMARKS)
                _bookmarks.value = updated
                writeList(Keys.BOOKMARKS, updated, Bookmark.serializer())
            }
        }
        historyMutex.withLock {
            val known = _history.value.map { it.url }.toSet()
            val fresh = importedHistory.filter { it.url !in known }
            addedHistory = fresh.size
            if (fresh.isNotEmpty()) {
                val updated = (fresh + _history.value)
                    .sortedByDescending { it.visitedAt }
                    .take(MAX_BACKUP_HISTORY)
                _history.value = updated
                writeList(Keys.HISTORY, updated, HistoryEntry.serializer())
            }
        }
        searchEnginesMutex.withLock {
            val known = _searchEngines.value.map { it.searchUrl }.toSet()
            val fresh = importedEngines
                .filter { it.searchUrl !in known }
                .map { it.copy(id = nextId()) }
            addedEngines = fresh.size
            if (fresh.isNotEmpty()) {
                val updated = _searchEngines.value + fresh
                _searchEngines.value = updated
                writeList(Keys.SEARCH_ENGINES, updated, SearchEngine.serializer())
            }
        }
        readingListMutex.withLock {
            val known = _readingList.value.map { it.url }.toSet()
            val fresh = importedReading.filter { it.url !in known }
            addedReading = fresh.size
            if (fresh.isNotEmpty()) {
                val updated = (fresh + _readingList.value)
                    .sortedByDescending { it.addedAt }
                    .take(MAX_READING_ITEMS)
                _readingList.value = updated
                writeList(Keys.READING_LIST, updated, ReadingItem.serializer())
            }
        }

        return "Imported $addedBookmarks bookmarks, $addedHistory history entries, " +
            "$addedEngines search engines, $addedReading reading list items"
    }

    // ---- Helpers ----

    private fun readSettings(): AppSettings {
        val engineSource = (prefs.getString(Keys.TOR_ENGINE_SOURCE, "builtin") ?: "builtin")
            .takeIf { it == "builtin" || it == "orbot" } ?: "builtin"
        return AppSettings(
            themeMode = prefs.getInt(Keys.THEME_MODE, 0).coerceIn(0, 3),
            homepage = sanitizeHomepage(prefs.getString(Keys.HOMEPAGE, "apex://newtab")),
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
            // The built-in daemon binds loopback only (TorrcBuilder), so a
            // LAN SOCKS host saved for Orbot must not be used with it —
            // coerce the effective host to loopback for the builtin engine.
            torSocksHost = if (engineSource == "builtin") {
                TorConfig.DEFAULT_HOST
            } else {
                TorConfig.normalizeHost(
                    prefs.getString(Keys.TOR_SOCKS_HOST, TorConfig.DEFAULT_HOST)
                        ?: TorConfig.DEFAULT_HOST
                ) ?: TorConfig.DEFAULT_HOST
            },
            torSocksPort = prefs.getInt(Keys.TOR_SOCKS_PORT, TorConfig.DEFAULT_PORT)
                .let { TorConfig.normalizePort(it) ?: TorConfig.DEFAULT_PORT },
            torBridgeLines = TorConfig.normalizeBridgeLines(
                prefs.getString(Keys.TOR_BRIDGE_LINES, "") ?: ""
            ) ?: "",
            torIsolatePerSite = prefs.getBoolean(Keys.TOR_ISOLATE_PER_SITE, false),
            torEngineSource = engineSource
        )
    }

    private suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        // Serialize the read-modify-write: setters run on viewModelScope
        // coroutines and used to interleave (both reading the same
        // snapshot, the later write silently dropping the earlier one).
        settingsMutex.withLock {
        // Built-in tor binds loopback only: keep the effective SOCKS host
        // pinned there whenever the builtin engine is selected (a LAN host
        // is meaningful only for the Orbot engine).
        val updated = transform(_settings.value).let { settings ->
            if (settings.torEngineSource == "builtin") {
                settings.copy(torSocksHost = TorConfig.DEFAULT_HOST)
            } else {
                settings
            }
        }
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
    }

    // ---- Stored-value validation helpers ----

    /**
     * Homepage allowlist: internal apex:// destinations (canonicalized),
     * about:blank, or an http(s) URL with a host. Anything else
     * (javascript:, file:, intent:, content:, oversize, embedded
     * whitespace) falls back to the new-tab page so a tampered or
     * legacy preference can never become a loadable dangerous URL.
     */
    private fun sanitizeHomepage(raw: String?): String {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty() || value.length > 2048) return "apex://newtab"
        canonicalApexUrl(value)?.let { return it }
        val lower = value.lowercase()
        if (lower == "about:blank") return "about:blank"
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return "apex://newtab"
        }
        if (value.any { it <= ' ' }) return "apex://newtab"
        val host = value.substringAfter("://")
            .substringBefore('/').substringBefore('?').substringBefore('#')
            .substringAfterLast('@')
        if (host.isBlank()) return "apex://newtab"
        return value
    }

    /** Returns a cleaned engine, or null if its template is not loadable. */
    private fun sanitizeSearchEngine(engine: SearchEngine): SearchEngine? {
        val url = engine.searchUrl.trim()
        if (url.length > 2048 || url.any { it <= ' ' }) return null
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null
        val host = url.substringAfter("://")
            .substringBefore('/').substringBefore('?').substringBefore('#')
            .substringAfterLast('@').substringBefore(':')
        if (host.isBlank()) return null
        return engine.copy(
            name = sanitizeTitle(engine.name, "Search engine").take(80),
            searchUrl = url
        )
    }

    /** Strips control characters and caps length of page-derived titles. */
    private fun sanitizeTitle(raw: String, fallback: String): String {
        val cleaned = raw.map { c -> if (c < ' ' || c == '\u007F') ' ' else c }
            .joinToString("").trim()
        return cleaned.take(1024).ifBlank { fallback.take(1024) }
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
        private const val MAX_STORED_TABS = 200
        private const val MAX_STORED_DOWNLOADS = 1000
        private const val MAX_STORED_URL_LENGTH = 8192
        private const val MAX_BACKUP_BOOKMARKS = 5000
        private const val MAX_BACKUP_HISTORY = 10_000
        private const val MAX_BACKUP_ENGINES = 50
        private const val MAX_BACKUP_READING = 2000
        private const val MAX_READING_ITEMS = 500
        private const val MAX_BACKUP_BYTES = 8 * 1024 * 1024
    }
}
