package com.apex.browser.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.random.Random

private val Context.apexDataStore: DataStore<Preferences> by preferencesDataStore(name = "apex_preferences")

class PreferencesRepository(context: Context) {

    private val dataStore = context.applicationContext.apexDataStore
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val THEME_MODE = intPreferencesKey("theme_mode")
        val HOMEPAGE = stringPreferencesKey("homepage")
        val DEFAULT_SEARCH_ENGINE_ID = longPreferencesKey("default_search_engine_id")
        val SEARCH_SUGGESTIONS = booleanPreferencesKey("search_suggestions")
        val SHIELDS_ENABLED = booleanPreferencesKey("shields_enabled")
        val BLOCK_TRACKERS = booleanPreferencesKey("block_trackers")
        val BLOCK_COOKIES = booleanPreferencesKey("block_cookies")
        val BLOCK_FINGERPRINTING = booleanPreferencesKey("block_fingerprinting")
        val HTTPS_ONLY = booleanPreferencesKey("https_only")

        val BOOKMARKS = stringPreferencesKey("bookmarks_json")
        val HISTORY = stringPreferencesKey("history_json")
        val DOWNLOADS = stringPreferencesKey("downloads_json")
        val SEARCH_ENGINES = stringPreferencesKey("search_engines_json")
    }

    val settings: Flow<AppSettings> = dataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[Keys.THEME_MODE] ?: 0,
            homepage = prefs[Keys.HOMEPAGE] ?: "apex://newtab",
            defaultSearchEngineId = prefs[Keys.DEFAULT_SEARCH_ENGINE_ID] ?: 1L,
            searchSuggestions = prefs[Keys.SEARCH_SUGGESTIONS] ?: true,
            shieldsEnabled = prefs[Keys.SHIELDS_ENABLED] ?: true,
            blockTrackers = prefs[Keys.BLOCK_TRACKERS] ?: true,
            blockCookies = prefs[Keys.BLOCK_COOKIES] ?: true,
            blockFingerprinting = prefs[Keys.BLOCK_FINGERPRINTING] ?: true,
            httpsOnly = prefs[Keys.HTTPS_ONLY] ?: false
        )
    }

    val bookmarks: Flow<List<Bookmark>> = dataStore.data.map { prefs ->
        decodeList(prefs[Keys.BOOKMARKS], Bookmark.serializer())
            .sortedByDescending { it.createdAt }
    }

    val history: Flow<List<HistoryEntry>> = dataStore.data.map { prefs ->
        decodeList(prefs[Keys.HISTORY], HistoryEntry.serializer())
            .sortedByDescending { it.visitedAt }
    }

    val downloads: Flow<List<DownloadEntry>> = dataStore.data.map { prefs ->
        decodeList(prefs[Keys.DOWNLOADS], DownloadEntry.serializer())
            .sortedByDescending { it.createdAt }
    }

    val searchEngines: Flow<List<SearchEngine>> = dataStore.data.map { prefs ->
        decodeList(prefs[Keys.SEARCH_ENGINES], SearchEngine.serializer())
            .ifEmpty { DEFAULT_SEARCH_ENGINES }
    }

    suspend fun ensureSeeded() {
        dataStore.edit { prefs ->
            if (prefs[Keys.SEARCH_ENGINES].isNullOrBlank()) {
                prefs[Keys.SEARCH_ENGINES] = encodeList(DEFAULT_SEARCH_ENGINES, SearchEngine.serializer())
            }
            if (prefs[Keys.HOMEPAGE].isNullOrBlank()) {
                prefs[Keys.HOMEPAGE] = "apex://newtab"
            }
        }
    }

    // ---- Settings ----

    suspend fun setThemeMode(value: Int) = dataStore.edit { it[Keys.THEME_MODE] = value }
    suspend fun setHomepage(value: String) = dataStore.edit { it[Keys.HOMEPAGE] = value }
    suspend fun setDefaultSearchEngineId(value: Long) = dataStore.edit { it[Keys.DEFAULT_SEARCH_ENGINE_ID] = value }
    suspend fun setSearchSuggestions(value: Boolean) = dataStore.edit { it[Keys.SEARCH_SUGGESTIONS] = value }
    suspend fun setShieldsEnabled(value: Boolean) = dataStore.edit { it[Keys.SHIELDS_ENABLED] = value }
    suspend fun setBlockTrackers(value: Boolean) = dataStore.edit { it[Keys.BLOCK_TRACKERS] = value }
    suspend fun setBlockCookies(value: Boolean) = dataStore.edit { it[Keys.BLOCK_COOKIES] = value }
    suspend fun setBlockFingerprinting(value: Boolean) = dataStore.edit { it[Keys.BLOCK_FINGERPRINTING] = value }
    suspend fun setHttpsOnly(value: Boolean) = dataStore.edit { it[Keys.HTTPS_ONLY] = value }

    // ---- Bookmarks ----

    suspend fun addBookmark(title: String, url: String) {
        if (url.isBlank()) return
        dataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.BOOKMARKS], Bookmark.serializer())
                .filterNot { it.url == url }
            val bookmark = Bookmark(
                id = nextId(),
                title = title.ifBlank { url },
                url = url
            )
            prefs[Keys.BOOKMARKS] = encodeList(listOf(bookmark) + current, Bookmark.serializer())
        }
    }

    suspend fun removeBookmark(id: Long) {
        dataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.BOOKMARKS], Bookmark.serializer())
            prefs[Keys.BOOKMARKS] = encodeList(current.filterNot { it.id == id }, Bookmark.serializer())
        }
    }

    // ---- History ----

    suspend fun addHistory(title: String, url: String) {
        if (url.isBlank() || !url.startsWith("http")) return
        dataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.HISTORY], HistoryEntry.serializer())
            if (current.firstOrNull()?.url == url) return@edit
            val entry = HistoryEntry(
                id = nextId(),
                title = title.ifBlank { url },
                url = url
            )
            prefs[Keys.HISTORY] = encodeList((listOf(entry) + current).take(1000), HistoryEntry.serializer())
        }
    }

    suspend fun removeHistory(id: Long) {
        dataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.HISTORY], HistoryEntry.serializer())
            prefs[Keys.HISTORY] = encodeList(current.filterNot { it.id == id }, HistoryEntry.serializer())
        }
    }

    suspend fun clearHistory() = dataStore.edit { it.remove(Keys.HISTORY) }

    // ---- Downloads ----

    suspend fun addDownload(entry: DownloadEntry) {
        dataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.DOWNLOADS], DownloadEntry.serializer())
            prefs[Keys.DOWNLOADS] = encodeList(listOf(entry) + current, DownloadEntry.serializer())
        }
    }

    suspend fun removeDownload(id: Long) {
        dataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.DOWNLOADS], DownloadEntry.serializer())
            prefs[Keys.DOWNLOADS] = encodeList(current.filterNot { it.id == id }, DownloadEntry.serializer())
        }
    }

    // ---- Search engines ----

    suspend fun addSearchEngine(name: String, searchUrl: String) {
        if (name.isBlank() || searchUrl.isBlank()) return
        dataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.SEARCH_ENGINES], SearchEngine.serializer())
                .ifEmpty { DEFAULT_SEARCH_ENGINES }
            val engine = SearchEngine(id = nextId(), name = name, searchUrl = searchUrl)
            prefs[Keys.SEARCH_ENGINES] = encodeList(current + engine, SearchEngine.serializer())
        }
    }

    suspend fun removeSearchEngine(id: Long) {
        dataStore.edit { prefs ->
            val current = decodeList(prefs[Keys.SEARCH_ENGINES], SearchEngine.serializer())
                .ifEmpty { DEFAULT_SEARCH_ENGINES }
            val remaining = current.filterNot { it.id == id }
            val defaultId = prefs[Keys.DEFAULT_SEARCH_ENGINE_ID] ?: 1L
            if (defaultId == id) {
                prefs[Keys.DEFAULT_SEARCH_ENGINE_ID] = remaining.firstOrNull()?.id ?: 1L
            }
            prefs[Keys.SEARCH_ENGINES] = encodeList(remaining, SearchEngine.serializer())
        }
    }

    private fun <T> decodeList(raw: String?, serializer: KSerializer<T>): List<T> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(serializer), raw)
        }.getOrDefault(emptyList())
    }

    private fun <T> encodeList(list: List<T>, serializer: KSerializer<T>): String {
        return json.encodeToString(ListSerializer(serializer), list)
    }

    private fun nextId(): Long = System.currentTimeMillis() * 1000L + Random.nextInt(1000)
}
