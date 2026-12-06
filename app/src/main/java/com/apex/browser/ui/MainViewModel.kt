package com.apex.browser.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.apex.browser.ApexApplication
import com.apex.browser.data.AppSettings
import com.apex.browser.data.DEFAULT_SEARCH_ENGINES
import com.apex.browser.data.DownloadEntry
import com.apex.browser.engine.BrowserEngine
import com.apex.browser.engine.SessionListener
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebResponse
import java.lang.ref.WeakReference

class BrowserTab(
    val id: Long,
    val isPrivate: Boolean,
    val session: GeckoSession
) {
    var title by mutableStateOf("New Tab")
    var url by mutableStateOf("")
    var progress by mutableStateOf(0)
    var isLoading by mutableStateOf(false)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var isSecure by mutableStateOf(false)
    var desktopMode by mutableStateOf(false)
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as ApexApplication
    private val prefs = app.preferences
    private val engine: BrowserEngine? = app.engine
    private val downloads = app.downloads
    private val shields = app.shields

    val engineError: String? =
        if (engine == null) "GeckoView could not start on this device." else null

    val tabs = mutableStateListOf<BrowserTab>()
    var activeTab by mutableStateOf<BrowserTab?>(null)
        private set

    val settings = prefs.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val bookmarks = prefs.bookmarks.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val history = prefs.history.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val downloadsList = prefs.downloads.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val searchEngines = prefs.searchEngines.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        DEFAULT_SEARCH_ENGINES
    )

    val shieldsStats = shields.stats

    private var nextTabId = 0L
    private var activeGeckoViewRef: WeakReference<GeckoView>? = null

    /** Called by the Compose GeckoView host so tab switches/closes stay safe. */
    fun attachGeckoView(view: GeckoView) {
        activeGeckoViewRef = WeakReference(view)
    }

    fun detachGeckoView(view: GeckoView) {
        if (activeGeckoViewRef?.get() === view) activeGeckoViewRef = null
    }

    init {
        viewModelScope.launch { prefs.ensureSeeded() }
        if (engine != null) {
            newTab()
        }
    }

    // ---- Tabs ----

    fun newTab(isPrivate: Boolean = false, url: String? = null) {
        val eng = engine ?: return
        val id = ++nextTabId
        var tab: BrowserTab? = null

        val session = eng.createSession(isPrivate, object : SessionListener {
            override fun onTitle(title: String) {
                if (title.isNotBlank()) tab?.title = title
            }

            override fun onLocation(location: String) {
                tab?.let {
                    it.url = location
                    it.isSecure = location.startsWith("https://")
                }
            }

            override fun onProgress(progress: Int) {
                tab?.progress = progress
            }

            override fun onPageStart(url: String) {
                tab?.isLoading = true
            }

            override fun onPageStop(success: Boolean) {
                tab?.let {
                    it.isLoading = false
                    it.progress = 100
                    if (success && !it.isPrivate) {
                        viewModelScope.launch { prefs.addHistory(it.title, it.url) }
                    }
                }
            }

            override fun onCanGoBack(value: Boolean) {
                tab?.canGoBack = value
            }

            override fun onCanGoForward(value: Boolean) {
                tab?.canGoForward = value
            }

            override fun onTrackerBlocked(url: String) {
                shields.onBlocked(url)
            }

            override fun onDownload(response: WebResponse) {
                val name = response.uri
                    .substringAfterLast('/')
                    .substringBefore('?')
                    .ifBlank { null }
                downloads.enqueue(response.uri, name, null)
            }
        })

        val created = BrowserTab(id, isPrivate, session)
        tab = created
        tabs.add(created)
        activeTab = created

        if (!url.isNullOrBlank()) {
            created.url = url
            loadUrl(created, url)
        } else {
            loadHomepage(created)
        }
    }

    fun selectTab(tab: BrowserTab) {
        if (activeTab === tab) return
        runCatching { activeTab?.session?.setActive(false) }
        activeTab = tab
        runCatching { tab.session.setActive(true) }
    }

    fun closeTab(tab: BrowserTab) {
        // Detach the session from the view before closing it; closing a session
        // that is still attached crashes GeckoView.
        val view = activeGeckoViewRef?.get()
        if (view != null && view.session === tab.session) {
            runCatching { view.releaseSession() }
        }
        runCatching { tab.session.close() }
        tabs.remove(tab)
        if (activeTab == tab) {
            activeTab = tabs.lastOrNull()
            if (activeTab == null) {
                newTab()
            }
        }
    }

    // ---- Navigation ----

    fun loadAddress(input: String) {
        val tab = activeTab ?: return
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return
        val url = normalizeInput(trimmed)
        tab.url = url
        loadUrl(tab, url)
    }

    private fun loadUrl(tab: BrowserTab, url: String) {
        runCatching {
            if (!tab.session.isOpen) {
                val runtime = engine?.runtime ?: return@runCatching
                tab.session.open(runtime)
            }
            tab.session.setActive(true)
            tab.session.loadUri(url)
        }.onFailure {
            android.util.Log.e("MainViewModel", "Unable to load $url", it)
        }
    }

    fun goBack() {
        runCatching { activeTab?.session?.goBack() }
    }

    fun goForward() {
        runCatching { activeTab?.session?.goForward() }
    }

    fun reload() {
        runCatching { activeTab?.session?.reload() }
    }

    fun stop() {
        runCatching { activeTab?.session?.stop() }
    }

    fun goHome() {
        activeTab?.let { loadHomepage(it) }
    }

    fun toggleDesktopMode() {
        val tab = activeTab ?: return
        val desktop = !tab.desktopMode
        tab.desktopMode = desktop
        runCatching {
            tab.session.settings.setUserAgentMode(
                if (desktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            )
            tab.session.reload()
        }
    }

    private fun loadHomepage(tab: BrowserTab) {
        val home = settings.value.homepage
        if (home.isBlank() || home == "apex://newtab") {
            tab.url = ""
            tab.title = "New Tab"
        } else {
            tab.url = home
            loadUrl(tab, home)
        }
    }

    private fun normalizeInput(input: String): String {
        if (input.startsWith("http://", true) ||
            input.startsWith("https://", true) ||
            input.startsWith("about:", true) ||
            input.startsWith("file:", true)
        ) {
            return input
        }

        val looksLikeHost = !input.contains(' ') && (input.contains('.') || input == "localhost")
        if (looksLikeHost) {
            return "https://$input"
        }

        val currentSettings = settings.value
        val template = searchEngines.value
            .firstOrNull { it.id == currentSettings.defaultSearchEngineId }
            ?.searchUrl
            ?: "https://duckduckgo.com/?q=%s"

        return template.replace("%s", Uri.encode(input))
    }

    // ---- Bookmarks / History ----

    fun bookmarkCurrent() {
        val tab = activeTab ?: return
        if (tab.url.isBlank()) return
        viewModelScope.launch { prefs.addBookmark(tab.title, tab.url) }
    }

    fun removeBookmark(id: Long) {
        viewModelScope.launch { prefs.removeBookmark(id) }
    }

    fun removeHistory(id: Long) {
        viewModelScope.launch { prefs.removeHistory(id) }
    }

    fun clearHistory() {
        viewModelScope.launch { prefs.clearHistory() }
    }

    // ---- Downloads ----

    fun openDownload(entry: DownloadEntry) = downloads.open(entry)

    fun removeDownload(entry: DownloadEntry) = downloads.remove(entry)

    // ---- Search engines ----

    fun setDefaultSearchEngine(id: Long) {
        viewModelScope.launch { prefs.setDefaultSearchEngineId(id) }
    }

    fun addSearchEngine(name: String, searchUrl: String) {
        viewModelScope.launch { prefs.addSearchEngine(name, searchUrl) }
    }

    fun removeSearchEngine(id: Long) {
        viewModelScope.launch { prefs.removeSearchEngine(id) }
    }

    // ---- Settings ----

    fun setThemeMode(value: Int) = viewModelScope.launch { prefs.setThemeMode(value) }
    fun setHomepage(value: String) = viewModelScope.launch { prefs.setHomepage(value) }
    fun setSearchSuggestions(value: Boolean) = viewModelScope.launch { prefs.setSearchSuggestions(value) }
    fun setShieldsEnabled(value: Boolean) = viewModelScope.launch { prefs.setShieldsEnabled(value) }
    fun setBlockTrackers(value: Boolean) = viewModelScope.launch { prefs.setBlockTrackers(value) }
    fun setBlockCookies(value: Boolean) = viewModelScope.launch { prefs.setBlockCookies(value) }
    fun setBlockFingerprinting(value: Boolean) = viewModelScope.launch { prefs.setBlockFingerprinting(value) }
    fun setHttpsOnly(value: Boolean) = viewModelScope.launch { prefs.setHttpsOnly(value) }

    fun resetShieldsStatistics() = shields.reset()
}
