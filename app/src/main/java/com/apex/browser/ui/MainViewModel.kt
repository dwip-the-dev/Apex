package com.apex.browser.ui

import android.Manifest
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.ContentValues
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.apex.browser.ApexApplication
import com.apex.browser.MainActivity
import com.apex.browser.apexInternal.ApexPage
import com.apex.browser.apexInternal.apexPageFor
import com.apex.browser.apexInternal.canonicalApexUrl
import com.apex.browser.R
import com.apex.browser.data.AppSettings
import com.apex.browser.data.DEFAULT_SEARCH_ENGINES
import com.apex.browser.data.DownloadEntry
import com.apex.browser.data.OpenTab
import com.apex.browser.download.ApexDownloadManager
import com.apex.browser.tor.TorConfig
import com.apex.browser.engine.BrowserEngine
import com.apex.browser.tor.TorApplied
import com.apex.browser.tor.TorController
import com.apex.browser.tor.engine.TorBinaryInstaller
import com.apex.browser.tor.engine.TorEngineSource
import com.apex.browser.tor.engine.TorInstallResult
import com.apex.browser.tor.engine.TorProcessSupervisor
import com.apex.browser.engine.PromptRequest
import com.apex.browser.engine.SessionListener
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebResponse
import java.io.File
import java.lang.ref.WeakReference

/** Strips known tracking query parameters from URLs (pure, unit-tested). */
object CleanLink {
    private val TRACKING_KEYS = setOf(
        "fbclid", "gclid", "dclid", "msclkid", "twclid", "yclid", "igshid",
        "ref_src", "vero_id", "wbraid", "gbraid", "mc_cid", "mc_eid",
        "mkt_tok", "_ga", "_gl", "s_cid", "cmpid"
    )

    fun clean(url: String): String {
        val hashIndex = url.indexOf('#')
        val fragment = if (hashIndex >= 0) url.substring(hashIndex) else ""
        val withoutFragment = if (hashIndex >= 0) url.substring(0, hashIndex) else url
        val queryIndex = withoutFragment.indexOf('?')
        if (queryIndex < 0) return url
        val base = withoutFragment.substring(0, queryIndex)
        val query = withoutFragment.substring(queryIndex + 1)
        if (query.isEmpty()) return base + fragment
        val kept = query.split('&').filter { part ->
            if (part.isEmpty()) {
                false
            } else {
                val key = part.substringBefore('=').lowercase()
                !(key.startsWith("utm_") || key in TRACKING_KEYS)
            }
        }
        return if (kept.isEmpty()) base + fragment else base + "?" + kept.joinToString("&") + fragment
    }
}

class BrowserTab(
    val id: Long,
    val isPrivate: Boolean,
    val session: GeckoSession,
    // var (H5): cleared once Gecko actually opens a popup session.
    var awaitingGeckoOpen: Boolean = false
) {
    var title by mutableStateOf("New Tab")
    var url by mutableStateOf("")
    var progress by mutableStateOf(0)
    var isLoading by mutableStateOf(false)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var isSecure by mutableStateOf(false)
    var desktopMode by mutableStateOf(false)
    var scrollY by mutableStateOf(0)
    /** 0..1 while the user is pulling down from the top of the page. */
    var pullRefreshProgress by mutableStateOf(0f)
    var isPullRefreshing by mutableStateOf(false)

    /** False until the session has loaded a page (used for lazy tab restore). */
    var loadedOnce: Boolean = false
    /** True when the session was discarded to free memory (sleeping tab). */
    var discarded by mutableStateOf(false)
    var lastUsedAt: Long = System.currentTimeMillis()
    var crashCount: Int = 0
    var lastCrashAt: Long = 0L
    var isTranslated by mutableStateOf(false)
    var detectedLanguage: String? = null
    var userLanguage: String? = null
    /** Latest serialized Gecko session state (history, scroll, forms). */
    var savedState: String? = null
    var translationOffered by mutableStateOf(false)
    var translationBubbleDismissed by mutableStateOf(false)
    var selectionText by mutableStateOf<String?>(null)
    var selectionActions by mutableStateOf<Set<String>>(emptySet())
    var selectionPerformer: ((String) -> Unit)? = null
    var selectionHide: (() -> Unit)? = null
}

/** A recently closed tab that can be reopened. */
data class ClosedTab(
    val url: String,
    val title: String,
    val isPrivate: Boolean
)

/** Extension install awaiting the user's permission choice. */
data class ExtensionInstallPrompt(
    val name: String,
    val permissions: List<String>,
    val origins: List<String>,
    val result: GeckoResult<WebExtension.PermissionPromptResponse>
)

/** Long-pressed page element (link/image) for the context menu. */
data class ContextLink(
    val uri: String,
    val title: String?,
    val type: Int = GeckoSession.ContentDelegate.ContextElement.TYPE_NONE,
    val mediaUri: String = uri
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as ApexApplication
    private val prefs = app.preferences
    private val engine: BrowserEngine? = app.engine
    private val downloads = app.downloads
    private val shields = app.shields
    private val extensionManager get() = app.extensions
    private val sitePermissionManager get() = app.sitePermissions

    val extensionList = mutableStateListOf<WebExtension>()
    val sitePermissionList = mutableStateListOf<ContentPermission>()

    val engineError: String? =
        if (engine == null) "GeckoView could not start on this device." else null

    val tabs = mutableStateListOf<BrowserTab>()
    val closedTabs = mutableStateListOf<ClosedTab>()
    val jsBlockedHosts = mutableStateListOf<String>().apply { addAll(prefs.jsBlockedHosts()) }
    var activeTab by mutableStateOf<BrowserTab?>(null)
        private set

    val settings = prefs.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    /** Tor network engine: state and actions live in tor/TorController. */
    val tor = TorController(
        prefs = prefs,
        scope = viewModelScope,
        currentSettings = { settings.value },
        appliedSnapshot = {
            TorApplied(
                enabled = engine?.torApplied ?: false,
                socksHost = engine?.torSocksHostApplied ?: TorConfig.DEFAULT_HOST,
                socksPort = engine?.torSocksPortApplied ?: TorConfig.DEFAULT_PORT
            )
        },
        toast = { message -> toast(message) },
        pushTorConfig = { engine?.sendTorConfig(prefs.currentSettings()) },
        builtinSupervisor = TorProcessSupervisor(viewModelScope)
    )

    /** Pending extension-install permission prompt (null when none). */
    var extensionInstallPrompt by mutableStateOf<ExtensionInstallPrompt?>(null)
        private set

    init {
        // Extension installs need an explicit user choice: the engine
        // denies by default, so surface the prompt here instead of
        // letting installs hang or auto-approving them.
        engine?.extensionInstallPromptHandler = { extension, permissions, origins, _ ->
            // A second prompt while one is showing would drop the first
            // GeckoResult and hang that install: deny the stale one first.
            extensionInstallPrompt?.result?.complete(
                WebExtension.PermissionPromptResponse(false, false, false)
            )
            val result = GeckoResult<WebExtension.PermissionPromptResponse>()
            val name = runCatching { extension.metaData.name }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: runCatching { extension.id }.getOrNull()
                ?: "a web extension"
            extensionInstallPrompt = ExtensionInstallPrompt(
                name = name,
                permissions = permissions.toList(),
                origins = origins.toList(),
                result = result
            )
            result
        }
    }

    fun resolveExtensionInstallPrompt(allow: Boolean) {
        val prompt = extensionInstallPrompt ?: return
        extensionInstallPrompt = null
        prompt.result.complete(
            WebExtension.PermissionPromptResponse(allow, false, false)
        )
    }
    val bookmarks = prefs.bookmarks.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val readingList = prefs.readingList.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val history = prefs.history.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val downloadsList = combine(prefs.downloads, downloads.liveDownloads) { entries, live ->
        val liveById = live.associateBy { it.id }
        entries.map { entry -> liveById[entry.id] ?: entry }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val searchEngines = prefs.searchEngines.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        DEFAULT_SEARCH_ENGINES
    )

    val shieldsStats = shields.stats
    val favicons = app.favicons
    val wallpapers = app.wallpapers
    /** GeckoView prompt waiting for user input (JS dialogs, uploads, popups…). */
    var prompt by mutableStateOf<PromptRequest?>(null)
        private set

    /**
     * Host of the tab that raised [prompt], captured when it arrived.
     * PromptDialogHost must show this, not the (possibly different) active
     * tab's host, as the trusted origin for auth/text prompts.
     */
    var promptOriginHost by mutableStateOf<String?>(null)
        private set

    /** Page element the user long-pressed. */
    var contextLink by mutableStateOf<ContextLink?>(null)

    /** Set when a download notification asked to open the downloads screen. */
    var downloadsPanelRequested by mutableStateOf(false)
        private set

    /**
     * Monotonic downloads-panel request token. [downloadsPanelRequested]
     * alone cannot represent a second request made before the first was
     * consumed (true -> true is not a state change), and a plain Boolean
     * re-fires after recreation. The id makes each request distinct and
     * [consumedDownloadsPanelRequestId] makes consumption survive
     * recomposition/recreation.
     */
    var downloadsPanelRequestedId by mutableStateOf(0L)
        private set

    var consumedDownloadsPanelRequestId by mutableStateOf(0L)
        private set

    /** Local PDF file currently open in the editor, if any. */
    var editingPdfPath by mutableStateOf<String?>(null)
        private set

    /** H7: true while PdfEditorScreen is flattening/saving a PDF. */
    var pdfEditorSaving by mutableStateOf(false)
        private set

    fun updatePdfEditorSaving(saving: Boolean) {
        pdfEditorSaving = saving
    }

    var readerData by mutableStateOf<ReaderData?>(null)
        private set

    var isFullscreen by mutableStateOf(false)
        private set

    /** Rotates on every new tab so the new tab page never looks identical. */
    var wallpaperVariant by mutableStateOf(kotlin.random.Random.nextInt())
        private set

    /** Remote image/video/audio being viewed full-screen by the user. */
    var imageViewerUrl by mutableStateOf<String?>(null)
        private set

    /** Android permissions required by a queued website media request. */
    var sitePermissions by mutableStateOf<Array<String>?>(null)
        private set

    // tabId tags (M2/M3) so closing a tab can reject only its own pendings.
    private data class PendingAndroidPermission(
        val permissions: Set<String>,
        val callback: GeckoSession.PermissionDelegate.Callback,
        val tabId: Long? = null
    )

    private data class PendingMediaRequest(
        val uri: String,
        val videoSources: List<GeckoSession.PermissionDelegate.MediaSource>,
        val audioSources: List<GeckoSession.PermissionDelegate.MediaSource>,
        val callback: GeckoSession.PermissionDelegate.MediaCallback,
        val tabId: Long? = null
    )

    private val pendingAndroidPermissions = mutableListOf<PendingAndroidPermission>()
    private val pendingMediaRequests = mutableListOf<PendingMediaRequest>()
    private var siteMediaPrompt by mutableStateOf<PendingMediaRequest?>(null)
    var mediaPermissionPromptUri by mutableStateOf<String?>(null)
        private set

    var findBarVisible by mutableStateOf(false)
    var findResultText by mutableStateOf("")

    var toastMessage by mutableStateOf<String?>(null)

    // L14: monotonic id so showing the same message twice restarts the
    // BrowserScreen auto-dismiss timer (LaunchedEffect key).
    var toastId by mutableStateOf(0L)
        private set

    private var nextTabId = 0L
    private var onionRestoreToastShown = false
    private var lastNonPrivateActiveIndex = 0
    private var persistTabsJob: Job? = null
    private val persistTabsMutex = Mutex()
    private var activeGeckoViewRef: WeakReference<GeckoView>? = null

    init {
        // Favicon fetches are direct HTTP: never while Tor is enabled or
        // applied. Uses app/prefs (not `this`) so the app-scoped FaviconStore
        // does not retain this ViewModel after it is cleared.
        favicons.setNetworkGate {
            app.engine?.torApplied == true || prefs.currentSettings().torEnabled
        }
        viewModelScope.launch { prefs.ensureSeeded() }
        if (engine != null) {
            val saved = prefs.readOpenTabs()
            val activeIndex = prefs.readActiveTabIndex()
                .coerceIn(0, (saved.size - 1).coerceAtLeast(0))
            if (saved.isEmpty()) {
                newTab()
            } else {
                saved.forEachIndexed { index, savedTab ->
                    // Background restored tabs stay unopened (near-zero cost)
                    // until first selected, like Ark/Vanadium tab restore.
                    val beforeCount = tabs.size
                    newTab(
                        select = index == activeIndex,
                        loadHome = false,
                        deferOpen = index != activeIndex
                    )
                    // Cap/newTab failure: tabs.last() would be the previous
                    // restored tab; overwriting it would corrupt that tab.
                    if (tabs.size <= beforeCount) return@forEachIndexed
                    val created = tabs.last()
                    created.url = savedTab.url
                    created.savedState = savedTab.state.takeIf { it.isNotBlank() }
                    created.title = savedTab.url.substringAfter("://").substringBefore('/').ifBlank { "New Tab" }
                    if (index == activeIndex &&
                        apexPageFor(savedTab.url) == ApexPage.NONE &&
                        (savedTab.url.isNotBlank() || created.savedState != null)
                    ) {
                        loadOrRestore(created)
                    }
                }
                if (tabs.isEmpty()) newTab()
                // The restored URLs/session states were assigned after each
                // newTab() persisted; persist once more so the final state
                // (including the last restored tab) is on disk.
                persistTabs()
            }
        }

        // Keep the network-level blocker in sync with the Shields master switch.
        viewModelScope.launch {
            settings.collect {
                engine?.setShieldEnabled(it.shieldsEnabled && it.blockTrackers)
            }
        }

        // Tor: sync config to the Shield extension proxy (per-site
        // isolation) and start the selected daemon when this process
        // runs on Tor (built-in by default since Part 4, else Orbot).
        engine?.let { eng ->
            eng.sendTorConfig(prefs.currentSettings())
            if (eng.torApplied && !tor.restartPending()) {
                if (prefs.currentSettings().torEngineSource == TorEngineSource.BUILTIN) {
                    // H7: a fresh install has no built-in binary yet (or a
                    // stale one from an older build), so startBuiltinTor
                    // alone would strand Tor. Install first, then start.
                    // isStale does file/jar IO, so it runs off the main
                    // thread. Orbot branch unchanged.
                    viewModelScope.launch {
                        val needsInstall = kotlinx.coroutines.withContext(
                            kotlinx.coroutines.Dispatchers.IO
                        ) { TorBinaryInstaller.isStale(app) }
                        if (!needsInstall) {
                            tor.startBuiltinTor(app)
                        } else {
                            // Go through TorController so install/delete
                            // single-flight guards and progress state apply
                            // (direct installer calls bypassed them).
                            when (val result = tor.installBuiltinTorAwait(app)) {
                                is TorInstallResult.Installed -> tor.startBuiltinTor(app)
                                TorInstallResult.AssetMissing ->
                                    toast("No built-in tor binary for this device — use Orbot")
                                is TorInstallResult.Failed ->
                                    toast("Built-in tor install failed: ${result.message}")
                                null -> { /* install/delete already in flight via TorController */ }
                            }
                        }
                    }
                } else {
                    tor.autoStartOrbot(app)
                }
            }
        }
        viewModelScope.launch {
            kotlinx.coroutines.delay(500)
            engine?.setShieldEnabled(settings.value.shieldsEnabled && settings.value.blockTrackers)
        }

        // Sleeping tabs: discard background sessions idle for 30 minutes so
        // dozens of open tabs cannot exhaust memory and get the app killed.
        viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(60_000L)
                // H6: expire popup tabs Gecko never opened (stuck
                // awaiting-open placeholders) older than ~30s. The loop
                // ticks every 60s, so effective expiry is 30-90s.
                val nowForPopup = System.currentTimeMillis()
                tabs.filter { tab ->
                    tab.awaitingGeckoOpen && !tab.session.isOpen &&
                        tab.lastUsedAt < nowForPopup - POPUP_OPEN_TIMEOUT_MS
                }.forEach { closeTab(it) }
                val cutoff = System.currentTimeMillis() - IDLE_DISCARD_MS
                tabs.filter { tab ->
                    tab !== activeTab &&
                        !tab.isPrivate &&
                        !tab.discarded &&
                        !tab.isLoading &&
                        tab.lastUsedAt < cutoff
                }.forEach { discardTab(it) }
            }
        }
    }

    // ---- GeckoView host wiring ----

    fun attachGeckoView(view: GeckoView) {
        activeGeckoViewRef = WeakReference(view)
    }

    fun detachGeckoView(view: GeckoView): Boolean {
        if (activeGeckoViewRef?.get() === view) {
            activeGeckoViewRef = null
            return true
        }
        return false
    }

    fun toast(message: String) {
        toastMessage = message
        toastId++
    }

    fun clearToast() {
        toastMessage = null
    }

    /** Picks the next home wallpaper, always different from the one on screen. */
    fun rotateWallpaper() {
        wallpaperVariant = nextWallpaperVariant()
    }

    private fun nextWallpaperVariant(): Int {
        var next = wallpaperVariant
        while (next == wallpaperVariant) {
            next = kotlin.random.Random.nextInt()
        }
        return next
    }

    // ---- Tabs ----

    fun newTab(
        isPrivate: Boolean = false,
        url: String? = null,
        select: Boolean = true,
        loadHome: Boolean = true,
        awaitGeckoOpen: Boolean = false,
        deferOpen: Boolean = false
    ) {
        val eng = engine ?: return
        // H6: hard tab cap (popups fail closed via newTabForPopup's size
        // check when this returns without adding a tab).
        if (tabs.size >= MAX_TABS) {
            toast("Too many tabs")
            return
        }
        val id = ++nextTabId
        wallpaperVariant = nextWallpaperVariant()
        var tab: BrowserTab? = null

        val session = eng.createSession(
            isPrivate,
            object : SessionListener {
            override fun onTitle(title: String) {
                if (title.isNotBlank()) tab?.title = title
            }

            override fun onLocation(url: String) {
                tab?.let {
                    // Internal apex:// pages clear the web view to about:blank;
                    // never let that erase the apex:// URL being displayed.
                    if (url == "about:blank" && it.url.startsWith("apex://", ignoreCase = true)) {
                        return@let
                    }
                    // Keep the native new-tab page visible for empty documents.
                    if (url != "about:blank" && url != it.url) {
                        it.scrollY = 0
                        it.pullRefreshProgress = 0f
                        it.isPullRefreshing = false
                        it.isTranslated = false
                        it.detectedLanguage = null
                        it.translationOffered = false
                        it.translationBubbleDismissed = false
                        it.selectionText = null
                        it.selectionActions = emptySet()
                        it.selectionPerformer = null
                        it.selectionHide = null
                    }
                    // about:blank is a transient history entry (e.g. the
                    // session's initial page when navigating back): never
                    // erase a real web URL for it, or the tab corrupts
                    // into a blank-url "new tab" with a stale title.
                    it.url = if (url.equals("about:blank", ignoreCase = true)) {
                        it.url
                    } else {
                        url
                    }
                    it.isSecure = url.startsWith("https://", ignoreCase = true)
                    // H5/H1: Gecko has opened this session (popup or
                    // deferred restore), and the JS-block host must be
                    // re-derived from the now-current URL.
                    if (it.session.isOpen) it.awaitingGeckoOpen = false
                    applyJsSetting(it)
                }
            }

            override fun onScrollChanged(scrollX: Int, scrollY: Int) {
                tab?.scrollY = scrollY.coerceAtLeast(0)
            }

            override fun onTranslationStateChanged(
                translated: Boolean,
                docLang: String?,
                userLang: String?
            ) {
                tab?.let {
                    it.isTranslated = translated
                    if (!docLang.isNullOrBlank()) it.detectedLanguage = docLang
                    if (!userLang.isNullOrBlank()) it.userLanguage = userLang
                }
            }

            override fun onSessionState(state: String?) {
                if (!state.isNullOrBlank()) tab?.savedState = state
            }

            override fun onTranslationOffer() {
                tab?.let {
                    it.translationOffered = true
                    it.translationBubbleDismissed = false
                }
            }

            override fun onSelectionChanged(
                text: String,
                actions: Set<String>,
                perform: (String) -> Unit,
                hide: () -> Unit
            ) {
                tab?.let {
                    it.selectionText = text
                    it.selectionActions = actions
                    it.selectionPerformer = perform
                    it.selectionHide = hide
                }
            }

            override fun onSelectionHidden() {
                tab?.let {
                    it.selectionText = null
                    it.selectionActions = emptySet()
                    it.selectionPerformer = null
                    it.selectionHide = null
                }
            }

            override fun onProgress(progress: Int) {
                tab?.progress = progress
            }

            override fun onPageStart(url: String) {
                tab?.let {
                    it.isLoading = true
                    it.loadedOnce = true
                    if (it.session.isOpen) it.awaitingGeckoOpen = false
                }
            }

            override fun onPageStop(success: Boolean) {
                tab?.let {
                    it.isLoading = false
                    it.isPullRefreshing = false
                    it.pullRefreshProgress = 0f
                    it.progress = 100
                    it.lastUsedAt = System.currentTimeMillis()
                    if (success) it.crashCount = 0
                    if (success && !it.isPrivate) {
                        // Snapshot before launching: the tab may navigate
                        // before the coroutine runs.
                        val title = it.title
                        val url = it.url
                        viewModelScope.launch { prefs.addHistory(title, url) }
                    }
                    persistTabs()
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
                // Stream the body Gecko already fetched: re-requesting the URL
                // bare loses cookies/headers and one-time signed links, which
                // is why downloads used to die after the first burst.
                fun header(name: String): String? = response.headers.entries
                    .firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
                val mimeType = header("Content-Type")?.substringBefore(';')?.trim()
                val totalBytes = header("Content-Length")?.trim()?.toLongOrNull() ?: -1L
                val disposition = header("Content-Disposition").orEmpty()
                val dispositionName = Regex("""filename\*=(?:UTF-8'')?([^;]+)""", RegexOption.IGNORE_CASE)
                    .find(disposition)?.groupValues?.getOrNull(1)
                    ?.trim()?.trim('"')
                    ?.let { runCatching { Uri.decode(it) }.getOrNull() }
                val plainName = Regex("""filename="([^"]+)"""", RegexOption.IGNORE_CASE)
                    .find(disposition)?.groupValues?.getOrNull(1)
                val urlName = response.uri
                    .substringAfterLast('/')
                    .substringBefore('?')
                    .substringBefore('#')
                    .let { runCatching { Uri.decode(it) }.getOrNull() ?: it }
                    .ifBlank { null }
                val fileName = dispositionName ?: plainName ?: urlName
                val body = response.body
                // H8: never persist a private tab's URL as a download referer.
                val referer = if (tab?.isPrivate == true) null else tab?.url
                val started = if (body != null) {
                    response.setReadTimeoutMillis(0L)
                    downloads.enqueueStream(
                        url = response.uri,
                        suggestedName = fileName,
                        mimeType = mimeType,
                        totalBytes = totalBytes,
                        input = body,
                        referer = referer
                    )
                } else if (isDirectDownloadBlocked(
                        response.uri,
                        torMessage = "Download blocked under Tor (no direct fetch)"
                    )
                ) {
                    // No Gecko body to stream: a DownloadManager fetch would
                    // bypass Tor. Fail closed rather than leak the real IP.
                    null
                } else {
                    downloads.enqueue(
                        url = response.uri,
                        suggestedName = fileName,
                        mimeType = mimeType,
                        referer = referer
                    )
                }
                if (started != null) {
                    toast("Download started")
                }
            }

            override fun onFullscreen(fullscreen: Boolean) {
                // A background tab's fullscreen event must not hide the
                // chrome of (or get exited via) the foreground tab.
                if (tab == null || activeTab === tab) {
                    isFullscreen = fullscreen
                }
            }

            override fun onPrompt(request: PromptRequest) {
                // A prompt raised by a background tab must never be shown
                // over (and answered as if from) the foreground tab.
                if (tab != null && activeTab !== tab) {
                    runCatching { request.dismiss() }
                    return
                }
                // H2: never orphan the previous prompt — its page would stay
                // blocked forever behind a dialog nobody can answer.
                runCatching { prompt?.dismiss() }
                prompt = request
                promptOriginHost = tab?.url?.let {
                    runCatching { Uri.parse(it).host }.getOrNull()
                }
            }

            override fun onContextMenu(element: GeckoSession.ContentDelegate.ContextElement) {
                // Background tabs must not raise a context menu over the
                // foreground page (or supply its privacy state).
                if (tab != null && activeTab !== tab) return
                val uri = element.linkUri?.takeIf { it.isNotBlank() }
                    ?: element.srcUri?.takeIf { it.isNotBlank() }
                    ?: return
                val media = element.srcUri?.takeIf { it.isNotBlank() } ?: uri
                contextLink = ContextLink(uri, element.title, element.type, media)
            }

            override fun onCloseRequest() {
                tab?.let { closeTab(it) }
            }

            override fun onCrash() {
                val crashed = tab ?: return
                val now = System.currentTimeMillis()
                if (now - crashed.lastCrashAt > CRASH_WINDOW_MS) crashed.crashCount = 0
                crashed.lastCrashAt = now
                crashed.crashCount++
                crashed.isLoading = false
                crashed.isPullRefreshing = false
                if (crashed.crashCount <= MAX_AUTO_CRASH_RELOADS) {
                    toast("This tab crashed. Reloading…")
                    reload(crashed)
                } else {
                    // Stop the crash/reload loop; a manual reload resets it.
                    toast("This page keeps crashing. Tap reload to try again.")
                }
            }

            override fun onNewSession(uri: String): GeckoSession? {
                return newTabForPopup(isPrivate = tab?.isPrivate == true)?.session
            }

            override fun onAndroidPermissions(
                permissions: Array<String>,
                callback: GeckoSession.PermissionDelegate.Callback
            ) {
                // A background tab must not pop a system permission dialog
                // over the foreground tab.
                if (tab != null && activeTab !== tab) {
                    callback.reject()
                    return
                }
                val requested = permissions.toSet()
                val alreadyGranted = requested.filterTo(mutableSetOf()) {
                    ContextCompat.checkSelfPermission(app, it) == PackageManager.PERMISSION_GRANTED
                }
                if (alreadyGranted.containsAll(requested)) {
                    callback.grant()
                } else {
                    pendingAndroidPermissions += PendingAndroidPermission(requested, callback, tab?.id)
                    val missing = requested - alreadyGranted
                    updateSitePermissionsRequest(missing)
                }
            }

            override fun onMediaPermissionRequest(
                uri: String,
                video: Array<GeckoSession.PermissionDelegate.MediaSource>?,
                audio: Array<GeckoSession.PermissionDelegate.MediaSource>?,
                callback: GeckoSession.PermissionDelegate.MediaCallback
            ) {
                // Same origin-confusion guard as prompts: never show (or
                // queue for display over) a different tab than the asker.
                if (tab != null && activeTab !== tab) {
                    callback.reject()
                    return
                }
                val request = PendingMediaRequest(
                    uri, video?.toList().orEmpty(), audio?.toList().orEmpty(), callback, tab?.id
                )
                if (request.videoSources.isEmpty() && request.audioSources.isEmpty()) {
                    callback.reject()
                    return
                }
                pendingMediaRequests += request
                val requestedAndroidPermissions = buildSet {
                    if (request.videoSources.any { it.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_CAMERA }) {
                        add(Manifest.permission.CAMERA)
                    }
                    if (request.audioSources.any { it.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_MICROPHONE }) {
                        add(Manifest.permission.RECORD_AUDIO)
                    }
                }
                val missing = requestedAndroidPermissions.filterNotTo(mutableSetOf()) {
                    ContextCompat.checkSelfPermission(app, it) == PackageManager.PERMISSION_GRANTED
                }
                if (missing.isNotEmpty()) {
                    updateSitePermissionsRequest(missing)
                } else {
                    showMediaSitePrompt(request)
                }
            }
        },
            openSession = !awaitGeckoOpen && !deferOpen
        )

        val created = BrowserTab(id, isPrivate, session, awaitGeckoOpen)
        created.discarded = deferOpen
        created.lastUsedAt = System.currentTimeMillis()
        tab = created
        tabs.add(created)
        if (select) {
            // Selecting a new tab (popup, menu "new tab", search-selection)
            // must not leave the previous tab's reader/PDF/prompt/find/
            // fullscreen overlays showing over this tab. Runs while
            // activeTab is still the outgoing tab.
            if (activeTab != null && activeTab !== created) {
                clearTransientOverlaysForCurrentTab()
                // Suspend the outgoing session so its media/timers do not
                // keep running in the background.
                runCatching { activeTab?.session?.setActive(false) }
            }
            activeTab = created
        }

        applyPrivacyToSession(created)

        if (!url.isNullOrBlank()) {
            created.url = url
            // M7: a refused load must not leave the tab pointing at a page
            // that never loaded.
            if (!loadUrl(created, url)) created.url = ""
        } else if (loadHome) {
            loadHomepage(created)
        }
        persistTabs()
    }

    /** Creates a tab and returns it (used for window.open). */
    private fun newTabForPopup(isPrivate: Boolean): BrowserTab? {
        val before = tabs.size
        // Gecko opens and loads the popup session itself; it must be unopened.
        newTab(
            isPrivate = isPrivate,
            select = true,
            loadHome = false,
            awaitGeckoOpen = true
        )
        return if (tabs.size > before) tabs.last() else null
    }

    fun selectTab(tab: BrowserTab) {
        if (activeTab === tab) return
        // Never activate a closed/stale tab object (its session is freed).
        if (tab !in tabs) return
        val outgoing = activeTab
        if (outgoing != null) {
            // The outgoing tab's prompt/reader/PDF/media/find/fullscreen
            // overlays and its pending permission/media callbacks must not
            // survive over (or be answered from) the incoming tab. Runs
            // while activeTab is still the outgoing tab so hideFindBar /
            // exitFullscreen act on its session.
            clearTransientOverlaysForCurrentTab()
            rejectPendingsForTab(outgoing.id)
        } else {
            siteMediaPrompt?.callback?.reject()
            siteMediaPrompt = null
            mediaPermissionPromptUri = null
        }
        runCatching { outgoing?.session?.setActive(false) }
        activeTab = tab
        tab.lastUsedAt = System.currentTimeMillis()
        runCatching { tab.session.setActive(true) }
        // Restored/discarded tabs only (re)load when first selected.
        if ((tab.discarded || !tab.loadedOnce) &&
            (tab.url.isNotBlank() || !tab.savedState.isNullOrBlank())
        ) {
            tab.discarded = false
            loadOrRestore(tab)
        } else {
            tab.discarded = false
        }
        persistTabs()
    }

    /** #30: switch to an existing tab by id (address/home suggestions). */
    fun selectTabById(id: Long) {
        val tab = tabs.firstOrNull { it.id == id } ?: return
        selectTab(tab)
    }

    /** Frees a background tab's session while keeping its place and URL. */
    fun discardTab(tab: BrowserTab) {
        // H5 snapshot note: tab.savedState is kept current by the engine's
        // onSessionStateChange callback, so discarding here preserves the
        // latest serialized state without a synchronous (unavailable) grab.
        if (tab === activeTab || tab.isPrivate || tab.discarded || tab.isLoading || tab !in tabs) return
        runCatching { tab.session.setActive(false) }
        runCatching { tab.session.close() }
        tab.loadedOnce = false
        tab.discarded = true
        persistTabs()
    }

    /** Discards every background tab session (memory-pressure relief). */
    fun discardBackgroundTabs() {
        tabs.filter { it !== activeTab && !it.isPrivate && !it.discarded }
            .forEach { discardTab(it) }
    }

    fun reopenClosedTab() {
        val closed = closedTabs.lastOrNull() ?: return
        val beforeCount = tabs.size
        newTab(isPrivate = closed.isPrivate, url = closed.url.takeIf { it.isNotBlank() })
        // At the tab cap newTab() adds nothing: keep the closed entry so the
        // user can retry after closing a tab (it used to be lost forever).
        if (tabs.size <= beforeCount) return
        if (closedTabs.lastOrNull() === closed) closedTabs.removeLastOrNull()
        val created = tabs.last()
        if (closed.title.isNotBlank()) created.title = closed.title
    }

    fun duplicateTab(tab: BrowserTab) {
        newTab(isPrivate = tab.isPrivate, url = tab.url.takeIf { it.isNotBlank() })
    }

    /** Closes tabs whose URL is already open elsewhere (keeps the active
     *  tab and the first copy of each URL). Returns how many were closed. */
    fun closeDuplicateTabs(): Int {
        val seen = mutableSetOf<String>()
        val duplicates = mutableListOf<BrowserTab>()
        val ordered = listOfNotNull(activeTab) + tabs.filter { it !== activeTab }
        for (tab in ordered) {
            val key = tab.url.trim()
            if (key.isEmpty()) continue
            if (!seen.add(key)) duplicates += tab
        }
        duplicates.forEach { closeTab(it) }
        if (duplicates.isNotEmpty()) {
            toast(
                if (duplicates.size == 1) "Closed 1 duplicate tab"
                else "Closed ${duplicates.size} duplicate tabs"
            )
        } else {
            toast("No duplicate tabs")
        }
        return duplicates.size
    }

    /** Closes every private tab (one tap from the Tabs sheet). */
    fun closePrivateTabs() {
        val private = tabs.filter { it.isPrivate }
        if (private.isEmpty()) {
            toast("No private tabs open")
            return
        }
        private.forEach { closeTab(it) }
        toast(
            if (private.size == 1) "Closed 1 private tab"
            else "Closed ${private.size} private tabs"
        )
    }

    /** Switches to the next/previous tab (address-bar swipe gesture). */
    fun switchTabByOffset(offset: Int) {
        if (tabs.size < 2) return
        val index = tabs.indexOf(activeTab)
        if (index < 0) return
        selectTab(tabs[(index + offset).mod(tabs.size)])
    }

    fun closeActiveTabOrGoBack(): Boolean {
        val tab = activeTab ?: return false
        // Mirror the BrowserScreen back chain: internal pages go home first,
        // then real-page history, then page home. History must not be used
        // on internal/blank pages — their about:blank load leaves a stale
        // canGoBack that would ping-pong home <-> previous page forever.
        val page = apexPageFor(tab.url)
        if (page == ApexPage.TOOLS || page == ApexPage.GAMES || page == ApexPage.DOCS ||
            page == ApexPage.CHANGELOG
        ) {
            loadAddress("apex://home")
            return true
        }
        if (page == ApexPage.NONE && tab.url.isNotBlank() && tab.canGoBack) {
            runCatching { tab.session.goBack() }
            return true
        }
        if (page == ApexPage.NONE && tab.url.isNotBlank()) {
            goHome()
            return true
        }
        if (tabs.size > 1) {
            closeTab(tab)
            return true
        }
        return false
    }

    /** M2/M3: reject permission/media pendings owned by [tabId] (all when null). */
    private fun rejectPendingsForTab(tabId: Long?) {
        val androidOwned = pendingAndroidPermissions.filter {
            tabId == null || it.tabId == tabId || it.tabId == null
        }
        // Only untagged entries are rejected on close-all; for a single tab
        // untagged entries cannot be proven foreign, so keep them unless
        // tabId is null (close-all / onCleared).
        val androidToReject = if (tabId == null) androidOwned else androidOwned.filter { it.tabId == tabId }
        pendingAndroidPermissions.removeAll(androidToReject.toSet())
        androidToReject.forEach { runCatching { it.callback.reject() } }
        refreshSitePermissionsState()
        val mediaOwned = pendingMediaRequests.filter { tabId == null || it.tabId == tabId }
        pendingMediaRequests.removeAll(mediaOwned.toSet())
        mediaOwned.forEach { runCatching { it.callback.reject() } }
        val promptRequest = siteMediaPrompt
        if (promptRequest != null && (tabId == null || promptRequest.tabId == tabId)) {
            runCatching { promptRequest.callback.reject() }
            siteMediaPrompt = null
            mediaPermissionPromptUri = null
        }
    }

    /**
     * Requests Android permissions without reassigning [sitePermissions]
     * when the merged set is unchanged. MainActivity launches the system
     * dialog from a LaunchedEffect keyed on the array instance, so a fresh
     * (equal-content) array would launch a second request while the first
     * is still in flight.
     */
    private fun updateSitePermissionsRequest(missing: Set<String>) {
        if (missing.isEmpty()) return
        val merged = (sitePermissions?.toSet().orEmpty() + missing)
        if (merged == sitePermissions?.toSet()) return
        sitePermissions = merged.toTypedArray()
    }

    /** Recomputes [sitePermissions] from remaining pendings, keeping the
     *  same array instance when the content is unchanged (see above). */
    private fun refreshSitePermissionsState() {
        val desired = pendingAndroidPermissions.flatMap { it.permissions }.toSet()
        if (desired.isEmpty()) {
            if (sitePermissions != null) sitePermissions = null
            return
        }
        if (desired == sitePermissions?.toSet()) return
        sitePermissions = desired.toTypedArray()
    }

    /**
     * Clears global overlays owned by the *current* active tab. Call before
     * [activeTab] changes (tab switch, new selected tab, same-tab
     * navigation via loadAddress) so hideFindBar/exitFullscreen act on the
     * outgoing tab's session. A PDF save in flight is not torn down: the
     * editor stays until it finishes, then onPdfEditedSaved clears it.
     */
    private fun clearTransientOverlaysForCurrentTab() {
        runCatching { prompt?.dismiss() }
        prompt = null
        promptOriginHost = null
        contextLink = null
        if (findBarVisible) hideFindBar()
        if (isFullscreen) exitFullscreen()
        readerData = null
        if (!pdfEditorSaving) clearEditingPdf()
        imageViewerUrl = null
        // Pending permission/media callbacks belong to the page being left
        // (switch/navigation); answer them fail-closed instead of letting
        // their dialogs surface over the incoming page.
        activeTab?.id?.let { rejectPendingsForTab(it) }
    }

    /**
     * M2/M3: clear global transient UI (prompt/find/reader/PDF/media) that
     * belonged to the active tab, so a closed tab's dialog never lingers
     * over its successor. Called for the active tab in closeTab and for
     * everything in closeAllTabs (tabId = null there).
     */
    private fun dismissTransientUiForActiveTab(tab: BrowserTab) {
        if (activeTab !== tab) return
        runCatching { prompt?.dismiss() }
        prompt = null
        promptOriginHost = null
        contextLink = null
        if (findBarVisible) hideFindBar()
        runCatching { tab.session.exitFullScreen() }
        isFullscreen = false
        readerData = null
        // Never delete the editor's source file / tear down its renderer
        // while a save is flattening it on IO.
        if (!pdfEditorSaving) clearEditingPdf()
        imageViewerUrl = null
    }

    fun closeTab(tab: BrowserTab) {
        // Double-close (double-tap X, window.close racing a manual close)
        // must not add a duplicate closed-tab entry or re-close a session.
        if (tab !in tabs) return
        if (tab.url.isNotBlank()) {
            closedTabs.add(0, ClosedTab(tab.url, tab.title, tab.isPrivate))
            while (closedTabs.size > MAX_CLOSED_TABS) closedTabs.removeLast()
        }
        dismissTransientUiForActiveTab(tab)
        rejectPendingsForTab(tab.id)
        val view = activeGeckoViewRef?.get()
        if (view != null && view.session === tab.session) {
            runCatching { view.releaseSession() }
        }
        runCatching { tab.session.setActive(false) }
        runCatching { tab.session.close() }
        tabs.remove(tab)
        if (activeTab == tab) {
            // L4: most-recently-used remaining tab, not simply the last one.
            val next = tabs.maxByOrNull { it.lastUsedAt }
            activeTab = next
            if (next == null) {
                newTab()
            } else {
                next.lastUsedAt = System.currentTimeMillis()
                runCatching { next.session.setActive(true) }
                if ((next.discarded || !next.loadedOnce) &&
                    (next.url.isNotBlank() || !next.savedState.isNullOrBlank())
                ) {
                    next.discarded = false
                    loadOrRestore(next)
                } else {
                    next.discarded = false
                }
            }
        }
        persistTabs()
    }

    fun closeOtherTabs(tab: BrowserTab) {
        if (tab !in tabs) return
        val outgoing = activeTab
        tabs.filter { it !== tab }.forEach { removed ->
            if (removed.url.isNotBlank()) {
                closedTabs.add(0, ClosedTab(removed.url, removed.title, removed.isPrivate))
                while (closedTabs.size > MAX_CLOSED_TABS) closedTabs.removeLast()
            }
            // Answer every permission/media callback owned by a dying tab;
            // leaving them queued would let a dead tab's prompt surface
            // over the kept tab (or hang its page forever).
            rejectPendingsForTab(removed.id)
            detachIfAttached(removed)
            runCatching { removed.session.setActive(false) }
            runCatching { removed.session.close() }
        }
        tabs.removeAll { it !== tab }
        if (outgoing != null && outgoing !== tab) {
            // Still points at the outgoing tab here: clears its overlays.
            clearTransientOverlaysForCurrentTab()
        }
        activeTab = tab
        tab.lastUsedAt = System.currentTimeMillis()
        runCatching { tab.session.setActive(true) }
        if ((tab.discarded || !tab.loadedOnce) &&
            (tab.url.isNotBlank() || !tab.savedState.isNullOrBlank())
        ) {
            tab.discarded = false
            loadOrRestore(tab)
        } else {
            tab.discarded = false
        }
        persistTabs()
    }

    fun closeAllTabs() {
        val outgoing = activeTab
        if (outgoing != null) {
            dismissTransientUiForActiveTab(outgoing)
        } else {
            clearTransientOverlaysForCurrentTab()
        }
        rejectPendingsForTab(null)
        tabs.forEach {
            detachIfAttached(it)
            runCatching { it.session.close() }
        }
        tabs.clear()
        activeTab = null
        newTab()
        persistTabs()
    }

    private fun detachIfAttached(tab: BrowserTab) {
        val view = activeGeckoViewRef?.get() ?: return
        if (view.session === tab.session) {
            runCatching { view.releaseSession() }
        }
    }

    /** Saves normal (non-private) tabs so they survive an app restart. */
    private fun persistTabs() {
        val normal = tabs.filter { !it.isPrivate }
        val active = activeTab
        // M1: snapshot synchronously on the calling thread — tab fields are
        // Compose state mutated from the UI thread, so reading them later
        // on IO raced navigation. Session-state strings are legitimately
        // large, so they are no longer truncated to 200k.
        val snapshot = normal.map {
            OpenTab(it.url, it.isPrivate, it.savedState.orEmpty())
        }
        val index = if (active != null && !active.isPrivate) {
            normal.indexOf(active).coerceAtLeast(0).also { lastNonPrivateActiveIndex = it }
        } else {
            // Active tab is private (or none): keep persisting the last
            // non-private active position instead of forcing index 0.
            lastNonPrivateActiveIndex.coerceIn(0, (normal.size - 1).coerceAtLeast(0))
        }
        // M1: serialize writes — cancel the queued predecessor and guard the
        // actual commit with a mutex so snapshots cannot land out of order.
        persistTabsJob?.cancel()
        persistTabsJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            persistTabsMutex.withLock {
                runCatching {
                    prefs.saveOpenTabs(snapshot, index)
                }.onFailure { Log.w(TAG, "Unable to persist tabs", it) }
            }
        }
    }

    // ---- Navigation ----

    fun loadAddress(input: String) {
        val tab = activeTab ?: return
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return
        // Navigating this tab invalidates overlays bound to its old page
        // (reader/PDF/media/prompt/find/fullscreen). External VIEW intents
        // in particular can arrive while such an overlay is still up.
        clearTransientOverlaysForCurrentTab()
        canonicalApexUrl(trimmed)?.let { canonical ->
            navigateInternal(tab, canonical)
            return
        }
        val url = normalizeInput(trimmed)
        // M7: only keep the new tab.url if the load guard lets it through.
        val previousUrl = tab.url
        tab.url = url
        if (!loadUrl(tab, url)) tab.url = previousUrl
    }

    /**
     * M17: deep-link entry point. An external VIEW intent must never take
     * over a private tab — open a fresh normal tab first, then load there.
     */
    fun loadAddressFromExternal(input: String) {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return
        // Defense in depth (MainActivity whitelists too): only http/https
        // and canonical apex:// pages may enter from an external intent.
        // file:/javascript:/data:/intent:/unknown schemes never load or
        // even become a search query in the current tab.
        when (trimmed.substringBefore(':').lowercase()) {
            "http", "https" -> Unit
            "apex" -> if (canonicalApexUrl(trimmed) == null) return
            else -> return
        }
        if (activeTab?.isPrivate == true) {
            newTab(isPrivate = false, select = true, loadHome = false)
            // At the tab cap the fresh normal tab could not be created;
            // fail closed instead of taking over the private tab.
            if (activeTab?.isPrivate == true) return
        }
        loadAddress(trimmed)
    }

    /** Shows a native apex:// page (home/tools/games) in this tab. */
    private fun navigateInternal(tab: BrowserTab, canonical: String) {
        tab.url = canonical
        tab.title = when (apexPageFor(canonical)) {
            ApexPage.TOOLS -> "Tools"
            ApexPage.GAMES -> "Games"
            ApexPage.DOCS -> "Docs"
            ApexPage.CHANGELOG -> "Changelog"
            else -> "New Tab"
        }
        tab.scrollY = 0
        tab.pullRefreshProgress = 0f
        tab.isPullRefreshing = false
        tab.isTranslated = false
        tab.detectedLanguage = null
        tab.translationOffered = false
        tab.translationBubbleDismissed = false
        tab.selectionText = null
        tab.selectionActions = emptySet()
        tab.selectionPerformer = null
        tab.selectionHide = null
        tab.loadedOnce = false
        tab.discarded = false
        // A native page has no Gecko session state; keeping the previous
        // web page's savedState would persist (and on restore resurrect)
        // stale history under the apex:// URL.
        tab.savedState = null
        runCatching {
            if (tab.session.isOpen) tab.session.loadUri("about:blank")
        }
        persistTabs()
    }

    /** Restores full session state (history/scroll/forms) when available. */
    private fun loadOrRestore(tab: BrowserTab) {
        if (apexPageFor(tab.url) != ApexPage.NONE) return
        // C2: a restored .onion tab must not restoreState/load when Tor
        // routing is not applied in this process — either path would send
        // the onion name out over direct DNS. Toast once per VM lifetime.
        if (TorConfig.isOnionUrl(tab.url) && !tor.routingApplied()) {
            if (!onionRestoreToastShown) {
                onionRestoreToastShown = true
                toast(
                    if (settings.value.torEnabled) {
                        "Tor is on but not applied yet — restart Apex, then open .onion sites"
                    } else {
                        "Turn on Tor in Settings to open .onion sites safely"
                    }
                )
            }
            return
        }
        // H5: a discarded session must be opened before restoreState, unless
        // Gecko owns the open (awaiting popup) in which case deferred
        // restore is left to Gecko's own load.
        if (tab.awaitingGeckoOpen && !tab.session.isOpen) return
        if (!tab.session.isOpen) {
            runCatching { engine?.runtime?.let { tab.session.open(it) } }
        }
        val state = tab.savedState
        if (!state.isNullOrBlank()) {
            val restored = runCatching {
                val parsed = GeckoSession.SessionState.fromString(state)
                    ?: return@runCatching false
                tab.session.restoreState(parsed)
                true
            }.getOrDefault(false)
            if (restored) {
                tab.loadedOnce = true
                tab.discarded = false
                return
            }
        }
        if (tab.url.isNotBlank()) loadUrl(tab, tab.url)
    }

    /** H4: positive top-level whitelist — http/https/about:blank only. */
    private fun isSafeTopLevelUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.equals("about:blank", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
    }

    /**
     * M13: one guard for every direct (non-Gecko) fetch path — a fetch by
     * DownloadManager/HttpURLConnection bypasses the Tor proxy, so block
     * when Tor routing is applied, and block .onion whenever it is not.
     * Returns true (and toasts) when the fetch must be refused.
     */
    private fun isDirectDownloadBlocked(
        url: String,
        torMessage: String = "Tor is on: downloads must start from the page itself so they stay on Tor"
    ): Boolean {
        if (url.isBlank()) return true
        // Tor enabled but not yet applied (restart pending) still counts:
        // a direct fetch would leak the real IP outside the proxy.
        if (settings.value.torEnabled || tor.routingApplied()) {
            toast(torMessage)
            return true
        }
        if (TorConfig.isOnionUrl(url)) {
            toast("Turn on Tor in Settings to open .onion sites safely")
            return true
        }
        return false
    }

    /** Returns true when a load was actually initiated (M7 rollback aid). */
    private fun loadUrl(tab: BrowserTab, url: String): Boolean {
        // Internal apex:// pages are native Compose screens, never Gecko
        // loads; everything non-http(s)/about:blank is refused outright
        // (file:/javascript:/data: local-disclosure guard, H4).
        if (url.startsWith("apex://", ignoreCase = true)) {
            runCatching {
                if (tab.session.isOpen) tab.session.loadUri("about:blank")
            }
            return true
        }
        if (!isSafeTopLevelUrl(url)) return false
        // Fail closed for .onion: without Tor routing applied, Gecko would
        // send the name to the local DNS resolver and leak the lookup.
        if (TorConfig.isOnionUrl(url) && !tor.routingApplied()) {
            toast(
                if (settings.value.torEnabled) {
                    "Tor is on but not applied yet — restart Apex, then open .onion sites"
                } else {
                    "Turn on Tor in Settings to open .onion sites safely"
                }
            )
            return false
        }
        // A popup session belongs to Gecko until it opens it.
        if (tab.awaitingGeckoOpen && !tab.session.isOpen) return false
        // Onion services often have no TLS cert (Tor already encrypts the
        // transport), so HTTPS-only upgrades skip them.
        val target = if (settings.value.httpsOnly && !TorConfig.isOnionUrl(url) &&
            url.startsWith("http://", ignoreCase = true)
        ) {
            // M14: route through ShieldsManager (single stats owner).
            shields.recordHttpsUpgrade()
            "https://" + url.substring(7)
        } else {
            url
        }
        val loaded = runCatching {
            if (!tab.session.isOpen) {
                val runtime = engine?.runtime ?: return@runCatching false
                tab.session.open(runtime)
            }
            tab.session.setActive(true)
            // Assign before loadUri (M7/H1): tab.url now reflects the real
            // target, and the per-host JS setting derives from it.
            tab.url = target
            applyJsSetting(tab)
            tab.session.loadUri(target)
            true
        }.onFailure { Log.e(TAG, "Unable to load $target", it) }.getOrDefault(false)
        return loaded
    }

    fun goBack() = runCatching { activeTab?.session?.goBack() }

    /** Toolbar back: page history if available, otherwise the home page
     * (mirrors the system-back fallback chain in BrowserScreen). */
    fun goBackOrHome() {
        val tab = activeTab ?: return
        // Only a real web page may consume session history here. On an
        // internal/blank page canGoBack is stale (about:blank history) and
        // would resurrect the page the user just went home from.
        if (tab.canGoBack && tab.url.isNotBlank() &&
            apexPageFor(tab.url) == ApexPage.NONE
        ) {
            goBack()
        } else {
            goHome()
        }
    }
    fun goForward() = runCatching { activeTab?.session?.goForward() }
    fun reload() {
        activeTab?.crashCount = 0
        runCatching { activeTab?.session?.reload() }
    }

    private fun reload(tab: BrowserTab) = runCatching { tab.session.reload() }

    /** Live pull gesture on the active page; [progress] is clamped to 0..1. */
    fun setPullRefreshProgress(progress: Float) {
        val tab = activeTab ?: return
        tab.pullRefreshProgress = progress.coerceIn(0f, 1f)
    }

    fun clearPullRefreshProgress() {
        activeTab?.pullRefreshProgress = 0f
    }

    /** Fires the reload a completed pull-to-refresh gesture asked for. */
    fun beginPullRefresh() {
        val tab = activeTab ?: return
        if (tab.isLoading || tab.url.isBlank()) {
            tab.pullRefreshProgress = 0f
            return
        }
        tab.pullRefreshProgress = 0f
        tab.isPullRefreshing = true
        reload(tab)
    }

    fun stop() = runCatching { activeTab?.session?.stop() }

    fun goHome() {
        activeTab?.let { loadHomepage(it) }
    }

    /** On-device page translation via GeckoView; toggles back to original. */
    fun toggleTranslatePage() {
        val tab = activeTab ?: return
        if (tab.url.isBlank()) return
        val translation = runCatching { tab.session.sessionTranslation }.getOrNull()
            ?: org.mozilla.geckoview.TranslationsController.SessionTranslation(tab.session)
        if (tab.isTranslated) {
            translation.restoreOriginalPage().accept(
                { tab.isTranslated = false },
                { toast("Couldn't show the original page") }
            )
            return
        }
        val from = tab.detectedLanguage?.takeIf { it.isNotBlank() }
        if (from == null) {
            toast("Page language not detected yet — try again in a moment")
            return
        }
        val to = tab.userLanguage?.takeIf { it.isNotBlank() }
            ?: java.util.Locale.getDefault().toLanguageTag()
        if (from.substringBefore('-').equals(to.substringBefore('-'), ignoreCase = true)) {
            toast("This page is already in your language")
            return
        }
        translation.translate(from, to, null).accept(
            {
                tab.isTranslated = true
                toast("Translating page…")
            },
            { error ->
                Log.w(TAG, "Translation failed", error)
                toast("Translation isn't available for this page")
            }
        )
    }

    fun dismissTranslationOffer() {
        activeTab?.translationBubbleDismissed = true
    }

    fun performSelectionAction(action: String) {
        runCatching { activeTab?.selectionPerformer?.invoke(action) }
    }

    fun hideSelection() {
        runCatching { activeTab?.selectionHide?.invoke() }
    }

    fun searchSelection() {
        val text = activeTab?.selectionText?.trim().orEmpty()
        if (text.isEmpty()) return
        // Searching from a private tab must open a private tab, or the
        // selected (private) text becomes a persisted history entry and a
        // suggestion in normal tabs.
        val wasPrivate = activeTab?.isPrivate == true
        hideSelection()
        newTab(isPrivate = wasPrivate)
        loadAddress(text)
    }

    fun shareSelectionText() {
        val text = activeTab?.selectionText?.trim().orEmpty()
        if (text.isEmpty()) return
        hideSelection()
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(Intent.createChooser(intent, "Share selection"))
        }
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
        toast(if (desktop) "Desktop site enabled" else "Mobile site enabled")
    }

    private fun loadHomepage(tab: BrowserTab) {
        val home = settings.value.homepage
        canonicalApexUrl(home)?.let { canonical ->
            navigateInternal(tab, canonical)
            return
        }
        if (home.isBlank() || home == "apex://newtab") {
            tab.url = ""
            tab.title = "New Tab"
            // Drop the previous page's session state so a restart does not
            // resurrect it into this now-blank tab.
            tab.savedState = null
            // Clear the rendered page so the native new-tab page is shown.
            runCatching { tab.session.loadUri("about:blank") }
        } else {
            val previousUrl = tab.url
            tab.url = home
            if (!loadUrl(tab, home)) tab.url = previousUrl
        }
    }

    private fun normalizeInput(input: String): String {
        canonicalApexUrl(input)?.let { return it }
        if (input.startsWith("http://", true) ||
            input.startsWith("https://", true) ||
            input.startsWith("about:", true)
        ) {
            // L3: explicit web URLs with spaces are encoded, never searched
            // or loaded raw.
            return input.replace(" ", "%20")
        }
        // L6: schemeless .onion BEFORE the foreign-scheme regex — the regex
        // would otherwise read "abc.onion:8080" as scheme "abc.onion:" and
        // turn an onion address into a search. Loads over http:// (Tor
        // encrypts the transport; many onion services have no TLS cert).
        if (!input.contains(' ') && TorConfig.isOnionUrl(input)) {
            return TorConfig.withOnionScheme(input)
        }
        // L3: schemeless host:port (example.com:8080 / localhost:8080) is a
        // host, not a scheme — same regex trap as onion above.
        if (!input.contains(' ')) {
            val hostPort = input.substringBefore('/').substringBefore('?').substringBefore('#')
            val colon = hostPort.lastIndexOf(':')
            if (colon > 0) {
                val hostPart = hostPort.substring(0, colon)
                val portPart = hostPort.substring(colon + 1)
                val port = portPart.toIntOrNull()
                if (port != null && port in 1..65535 &&
                    (hostPart.contains('.') || hostPart.equals("localhost", ignoreCase = true))
                ) {
                    return "https://$input"
                }
            }
        }
        // Local files and non-web schemes are never loaded from typed input
        // or deep links; treat them as search queries instead.
        val hasForeignScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(input)
        if (hasForeignScheme) {
            val template = searchEngines.value
                .firstOrNull { it.id == settings.value.defaultSearchEngineId }
                ?.searchUrl
                ?: "https://duckduckgo.com/?q=%s"
            return template.replace("%s", Uri.encode(input))
        }

        val looksLikeHost = !input.contains(' ') &&
            (input.contains('.') || input.startsWith("localhost"))
        if (looksLikeHost) return "https://$input"

        val template = searchEngines.value
            .firstOrNull { it.id == settings.value.defaultSearchEngineId }
            ?.searchUrl
            ?: "https://duckduckgo.com/?q=%s"
        return template.replace("%s", Uri.encode(input))
    }

    // ---- Find in page ----

    fun showFindBar() {
        // The find bar is only rendered on a real web page; setting it on
        // an internal/blank page leaves invisible state that swallows the
        // next system Back press.
        val tab = activeTab ?: return
        if (tab.url.isBlank() || apexPageFor(tab.url) != ApexPage.NONE) return
        findBarVisible = true
    }

    fun hideFindBar() {
        findBarVisible = false
        runCatching { activeTab?.session?.finder?.clear() }
        findResultText = ""
    }

    fun findInPage(query: String) {
        val tab = activeTab ?: return
        runCatching {
            tab.session.finder.setDisplayFlags(GeckoSession.FINDER_DISPLAY_HIGHLIGHT_ALL)
            if (query.isBlank()) {
                tab.session.finder.clear()
                findResultText = ""
            } else {
                tab.session.finder.find(query, 0).accept({ result ->
                    // A result landing after a tab switch / find-bar close
                    // belongs to the old tab, not the one now on screen.
                    if (activeTab === tab && findBarVisible) {
                        findResultText = if (result != null && result.total > 0) {
                            "${result.current}/${result.total}"
                        } else {
                            "No matches"
                        }
                    }
                }, {
                    if (activeTab === tab && findBarVisible) findResultText = ""
                })
            }
        }
    }

    fun findNext() {
        val tab = activeTab ?: return
        runCatching {
            tab.session.finder.find(null, 0).accept({ result ->
                if (activeTab === tab && findBarVisible) {
                    findResultText = if (result != null && result.total > 0) "${result.current}/${result.total}" else "No matches"
                }
            }, {})
        }
    }

    fun findPrevious() {
        val tab = activeTab ?: return
        runCatching {
            tab.session.finder
                .find(null, GeckoSession.FINDER_FIND_BACKWARDS)
                .accept({ result ->
                    if (activeTab === tab && findBarVisible) {
                        findResultText = if (result != null && result.total > 0) "${result.current}/${result.total}" else "No matches"
                    }
                }, {})
        }
    }

    // ---- Page actions ----

    fun sharePage(context: Context) {
        val tab = activeTab ?: return
        if (tab.url.isBlank()) return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, tab.title)
            putExtra(Intent.EXTRA_TEXT, tab.url)
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(send, "Share page").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun copyLink(context: Context, uri: String? = null) {
        val value = uri ?: activeTab?.url ?: return
        if (value.isBlank()) return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("link", value))
        toast("Link copied")
    }

    fun copyCleanLink(context: Context, uri: String? = null) {
        val value = uri ?: activeTab?.url ?: return
        if (value.isBlank()) return
        val cleaned = CleanLink.clean(value)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("link", cleaned))
        toast(if (cleaned == value) "Link copied (no trackers found)" else "Clean link copied")
    }

    fun openExternally(context: Context) {
        val tab = activeTab ?: return
        val url = tab.url
        if (url.isBlank()) return
        // Handing the URL to another app bypasses Gecko's proxy: never do
        // that for a private tab, an .onion host or while Tor is applied.
        if (tab.isPrivate || tor.routingApplied() || TorConfig.isOnionUrl(url)) {
            toast("Can't open externally: this tab is protected")
            return
        }
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: ActivityNotFoundException) {
            toast("No app can open this link")
        }
    }

    fun addToHomeScreen(context: Context) {
        val tab = activeTab ?: return
        if (tab.url.isBlank()) return
        // A private tab's URL must never be pinned to the launcher (the
        // shortcut would open it in a normal tab and record history).
        if (tab.isPrivate) {
            toast("Can't add private tabs to home screen")
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(tab.url), context, MainActivity::class.java)
            val shortcut = ShortcutInfoCompat.Builder(context, "apex_site_${tab.id}")
                .setShortLabel(tab.title.ifBlank { tab.url }.take(24))
                .setLongLabel(tab.title.ifBlank { tab.url }.take(48))
                .setIcon(IconCompat.createWithResource(context, R.drawable.apex_logo))
                .setIntent(intent)
                .build()
            val pinned = ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
            toast(if (pinned) "Added to home screen" else "Shortcut not supported")
        }.onFailure { toast("Unable to add shortcut") }
    }

    /** Places a typed signature in the native PDF viewer (Gecko PDF.js). */
    fun addPdfSignature(text: String) {
        val tab = activeTab ?: return
        val signature = text.trim()
        if (signature.isEmpty()) return
        runCatching {
            tab.session.pdfViewerEditor.addSignature(signature).accept(
                { toast("Signature placed in PDF") },
                { toast("Open a PDF to sign it") }
            )
        }.onFailure { toast("Open a PDF to sign it") }
    }

    fun savePageAsPdf(context: Context) {
        val tab = activeTab ?: return
        if (tab.url.isBlank()) return
        toast("Saving PDF…")
        runCatching {
            tab.session.saveAsPdf().accept({ stream ->
                if (stream == null) {
                    toast("PDF not available for this page")
                    return@accept
                }
                val base = tab.title.ifBlank { "page" }
                    .replace(Regex("[^A-Za-z0-9._-]"), "_").take(60)
                val name = "$base.pdf"
                // The copy and MediaStore write must not run on the main
                // thread (ANR for large pages). The stream is always closed
                // and a pending MediaStore row is removed on failure.
                viewModelScope.launch {
                    val message = kotlinx.coroutines.withContext(
                        kotlinx.coroutines.Dispatchers.IO
                    ) {
                        runCatching {
                            stream.use { input ->
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    val resolver = context.contentResolver
                                    val values = ContentValues().apply {
                                        put(MediaStore.Downloads.DISPLAY_NAME, name)
                                        put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                                        put(MediaStore.Downloads.IS_PENDING, 1)
                                    }
                                    val target = resolver.insert(
                                        MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
                                    ) ?: error("Unable to create PDF in Downloads")
                                    try {
                                        val output = resolver.openOutputStream(target)
                                            ?: error("Unable to write PDF")
                                        output.use { out -> input.copyTo(out) }
                                        values.clear()
                                        values.put(MediaStore.Downloads.IS_PENDING, 0)
                                        if (resolver.update(target, values, null, null) <= 0) {
                                            error("Unable to publish PDF")
                                        }
                                    } catch (t: Throwable) {
                                        runCatching { resolver.delete(target, null, null) }
                                        throw t
                                    }
                                    "PDF saved to Downloads/$name"
                                } else {
                                    val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                                        ?: context.filesDir
                                    val file = File(dir, name)
                                    try {
                                        file.outputStream().use { out -> input.copyTo(out) }
                                    } catch (t: Throwable) {
                                        runCatching { file.delete() }
                                        throw t
                                    }
                                    "PDF saved to ${file.absolutePath}"
                                }
                            }
                        }.getOrElse { "Unable to write PDF" }
                    }
                    toast(message)
                }
            }, {
                toast("Unable to save PDF")
            })
        }
    }

    fun downloadContextLink(context: Context) {
        val link = contextLink ?: return
        // Android DownloadManager fetches outside GeckoView, so it would
        // bypass the Tor proxy and leak the real IP. Fail closed instead:
        // in-page downloads still stream through Gecko (and therefore Tor).
        if (isDirectDownloadBlocked(link.uri)) {
            contextLink = null
            return
        }
        val started = downloads.enqueue(
            url = link.uri,
            suggestedName = link.uri.substringAfterLast('/'),
            mimeType = null,
            // H8: no private-tab referer persistence.
            referer = if (activeTab?.isPrivate == true) null else activeTab?.url
        )
        if (started != null) {
            toast("Download started")
        } else if (settings.value.torEnabled) {
            toast("Tor is on: this download would bypass Tor — open the page and download again")
        } else {
            toast("Download couldn't be started")
        }
        contextLink = null
    }

    fun openContextLinkInNewTab() {
        val link = contextLink ?: return
        // H4: context-menu targets get the same positive whitelist as
        // typed navigation before a new tab is created for them.
        if (!isSafeTopLevelUrl(link.uri)) {
            toast("That link can't be opened here")
            contextLink = null
            return
        }
        // Preserve the origin tab's privacy: a link opened from a private
        // tab must not be recorded in normal-tab history.
        newTab(isPrivate = activeTab?.isPrivate == true, url = link.uri)
        contextLink = null
    }

    /** Opens the long-pressed link in a new private tab. */
    fun openContextLinkInPrivateTab() {
        val link = contextLink ?: return
        if (!isSafeTopLevelUrl(link.uri)) {
            toast("That link can't be opened here")
            contextLink = null
            return
        }
        newTab(isPrivate = true, url = link.uri)
        contextLink = null
    }

    // ---- Fullscreen ----

    fun exitFullscreen() {
        runCatching { activeTab?.session?.exitFullScreen() }
        isFullscreen = false
    }

    // ---- Prompts ----

    fun openImageViewer(url: String) {
        imageViewerUrl = url
        contextLink = null
    }

    fun openMediaViewer(url: String) {
        val scheme = runCatching { Uri.parse(url).scheme?.lowercase() }.getOrNull()
        // The viewer uses Android networking (not Gecko), so it cannot go
        // through the SOCKS proxy: refuse while Tor is applied, on .onion
        // hosts and from private tabs so no real IP or private URL leaks.
        if (scheme != "http" && scheme != "https") {
            toast("That media link can't be opened here")
            contextLink = null
            return
        }
        if (activeTab?.isPrivate == true || tor.routingApplied() || TorConfig.isOnionUrl(url)) {
            toast("Can't view media outside the protected browser session")
            contextLink = null
            return
        }
        imageViewerUrl = url
        contextLink = null
    }

    fun closeImageViewer() {
        imageViewerUrl = null
    }

    fun openMediaInTab() {
        val link = contextLink ?: return
        if (!isSafeTopLevelUrl(link.mediaUri)) {
            toast("That media link can't be opened here")
            contextLink = null
            return
        }
        newTab(isPrivate = activeTab?.isPrivate == true, url = link.mediaUri)
        contextLink = null
    }

    fun dismissPrompt() {
        runCatching { prompt?.dismiss() }
        prompt = null
        promptOriginHost = null
    }

    fun completePrompt() {
        prompt = null
        promptOriginHost = null
    }

    /** Called by the activity after Android reports each requested permission. */
    fun onSitePermissionsResult(result: Map<String, Boolean>) {
        val completed = pendingAndroidPermissions.filter { pending ->
            pending.permissions.all { permission ->
                result.containsKey(permission) || ContextCompat.checkSelfPermission(app, permission) == PackageManager.PERMISSION_GRANTED
            }
        }
        pendingAndroidPermissions.removeAll(completed.toSet())
        completed.forEach { pending ->
            val granted = pending.permissions.all { permission ->
                result[permission] == true || ContextCompat.checkSelfPermission(app, permission) == PackageManager.PERMISSION_GRANTED
            }
            if (granted) pending.callback.grant() else pending.callback.reject()
        }
        refreshSitePermissionsState()
        rejectPendingMediaRequests(result.filterValues { !it }.keys)
        resolvePendingMediaRequests()
    }

    private fun showMediaSitePrompt(request: PendingMediaRequest) {
        pendingMediaRequests.remove(request)
        if (siteMediaPrompt != null) {
            request.callback.reject()
            return
        }
        siteMediaPrompt = request
        mediaPermissionPromptUri = request.uri
    }

    private fun resolvePendingMediaRequests() {
        val iterator = pendingMediaRequests.iterator()
        while (iterator.hasNext()) {
            val request = iterator.next()
            val requiredPermissions = buildSet {
                if (request.videoSources.any { it.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_CAMERA }) {
                    add(Manifest.permission.CAMERA)
                }
                if (request.audioSources.any { it.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_MICROPHONE }) {
                    add(Manifest.permission.RECORD_AUDIO)
                }
            }
            val allGranted = requiredPermissions.all {
                ContextCompat.checkSelfPermission(app, it) == PackageManager.PERMISSION_GRANTED
            }
            if (allGranted) {
                iterator.remove()
                showMediaSitePrompt(request)
            }
        }
    }

    fun resolveMediaPermission(allow: Boolean) {
        val request = siteMediaPrompt ?: return
        siteMediaPrompt = null
        mediaPermissionPromptUri = null
        if (!allow) {
            request.callback.reject()
            return
        }
        val videoSource = request.videoSources.firstOrNull { source ->
            source.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_CAMERA &&
                ContextCompat.checkSelfPermission(app, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        }
        val audioSource = request.audioSources.firstOrNull { source ->
            source.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_MICROPHONE &&
                ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        }
        val unsupportedVideo = request.videoSources.any {
            it.source != GeckoSession.PermissionDelegate.MediaSource.SOURCE_CAMERA
        }
        val unsupportedAudio = request.audioSources.any {
            it.source != GeckoSession.PermissionDelegate.MediaSource.SOURCE_MICROPHONE
        }
        if (unsupportedVideo || unsupportedAudio ||
            (request.videoSources.isNotEmpty() && videoSource == null) ||
            (request.audioSources.isNotEmpty() && audioSource == null)) {
            request.callback.reject()
        } else {
            request.callback.grant(videoSource, audioSource)
        }
        resolvePendingMediaRequests()
    }

    private fun rejectPendingMediaRequests(deniedPermissions: Set<String>) {
        if (deniedPermissions.isEmpty()) return
        val iterator = pendingMediaRequests.iterator()
        while (iterator.hasNext()) {
            val request = iterator.next()
            val needsDeniedCamera = Manifest.permission.CAMERA in deniedPermissions &&
                request.videoSources.any { it.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_CAMERA }
            val needsDeniedMic = Manifest.permission.RECORD_AUDIO in deniedPermissions &&
                request.audioSources.any { it.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_MICROPHONE }
            if (needsDeniedCamera || needsDeniedMic) {
                iterator.remove()
                request.callback.reject()
            }
        }
        // Fail closed: answer (reject) any still-pending Android callbacks
        // sharing a denied permission. Dropping them silently left the
        // requesting page blocked in Gecko forever.
        val androidToReject = pendingAndroidPermissions.filter { pending ->
            pending.permissions.any(deniedPermissions::contains)
        }
        pendingAndroidPermissions.removeAll(androidToReject.toSet())
        androidToReject.forEach { runCatching { it.callback.reject() } }
        refreshSitePermissionsState()
        if (pendingMediaRequests.isEmpty()) toast("Camera or microphone permission was denied")
    }

    // ---- Bookmarks / History ----

    fun bookmarkCurrent() {
        val tab = activeTab ?: return
        if (tab.url.isBlank()) return
        // L13/H8: snapshot title/url synchronously — the tab may navigate
        // before the async extraction lands. Private tabs store no page
        // text (text = "") so private content never becomes searchable
        // persistent bookmark text.
        val snapshotTitle = tab.title
        val snapshotUrl = tab.url
        val snapshotText = { content: String? ->
            if (tab.isPrivate) "" else content.orEmpty()
        }
        // Capture the page text so bookmarks stay searchable by content.
        runCatching {
            tab.session.sessionPageExtractor.getPageContent().accept(
                { content ->
                    viewModelScope.launch {
                        prefs.addBookmark(snapshotTitle, snapshotUrl, snapshotText(content))
                    }
                    toast("Bookmark added")
                },
                {
                    viewModelScope.launch {
                        prefs.addBookmark(snapshotTitle, snapshotUrl, snapshotText(null))
                    }
                    toast("Bookmark added")
                }
            )
        }.onFailure {
            viewModelScope.launch {
                prefs.addBookmark(snapshotTitle, snapshotUrl, snapshotText(null))
            }
            toast("Bookmark added")
        }
    }

    /** Saves the current page to the Reading List (private tabs store no text). */
    fun addCurrentToReadingList() {
        val tab = activeTab ?: return
        val url = tab.url
        if (url.isBlank() ||
            !(url.startsWith("http://", ignoreCase = true) ||
                url.startsWith("https://", ignoreCase = true))
        ) {
            toast("Open a web page first")
            return
        }
        val snapshotTitle = tab.title
        val isPrivate = tab.isPrivate
        runCatching {
            tab.session.sessionPageExtractor.getPageContent().accept(
                { content ->
                    viewModelScope.launch {
                        prefs.addReadingItem(
                            snapshotTitle, url, if (isPrivate) "" else content.orEmpty()
                        )
                    }
                    toast("Added to Reading List")
                },
                {
                    viewModelScope.launch { prefs.addReadingItem(snapshotTitle, url) }
                    toast("Added to Reading List")
                }
            )
        }.onFailure {
            viewModelScope.launch { prefs.addReadingItem(snapshotTitle, url) }
            toast("Added to Reading List")
        }
    }

    fun removeReadingItem(id: Long) = viewModelScope.launch { prefs.removeReadingItem(id) }
    fun clearReadingList() = viewModelScope.launch { prefs.clearReadingList() }

    /**
     * Saves a bookmark the user typed in manually.
     *
     * Returns true only when a usable web address was accepted, so the form
     * can clear itself without losing an invalid entry.
     */
    fun addBookmark(title: String, url: String): Boolean {
        val raw = url.trim()
        if (raw.isEmpty()) {
            toast("Enter a URL")
            return false
        }
        // L12: reject whitespace and control characters outright.
        if (raw.any { it.isWhitespace() || it.code < 32 || it.code == 127 }) {
            toast("Enter a valid URL")
            return false
        }
        val normalized = when {
            raw.startsWith("http://", ignoreCase = true) ||
                raw.startsWith("https://", ignoreCase = true) -> raw
            TorConfig.isOnionUrl(raw) && !raw.any { it.isWhitespace() } -> "http://$raw"
            raw.contains('.') || raw.startsWith("localhost", ignoreCase = true) -> "https://$raw"
            else -> {
                toast("Enter a valid URL")
                return false
            }
        }
        val parsed = runCatching { Uri.parse(normalized) }.getOrNull()
        val host = parsed?.host
        // L12: no userinfo smuggling, and the host must be plausible
        // (dotted labels or localhost — no empty labels / "..").
        if (host.isNullOrBlank() || parsed.userInfo != null) {
            toast("Enter a valid URL")
            return false
        }
        val plausibleHost = host.equals("localhost", ignoreCase = true) ||
            (host.contains('.') && host.split('.').all { it.isNotBlank() })
        if (!plausibleHost) {
            toast("Enter a valid URL")
            return false
        }
        val finalTitle = title.trim().ifBlank { host }
        viewModelScope.launch { prefs.addBookmark(finalTitle, normalized) }
        toast("Bookmark added")
        return true
    }

    fun isCurrentPageBookmarked(): Boolean {
        val url = activeTab?.url ?: return false
        return bookmarks.value.any { it.url == url }
    }

    fun removeBookmark(id: Long) = viewModelScope.launch { prefs.removeBookmark(id) }
    fun removeHistory(id: Long) = viewModelScope.launch { prefs.removeHistory(id) }
    fun clearHistory() = viewModelScope.launch { prefs.clearHistory() }

    fun clearBrowsingData() {
        viewModelScope.launch { prefs.clearHistory() }
        engine?.clearSiteData()
        shields.reset()
        // M21: accurate wording — tabs, bookmarks and downloads are retained.
        toast("Site data and history cleared — tabs, bookmarks and downloads retained")
    }

    // ---- Backup & restore (local JSON file, never uploaded) ----

    /** Builds the backup JSON off the main thread; null when it fails. */
    suspend fun exportBackup(): String? {
        return runCatching { prefs.exportBackup() }
            .onFailure { Log.w(TAG, "Unable to export backup", it) }
            .getOrNull()
    }

    /** Merges a backup file and toasts the summary; returns the message. */
    suspend fun importBackup(raw: String): String {
        val message = runCatching { prefs.importBackup(raw) }
            .getOrElse { "Import failed: ${it.message ?: "invalid backup file"}" }
        toast(message)
        return message
    }

    // ---- Downloads ----

    fun openDownload(entry: DownloadEntry) = downloads.open(entry)
    fun cancelDownload(entry: DownloadEntry) = downloads.cancel(entry)
    fun removeDownload(entry: DownloadEntry) = downloads.remove(entry)

    /** Removes every completed download row from the list (files stay). */
    fun clearCompletedDownloads() {
        val completed = downloadsList.value.filter {
            it.status == ApexDownloadManager.STATUS_COMPLETED
        }
        if (completed.isEmpty()) {
            toast("No completed downloads")
            return
        }
        completed.forEach { downloads.remove(it) }
        toast("Cleared ${completed.size} completed downloads")
    }

    /** Returns true when a new download was enqueued (retry allowed to proceed). */
    fun retryDownload(entry: DownloadEntry): Boolean {
        if (isDirectDownloadBlocked(
                entry.url,
                torMessage = "Tor is on: retries would bypass Tor — open the page and download again"
            )
        ) {
            return false
        }
        val started = downloads.enqueue(
            url = entry.url,
            suggestedName = entry.fileName,
            mimeType = entry.mimeType,
            referer = entry.referer
        )
        if (started != null) {
            // Retire the failed/cancelled row: retry used to leave it in the
            // list forever next to its replacement. remove() is safe here —
            // the new entry has a distinct id/systemId/notification.
            downloads.remove(entry)
            toast("Download restarted")
        } else if (settings.value.torEnabled) {
            toast("Tor is on: retries would bypass Tor — open the page and download again")
        } else {
            toast("Download couldn't be restarted")
        }
        return started != null
    }

    fun openPdfEditorForUrl(url: String) {
        val tab = activeTab ?: return
        val clean = url.substringBefore('?').substringBefore('#')
        if (!clean.endsWith(".pdf", ignoreCase = true)) {
            toast("Open a PDF first")
            return
        }
        // C4: this is a direct HttpURLConnection fetch outside Gecko — it
        // must fail closed under Tor (and for onion when Tor is not applied),
        // exactly like downloadContextLink.
        if (isDirectDownloadBlocked(url)) return
        viewModelScope.launch {
            val copied = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val dir = java.io.File(app.cacheDir, "pdfs").apply { mkdirs() }
                    // M8: unique temp name so concurrent/again opens never
                    // clobber a copy the editor still has open.
                    val rawName = clean.substringAfterLast('/').ifBlank { "document.pdf" }
                        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                    val stem = rawName.removeSuffix(".pdf").removeSuffix(".PDF")
                        .ifBlank { "document" }
                    val target = java.io.File(dir, "${stem}_${System.currentTimeMillis()}.pdf")
                    // H8: a private tab's URL is never sent as Referer.
                    val referer = if (tab.isPrivate) null else tab.url.takeIf { it.isNotBlank() }
                    if (downloadPdfBounded(url, referer, target)) {
                        target.absolutePath
                    } else {
                        runCatching { target.delete() }
                        null
                    }
                }.getOrNull()
            }
            if (copied != null) {
                if (activeTab === tab) {
                    // Drop the previous temp copy (may hold private content)
                    // before reusing the single editor slot.
                    editingPdfPath?.let { old ->
                        if (!pdfEditorSaving && old != copied) {
                            runCatching { File(old).delete() }
                        }
                    }
                    editingPdfPath = copied
                } else {
                    // Originating tab was switched away/closed during the
                    // fetch: do not pop the editor over an unrelated tab.
                    viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { File(copied).delete() }
                    }
                }
            } else {
                toast("Couldn't download this PDF for editing")
            }
        }
    }

    /**
     * H10: bounded PDF fetch — 10s connect / 30s read timeouts, 2xx only,
     * 50 MB cap, %PDF- magic (or a pdf Content-Type) required, and the
     * connection is always disconnected. Partial files are deleted.
     */
    private fun downloadPdfBounded(url: String, referer: String?, target: File): Boolean {
        var connection: java.net.HttpURLConnection? = null
        return try {
            val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            connection = conn
            conn.connectTimeout = 10_000
            conn.readTimeout = 30_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Android 14; Mobile; rv:161.0) Gecko/161.0 Firefox/161.0"
            )
            if (!referer.isNullOrBlank()) {
                conn.setRequestProperty("Referer", referer)
            }
            if (conn.responseCode !in 200..299) return false
            val contentType = conn.contentType?.lowercase()
            val input = conn.inputStream ?: return false
            input.use { inp ->
                val buffer = ByteArray(32 * 1024)
                val magic = ByteArray(5)
                var magicLen = 0
                var headerVerified = false
                var total = 0L
                var oversize = false
                var badHeader = false
                target.outputStream().use { out ->
                    while (true) {
                        val read = inp.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        total += read
                        if (total > MAX_PDF_BYTES) {
                            oversize = true
                            break
                        }
                        if (!headerVerified) {
                            var offset = 0
                            while (offset < read && magicLen < magic.size) {
                                magic[magicLen] = buffer[offset]
                                magicLen++
                                offset++
                            }
                            if (magicLen == magic.size) {
                                val isPdfMagic =
                                    String(magic, Charsets.US_ASCII) == "%PDF-"
                                val isPdfType = contentType?.contains("pdf") == true
                                if (!isPdfMagic && !isPdfType) badHeader = true
                                headerVerified = true
                            }
                        }
                        if (badHeader) break
                        out.write(buffer, 0, read)
                    }
                }
                if (oversize || badHeader || !headerVerified || total == 0L) {
                    runCatching { target.delete() }
                    false
                } else {
                    target.length() > 0L
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Bounded PDF download failed", t)
            runCatching { target.delete() }
            false
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    fun openPdfEditorForDownload(entry: DownloadEntry) {
        val originTab = activeTab
        viewModelScope.launch {
            val copied = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val uri = entry.localUri?.let { Uri.parse(it) }
                        ?: (app.getSystemService(android.app.DownloadManager::class.java))
                            ?.getUriForDownloadedFile(entry.systemId)
                        ?: return@runCatching null
                    val dir = java.io.File(app.cacheDir, "pdfs").apply { mkdirs() }
                    // M8: basename-only + sanitized + unique — a crafted
                    // entry.fileName like "../../x.pdf" must not escape pdfs/.
                    val baseName = java.io.File(entry.fileName).name
                        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                        .ifBlank { "document.pdf" }
                    val ext = baseName.substringAfterLast('.', "")
                    val stem = if (ext.isEmpty()) baseName else baseName.dropLast(ext.length + 1)
                    val uniqueName = if (ext.isEmpty()) {
                        "${stem}_${System.currentTimeMillis()}"
                    } else {
                        "${stem}_${System.currentTimeMillis()}.$ext"
                    }
                    val target = java.io.File(dir, uniqueName)
                    val stream = app.contentResolver.openInputStream(uri)
                    if (stream == null) {
                        runCatching { target.delete() }
                        return@runCatching null
                    }
                    stream.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                    target.absolutePath
                }.getOrNull()
            }
            if (copied != null) {
                if (originTab == null || activeTab === originTab) {
                    editingPdfPath?.let { old ->
                        if (!pdfEditorSaving && old != copied) {
                            runCatching { File(old).delete() }
                        }
                    }
                    editingPdfPath = copied
                } else {
                    viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { File(copied).delete() }
                    }
                }
            } else {
                toast("Couldn't open this PDF for editing")
            }
        }
    }

    /** M8: clears the editor path and deletes its temp copy (cache/pdfs only). */
    private fun clearEditingPdf() {
        pdfEditorSaving = false
        val path = editingPdfPath ?: return
        editingPdfPath = null
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val file = File(path)
                if (file.absolutePath.startsWith(File(app.cacheDir, "pdfs").absolutePath)) {
                    file.delete()
                }
            }
        }
    }

    fun closePdfEditor() {
        // H7: never tear the editor (and its PdfRenderer) down mid-save.
        if (pdfEditorSaving) return
        clearEditingPdf()
    }

    fun onPdfEditedSaved(name: String) {
        pdfEditorSaving = false
        clearEditingPdf()
        toast("Saved to Downloads/$name")
    }

    fun requestDownloadsPanel() {
        downloadsPanelRequestedId++
        downloadsPanelRequested = true
    }

    fun consumeDownloadsPanelRequest() {
        consumedDownloadsPanelRequestId = downloadsPanelRequestedId
        downloadsPanelRequested = false
    }

    // ---- Search engines ----

    fun setDefaultSearchEngine(id: Long) =
        viewModelScope.launch { prefs.setDefaultSearchEngineId(id) }

    fun addSearchEngine(name: String, searchUrl: String) =
        viewModelScope.launch { prefs.addSearchEngine(name, searchUrl) }

    fun removeSearchEngine(id: Long) = viewModelScope.launch { prefs.removeSearchEngine(id) }

    // ---- Settings ----

    fun setThemeMode(value: Int) = viewModelScope.launch { prefs.setThemeMode(value) }
    fun setHomepage(value: String) = viewModelScope.launch { prefs.setHomepage(value) }
    fun setSearchSuggestions(value: Boolean) =
        viewModelScope.launch { prefs.setSearchSuggestions(value) }

    fun setShieldsEnabled(value: Boolean) = updatePrivacy { prefs.setShieldsEnabled(value) }
    fun setBlockTrackers(value: Boolean) = updatePrivacy { prefs.setBlockTrackers(value) }

    fun setBlockCookies(value: Boolean) {
        updatePrivacy { prefs.setBlockCookies(value) }
        toast("Cookie behavior applies after restarting Apex")
    }

    fun setBlockFingerprinting(value: Boolean) {
        updatePrivacy { prefs.setBlockFingerprinting(value) }
        toast("Fingerprinting list protection applies after restarting Apex")
    }

    fun setHttpsOnly(value: Boolean) {
        updatePrivacy { prefs.setHttpsOnly(value) }
        toast("HTTPS-only mode applies to new loads; restart for full coverage")
    }

    fun setWebFontsEnabled(value: Boolean) {
        updatePrivacy { prefs.setWebFontsEnabled(value) }
        toast("Web font setting applies after restarting Apex")
    }

    fun setDohEnabled(value: Boolean) {
        updatePrivacy { prefs.setDohEnabled(value) }
        toast("Encrypted DNS applies after restarting Apex")
    }

    fun setForceDarkSites(value: Boolean) {
        updatePrivacy { prefs.setForceDarkSites(value) }
        toast("Force dark for sites applies after restarting Apex")
    }

    /** Persists tabs, then restarts the process to apply engine prefs. */
    fun restartApp(context: Context) {
        persistTabs()
        // The persist write is async and the restart exits the process:
        // wait briefly so no open tab is lost on the way out.
        runBlocking {
            withTimeoutOrNull(1500) { persistTabsJob?.join() }
        }
        tor.restart(context)
    }

    fun resetShieldsStatistics() = shields.reset()

    // ---- Extensions ----

    fun refreshExtensions() {
        if (engine == null) return
        val manager = extensionManager ?: return
        manager.list { list ->
            extensionList.clear()
            extensionList.addAll(list)
        }
    }

    fun toggleExtension(extension: WebExtension, enabled: Boolean) {
        extensionManager?.setEnabled(extension, enabled) { refreshExtensions() }
    }

    fun uninstallExtension(extension: WebExtension) {
        extensionManager?.uninstall(extension) { refreshExtensions() }
    }

    fun installExtension(uri: String, onResult: (Boolean) -> Unit) {
        // #36: extension installs fetch code — https only (plain http is
        // allowed solely for a localhost dev server). Anything else is
        // rejected through the existing result callback.
        val parsed = runCatching { Uri.parse(uri) }.getOrNull()
        val scheme = parsed?.scheme?.lowercase()
        val host = parsed?.host?.lowercase()
        val isLocalhost = host == "localhost" || host == "127.0.0.1" || host == "::1"
        val allowed = scheme == "https" || (scheme == "http" && isLocalhost)
        if (!allowed) {
            onResult(false)
            return
        }
        val manager = extensionManager ?: run {
            onResult(false)
            return
        }
        manager.install(uri) { ok ->
            if (ok) refreshExtensions()
            onResult(ok)
        }
    }

    // ---- Site permissions ----

    fun refreshSitePermissions() {
        if (engine == null) return
        val manager = sitePermissionManager ?: return
        manager.list { list ->
            sitePermissionList.clear()
            sitePermissionList.addAll(list)
        }
    }

    fun setSitePermission(permission: ContentPermission, value: Int) {
        sitePermissionManager?.setPermission(permission, value)
        refreshSitePermissions()
    }

    private fun updatePrivacy(block: suspend () -> Unit) {
        viewModelScope.launch {
            block()
            tabs.forEach { applyPrivacyToSession(it) }
        }
    }

    private fun applyPrivacyToSession(tab: BrowserTab) {
        val s = settings.value
        runCatching {
            tab.session.settings.useTrackingProtection = s.shieldsEnabled && s.blockTrackers
        }
        applyJsSetting(tab)
    }

    /** Lowercased host used for the JS block list (case-insensitive). */
    private fun jsHostOf(url: String): String? = runCatching {
        Uri.parse(url).host?.lowercase()?.trimEnd('.')
    }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun applyJsSetting(tab: BrowserTab) {
        val host = jsHostOf(tab.url) ?: return
        runCatching {
            tab.session.settings.allowJavascript = !jsBlockedHosts.contains(host)
        }
    }

    fun isJavaScriptBlockedForActiveTab(): Boolean {
        val host = activeTab?.url?.let { jsHostOf(it) } ?: return false
        return jsBlockedHosts.contains(host)
    }

    fun toggleBlockJavaScript() {
        val tab = activeTab ?: return
        val host = jsHostOf(tab.url)
        if (host.isNullOrBlank()) {
            toast("Open a website first")
            return
        }
        val blocked = !jsBlockedHosts.contains(host)
        if (blocked) {
            jsBlockedHosts.add(host)
        } else {
            jsBlockedHosts.remove(host)
        }
        prefs.setJsBlockedHost(host, blocked)
        applyJsSetting(tab)
        reload(tab)
        toast(if (blocked) "JavaScript blocked for $host" else "JavaScript allowed for $host")
    }

    /** Starts the Shield hide-element picker on the active tab (menu action). */
    fun hideElement() {
        val tab = activeTab ?: return
        if (tab.url.isBlank()) {
            toast("Open a website first")
            return
        }
        engine?.sendHideElementRequest()
        toast("Tap an element to hide it")
    }

    /** Opens the Shield autofill panel on the active tab (menu action). */
    fun requestAutofill() {
        val tab = activeTab ?: return
        if (tab.url.isBlank()) {
            toast("Open a website first")
            return
        }
        engine?.sendAutofillRequest()
        toast("Autofill — fill this form")
    }

    fun openReader() {
        val tab = activeTab ?: return
        if (tab.url.isBlank() || apexPageFor(tab.url) != ApexPage.NONE) return
        val snapshotTitle = tab.title
        val snapshotUrl = tab.url
        toast("Opening reader…")
        runCatching {
            tab.session.sessionPageExtractor.getPageContent().accept(
                { content ->
                    // Extraction is async: if the user switched tab or this
                    // tab navigated meanwhile, the extracted text belongs to
                    // a page that is no longer on screen.
                    if (activeTab === tab && tab.url == snapshotUrl) {
                        readerData = ReaderData(snapshotTitle, snapshotUrl, content.orEmpty())
                    }
                },
                {
                    if (activeTab === tab && tab.url == snapshotUrl) {
                        toast("Couldn't extract reader text")
                    }
                }
            )
        }.onFailure {
            if (activeTab === tab && tab.url == snapshotUrl) {
                toast("Couldn't extract reader text")
            }
        }
    }

    fun closeReader() {
        readerData = null
    }

    // H1/L16: stop the built-in tor daemon with the VM, dismiss any prompt,
    // and reject every pending permission callback so Gecko never waits on
    // a dead owner.
    override fun onCleared() {
        runCatching { prompt?.dismiss() }
        prompt = null
        promptOriginHost = null
        rejectPendingsForTab(null)
        runCatching { tor.stopBuiltinTor() }
        // Flush the final tab snapshot before the scope dies, then release
        // the Gecko sessions (they used to be left behind).
        runBlocking {
            withTimeoutOrNull(1500) { persistTabsJob?.join() }
        }
        tabs.forEach { tab ->
            runCatching { tab.session.close() }
        }
        super.onCleared()
    }

    companion object {
        private const val TAG = "MainViewModel"
        private const val IDLE_DISCARD_MS = 30 * 60 * 1000L
        private const val CRASH_WINDOW_MS = 60_000L
        private const val MAX_AUTO_CRASH_RELOADS = 2
        private const val MAX_CLOSED_TABS = 10
        private const val MAX_TABS = 100
        private const val POPUP_OPEN_TIMEOUT_MS = 30_000L
        private const val MAX_PDF_BYTES = 50L * 1024L * 1024L
    }
}
