package com.apex.browser.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import android.view.MotionEvent
import com.apex.browser.ApexApplication
import com.apex.browser.apexInternal.ApexPage
import com.apex.browser.apexInternal.apexPageFor
import com.apex.browser.apexInternal.changelog.ApexChangelogPage
import com.apex.browser.apexInternal.docs.ApexDocsPage
import com.apex.browser.apexInternal.games.ApexGamesPage
import com.apex.browser.apexInternal.tools.ApexToolsPage
import com.apex.browser.tor.TorConfig
import com.apex.browser.ui.components.AddressBar
import com.apex.browser.ui.components.AddressSuggestion
import com.apex.browser.ui.components.AddressSuggestions
import com.apex.browser.ui.components.SuggestionKind
import com.apex.browser.ui.components.buildSuggestions
import com.apex.browser.ui.components.ContextLinkDialog
import com.apex.browser.ui.components.FindInPageBar
import com.apex.browser.ui.components.MediaViewer
import com.apex.browser.ui.components.MenuSheet
import com.apex.browser.ui.components.NewTabPage
import com.apex.browser.ui.components.PromptDialogHost
import com.apex.browser.ui.components.TabsSheet
import com.apex.browser.ui.panels.BookmarksPanel
import com.apex.browser.ui.panels.DownloadsPanel
import com.apex.browser.ui.panels.ExtensionsPanel
import com.apex.browser.ui.panels.HistoryPanel
import com.apex.browser.ui.panels.ReadingListPanel
import com.apex.browser.ui.panels.SearchEnginesPanel
import com.apex.browser.ui.panels.SettingsPanel
import com.apex.browser.ui.panels.ShieldsPanel
import com.apex.browser.ui.panels.SitePermissionsPanel
import com.apex.browser.ui.panels.TorDiagnosticsCard
import com.apex.browser.ui.theme.ApexTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

@Composable
fun BrowserScreen(viewModel: MainViewModel, onExit: () -> Unit) {
    val settings by viewModel.settings.collectAsState()
    val darkTheme = when (settings.themeMode) {
        1 -> false
        2, 3 -> true
        else -> isSystemInDarkTheme()
    }

    ApexTheme(darkTheme = darkTheme, oled = settings.themeMode == 3) {
        Surface(modifier = Modifier.fillMaxSize()) {
            BrowserContent(viewModel = viewModel, onExit = onExit)
        }
    }
}

@Composable
private fun BrowserContent(
    viewModel: MainViewModel,
    onExit: () -> Unit
) {
    val bookmarks by viewModel.bookmarks.collectAsState()
    val history by viewModel.history.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val searchEngines by viewModel.searchEngines.collectAsState()
    val focusManager = LocalFocusManager.current
    val active = viewModel.activeTab
    val showPage = active != null && active.url.isNotBlank()

    var panel by remember { mutableStateOf<BrowserPanel?>(null) }
    // Panels opened from Settings (Search engines / Shields / Extensions /
    // Site permissions) pop back to Settings instead of exiting to the page.
    var panelBackStack by remember { mutableStateOf<List<BrowserPanel>>(emptyList()) }
    val openPanelFromSettings: (BrowserPanel) -> Unit = { next ->
        panelBackStack = listOf(BrowserPanel.SETTINGS)
        panel = next
    }
    val closePanel: () -> Unit = {
        val parent = panelBackStack.lastOrNull()
        panelBackStack = panelBackStack.dropLast(1)
        panel = parent
    }
    val closeAllPanels: () -> Unit = {
        panelBackStack = emptyList()
        panel = null
    }
    var showMenu by remember { mutableStateOf(false) }
    var showTabs by remember { mutableStateOf(false) }
    var addressText by remember { mutableStateOf("") }
    var addressFocused by remember { mutableStateOf(false) }
    var showSuggestions by remember { mutableStateOf(false) }

    val addressDisplay = if (addressText.startsWith("apex://", ignoreCase = true)) {
        addressText
    } else if (addressFocused) {
        addressText
    } else {
        android.net.Uri.parse(addressText).host ?: addressText.removePrefix("https://").removePrefix("http://")
    }

    // Key on the tab id too: switching to a tab with the same URL must
    // still reset the address field/focus left over from the previous tab.
    LaunchedEffect(active?.id) {
        addressText = active?.url.orEmpty()
        addressFocused = false
    }
    // URL changes (redirects, in-page navigation) update the field only
    // while the user is not typing in it.
    LaunchedEffect(active?.url) {
        if (!addressFocused) addressText = active?.url.orEmpty()
    }

    // Key on the monotonic request id and skip ids already consumed, so a
    // second request is never lost (true -> true) and a consumed request
    // does not re-fire when this composition is recreated (rotation).
    LaunchedEffect(viewModel.downloadsPanelRequestedId) {
        val requestId = viewModel.downloadsPanelRequestedId
        if (requestId != 0L && requestId != viewModel.consumedDownloadsPanelRequestId) {
            panelBackStack = emptyList()
            panel = BrowserPanel.DOWNLOADS
            viewModel.consumeDownloadsPanelRequest()
        }
    }

    // Warm the search-engine connection as soon as the field is focused.
    // C1/C5: never preconnect for a private tab, under Tor routing, or to
    // an .onion host — a direct TLS/DNS warmup would bypass Tor entirely.
    LaunchedEffect(addressFocused, active?.isPrivate, settings.defaultSearchEngineId, searchEngines) {
        if (addressFocused && active?.isPrivate != true && !viewModel.tor.routingApplied()) {
            val template = searchEngines
                .firstOrNull { it.id == settings.defaultSearchEngineId }?.searchUrl
            val host = template?.let {
                runCatching { android.net.Uri.parse(it).host }.getOrNull()
            }
            if (!host.isNullOrBlank() && !TorConfig.isOnionUrl(host)) {
                withContext(Dispatchers.IO) { preconnectToHost(host) }
            }
        }
    }

    // Warm a typed destination's DNS/TLS while the user is still typing.
    LaunchedEffect(addressText, addressFocused, active?.isPrivate) {
        if (!addressFocused || active?.isPrivate == true) return@LaunchedEffect
        if (viewModel.tor.routingApplied()) return@LaunchedEffect
        delay(450)
        val host = typedHost(addressText) ?: return@LaunchedEffect
        if (TorConfig.isOnionUrl(host)) return@LaunchedEffect
        withContext(Dispatchers.IO) { preconnectToHost(host) }
    }

    val suggestions = remember(
        addressText,
        active?.url,
        bookmarks,
        history,
        viewModel.tabs.toList(),
        settings.searchSuggestions
    ) {
        if (addressText.trim() == active?.url) {
            emptyList()
        } else {
            buildSuggestions(
                queryRaw = addressText,
                openTabs = viewModel.tabs.filter { !it.isPrivate },
                bookmarks = bookmarks,
                history = history,
                enabled = settings.searchSuggestions && active?.isPrivate != true
            )
        }
    }

    // M5: reader/PDF/media overlays and internal pages are handled BEFORE
    // any tab-closing logic, so Back never destroys a tab from under an
    // overlay (or from Tools/Games when "home" was the obvious target).
    BackHandler {
        when {
            showSuggestions || addressFocused -> {
                showSuggestions = false
                addressFocused = false
                focusManager.clearFocus()
            }
            viewModel.readerData != null -> viewModel.closeReader()
            viewModel.editingPdfPath != null -> viewModel.closePdfEditor()
            viewModel.imageViewerUrl != null -> viewModel.closeImageViewer()
            viewModel.prompt != null -> viewModel.dismissPrompt()
            viewModel.contextLink != null -> viewModel.contextLink = null
            // Sheets are composed above panels, so they get Back first.
            showMenu -> showMenu = false
            showTabs -> showTabs = false
            panel != null -> closePanel()
            viewModel.mediaPermissionPromptUri != null -> viewModel.resolveMediaPermission(false)
            // Fullscreen hides the find bar, so exiting it must come before
            // consuming Back to hide an invisible find bar.
            viewModel.isFullscreen -> viewModel.exitFullscreen()
            viewModel.findBarVisible -> viewModel.hideFindBar()
            apexPageFor(active?.url) == ApexPage.TOOLS ||
                apexPageFor(active?.url) == ApexPage.GAMES ||
                apexPageFor(active?.url) == ApexPage.DOCS ||
                apexPageFor(active?.url) == ApexPage.CHANGELOG -> viewModel.loadAddress("apex://home")
            // Page history only on a real web page. On HOME/blank internal
            // pages canGoBack is stale (the about:blank home load): using
            // it ping-pongs home <-> previous page and never closes/exits.
            active?.canGoBack == true && showPage &&
                apexPageFor(active.url) == ApexPage.NONE -> viewModel.goBack()
            showPage && apexPageFor(active.url) == ApexPage.NONE -> viewModel.goHome()
            active != null && viewModel.tabs.size > 1 -> viewModel.closeTab(active)
            else -> onExit()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            viewModel.engineError != null -> {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                EngineError(viewModel.engineError) { ctx ->
                    viewModel.restartApp(ctx)
                }
            }

            !showPage || apexPageFor(active.url) != ApexPage.NONE -> {
                when (apexPageFor(active?.url)) {
                    ApexPage.TOOLS -> ApexToolsPage(
                        onOpenPdfUrl = { viewModel.openPdfEditorForUrl(it) },
                        onNavigate = { viewModel.loadAddress(it) },
                        torCard = { TorDiagnosticsCard(viewModel) }
                    )
                    ApexPage.GAMES -> ApexGamesPage()
                    ApexPage.DOCS -> ApexDocsPage()
                    ApexPage.CHANGELOG -> ApexChangelogPage()
                    else -> {
                val blocked = viewModel.shieldsStats.value
                // C1c: no remote wallpaper fetch for a private tab / under Tor.
                val wallpaperBitmap = viewModel.wallpapers.image(
                    viewModel.wallpaperVariant,
                    suppressRemoteFetch = active?.isPrivate == true ||
                        viewModel.tor.routingApplied()
                )
                val wallpaperCredit = viewModel.wallpapers.credit(viewModel.wallpaperVariant)
                NewTabPage(
                    // Private home (defense in depth at the caller): a
                    // private tab's home shows no bookmarks/history at all.
                    bookmarks = if (active?.isPrivate == true) emptyList() else bookmarks,
                    history = if (active?.isPrivate == true) emptyList() else history,
                    shieldsEnabled = settings.shieldsEnabled && settings.blockTrackers,
                    trackersBlocked = blocked.trackersBlocked,
                    adsBlocked = blocked.adsBlocked,
                    blockedSeries = blocked.series,
                    adSeries = blocked.adSeries,
                    tabCount = viewModel.tabs.size,
                    isPrivate = active?.isPrivate == true,
                    wallpaperVariant = viewModel.wallpaperVariant,
                    wallpaperBitmap = wallpaperBitmap,
                    wallpaperCredit = wallpaperCredit,
                    favicons = viewModel.favicons,
                    openTabs = viewModel.tabs.filter { !it.isPrivate },
                    searchSuggestionsEnabled = settings.searchSuggestions && active?.isPrivate != true,
                    torActive = viewModel.tor.routingApplied(),
                    onSearch = { viewModel.loadAddress(it) },
                    onOpenBookmark = { viewModel.loadAddress(it) },
                    onOpenHistory = { viewModel.loadAddress(it) },
                    // #30 home side: TAB suggestions on the home search field
                    // switch tabs via the id the UI agent threads through.
                    onSwitchTab = { viewModel.selectTabById(it) },
                    onShields = { panelBackStack = emptyList(); panel = BrowserPanel.SHIELDS },
                    onHistory = { panelBackStack = emptyList(); panel = BrowserPanel.HISTORY },
                    onTabs = { showTabs = true },
                    onMenu = { showMenu = true },
                    onAddShortcut = { panelBackStack = emptyList(); panel = BrowserPanel.BOOKMARKS },
                    onRemoveBookmark = { viewModel.removeBookmark(it) },
                    onRefreshHome = { viewModel.rotateWallpaper() },
                    onOpenInternal = { viewModel.loadAddress(it) }
                )
                    }
                }
            }

            else -> {
                // Reached only when showPage is true, which implies an
                // active tab exists; shadow it as non-null for this branch.
                val active = checkNotNull(active)
                // Native page content is sandwiched between the two chrome
                // bars, so our UI never overlaps the site's own controls.
                Column(modifier = Modifier.fillMaxSize()) {
                    if (!viewModel.isFullscreen) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    // iOS-style soft fade from the chrome into
                                    // the page instead of a heavy black scrim.
                                    Brush.verticalGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                                            MaterialTheme.colorScheme.background.copy(alpha = 0.62f),
                                            Color.Transparent
                                        )
                                    )
                                )
                                .statusBarsPadding()
                        ) {
                            if (viewModel.findBarVisible) {
                                FindInPageBar(
                                    modifier = Modifier.fillMaxWidth(),
                                    onQuery = { viewModel.findInPage(it) },
                                    onNext = { viewModel.findNext() },
                                    onPrevious = { viewModel.findPrevious() },
                                    onClose = { viewModel.hideFindBar() },
                                    resultText = viewModel.findResultText
                                )
                            } else {
                                AddressBar(
                                    modifier = Modifier.fillMaxWidth(),
                                    text = addressDisplay,
                                    onTextChange = { addressText = it },
                                    onSubmit = { input ->
                                        showSuggestions = false
                                        addressFocused = false
                                        focusManager.clearFocus()
                                        viewModel.loadAddress(input)
                                    },
                                    onFocusChanged = { focused ->
                                        if (focused && !addressFocused) addressText = active.url
                                        if (!focused) addressText = active.url
                                        addressFocused = focused
                                        showSuggestions = focused
                                    },
                                    onClear = { addressText = "" },
                                    onReload = { viewModel.reload() },
                                    onStop = { viewModel.stop() },
                                    onShieldsClick = {
                                        showSuggestions = false
                                        addressFocused = false
                                        focusManager.clearFocus()
                                        panelBackStack = emptyList()
                                        panel = BrowserPanel.SHIELDS
                                    },
                                    shieldsEnabled = settings.shieldsEnabled && settings.blockTrackers,
                                    torActive = viewModel.tor.routingApplied(),
                                    isLoading = active.isLoading,
                                    isSecure = active.isSecure,
                                    progress = active.progress,
                                    tabCount = viewModel.tabs.size,
                                    onBack = { viewModel.goBackOrHome() },
                                    onTabs = { showTabs = true },
                                    onMenu = { showMenu = true },
                                    onSwipeTab = { direction -> viewModel.switchTabByOffset(direction) }
                                )
                            }
                        }
                        if (!viewModel.findBarVisible && addressFocused && suggestions.isNotEmpty()) {
                            AddressSuggestions(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                                suggestions = suggestions,
                                favicons = viewModel.favicons,
                                onSelect = { suggestion ->
                                    showSuggestions = false
                                    addressFocused = false
                                    focusManager.clearFocus()
                                    addressText = suggestion.url
                                    // #30: a TAB suggestion switches to the
                                    // already-open tab instead of reloading
                                    // its URL in the current tab. Uses the UI
                                    // agent's AddressSuggestion.tabId
                                    // (Long?, populated by buildSuggestions for
                                    // TAB) when present, URL lookup as fallback.
                                    if (suggestion.kind == SuggestionKind.TAB) {
                                        val tabId = suggestion.tabId
                                        // Never resolve to a private tab here:
                                        // a URL-only fallback could otherwise
                                        // match (and reveal) a private tab
                                        // sharing the suggested URL.
                                        val target = if (tabId != null) {
                                            viewModel.tabs.firstOrNull {
                                                it.id == tabId && !it.isPrivate
                                            }
                                        } else {
                                            viewModel.tabs.firstOrNull {
                                                it.url == suggestion.url && !it.isPrivate
                                            }
                                        }
                                        if (target != null) {
                                            viewModel.selectTabById(target.id)
                                        } else {
                                            viewModel.loadAddress(suggestion.url)
                                        }
                                    } else {
                                        viewModel.loadAddress(suggestion.url)
                                    }
                                }
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        GeckoViewHost(viewModel = viewModel, tab = active)
                        if (!viewModel.findBarVisible &&
                            active.translationOffered &&
                            !active.translationBubbleDismissed &&
                            !active.isTranslated &&
                            active.pullRefreshProgress <= 0f &&
                            !active.isPullRefreshing
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                tonalElevation = 4.dp,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Translate this page?",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Spacer(Modifier.size(4.dp))
                                    TextButton(onClick = { viewModel.toggleTranslatePage() }) {
                                        Text("Translate")
                                    }
                                    IconButton(
                                        onClick = { viewModel.dismissTranslationOffer() },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(Icons.Default.Close, "Dismiss", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        if (!viewModel.findBarVisible && active.selectionActions.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.inverseSurface,
                                tonalElevation = 6.dp,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 16.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val selectionActions = listOf(
                                        GeckoSession.SelectionActionDelegate.ACTION_COPY to "Copy",
                                        GeckoSession.SelectionActionDelegate.ACTION_CUT to "Cut",
                                        GeckoSession.SelectionActionDelegate.ACTION_PASTE to "Paste",
                                        GeckoSession.SelectionActionDelegate.ACTION_PASTE_AS_PLAIN_TEXT to "Paste plain",
                                        GeckoSession.SelectionActionDelegate.ACTION_DELETE to "Delete",
                                        GeckoSession.SelectionActionDelegate.ACTION_SELECT_ALL to "Select all",
                                        GeckoSession.SelectionActionDelegate.ACTION_COLLAPSE_TO_START to "To start",
                                        GeckoSession.SelectionActionDelegate.ACTION_COLLAPSE_TO_END to "To end",
                                        GeckoSession.SelectionActionDelegate.ACTION_UNSELECT to "Done"
                                    )
                                    for ((action, label) in selectionActions) {
                                        if (active.selectionActions.contains(action)) {
                                            TextButton(
                                                onClick = { viewModel.performSelectionAction(action) }
                                            ) {
                                                Text(label)
                                            }
                                        }
                                    }
                                    if (!active.selectionText.isNullOrBlank()) {
                                        TextButton(onClick = { viewModel.searchSelection() }) {
                                            Text("Search")
                                        }
                                        TextButton(onClick = { viewModel.shareSelectionText() }) {
                                            Text("Share")
                                        }
                                    }
                                }
                            }
                        }
                        if (!viewModel.findBarVisible &&
                            (active.pullRefreshProgress > 0f || active.isPullRefreshing)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                tonalElevation = 3.dp,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 10.dp)
                            ) {
                                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                    if (active.pullRefreshProgress > 0f) {
                                        CircularProgressIndicator(
                                            progress = { active.pullRefreshProgress },
                                            modifier = Modifier.size(26.dp),
                                            strokeWidth = 3.dp
                                        )
                                    } else {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(26.dp),
                                            strokeWidth = 3.dp
                                        )
                                    }
                                }
                            }
                        }
                    }

                }
            }
        }

        // Status messages
        val message = viewModel.toastMessage
        AnimatedVisibility(
            visible = message != null,
            enter = slideInVertically(
                initialOffsetY = { it / 2 },
                animationSpec = androidx.compose.animation.core.tween(260)
            ) + fadeIn(androidx.compose.animation.core.tween(200)),
            exit = slideOutVertically(
                targetOffsetY = { it / 2 },
                animationSpec = androidx.compose.animation.core.tween(200)
            ) + fadeOut(androidx.compose.animation.core.tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            if (message != null) {
                // L14: key on the toast counter too, so repeating the same
                // message restarts the auto-dismiss timer.
                LaunchedEffect(message, viewModel.toastId) {
                    delay(3200)
                    viewModel.clearToast()
                }
                Snackbar(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 96.dp),
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface
                ) {
                    Text(message)
                }
            }
        }

        if (showMenu) {
            MenuSheet(
                viewModel = viewModel,
                onDismiss = { showMenu = false },
                onOpenPanel = {
                    showMenu = false
                    panelBackStack = emptyList()
                    panel = it
                },
                onExit = onExit
            )
        }

        if (showTabs) {
            TabsSheet(viewModel = viewModel, onDismiss = { showTabs = false })
        }

        AnimatedContent(
            targetState = panel,
            transitionSpec = {
                (slideInHorizontally(
                    initialOffsetX = { it / 3 },
                    animationSpec = androidx.compose.animation.core.tween(260)
                ) + fadeIn(androidx.compose.animation.core.tween(220))) togetherWith
                    (slideOutHorizontally(
                        targetOffsetX = { -it / 3 },
                        animationSpec = androidx.compose.animation.core.tween(220)
                    ) + fadeOut(androidx.compose.animation.core.tween(180)))
            },
            label = "panel"
        ) { current ->
            if (current != null) {
            Surface(modifier = Modifier.fillMaxSize()) {
                when (current) {
                    BrowserPanel.TABS, BrowserPanel.MENU -> Unit
                    BrowserPanel.EXTENSIONS -> ExtensionsPanel(
                        viewModel = viewModel,
                        onClose = closePanel
                    )
                    BrowserPanel.SITE_PERMISSIONS -> SitePermissionsPanel(
                        viewModel = viewModel,
                        onClose = closePanel
                    )
                    BrowserPanel.BOOKMARKS -> BookmarksPanel(
                        viewModel = viewModel,
                        onClose = closePanel,
                        onOpenUrl = { viewModel.loadAddress(it) }
                    )
                    BrowserPanel.HISTORY -> HistoryPanel(
                        viewModel = viewModel,
                        onClose = closePanel,
                        onOpenUrl = { viewModel.loadAddress(it) }
                    )
                    BrowserPanel.READING_LIST -> ReadingListPanel(
                        viewModel = viewModel,
                        onClose = closePanel,
                        onOpenUrl = { viewModel.loadAddress(it) }
                    )
                    BrowserPanel.DOWNLOADS -> DownloadsPanel(
                        viewModel = viewModel,
                        onClose = closePanel
                    )
                    BrowserPanel.SEARCH_ENGINES -> SearchEnginesPanel(
                        viewModel = viewModel,
                        onClose = closePanel
                    )
                    BrowserPanel.SHIELDS -> ShieldsPanel(
                        viewModel = viewModel,
                        onClose = closePanel
                    )
                    BrowserPanel.SETTINGS -> SettingsPanel(
                        viewModel = viewModel,
                        onClose = closeAllPanels,
                        onOpenSearchEngines = { openPanelFromSettings(BrowserPanel.SEARCH_ENGINES) },
                        onOpenShields = { openPanelFromSettings(BrowserPanel.SHIELDS) },
                        onOpenExtensions = { openPanelFromSettings(BrowserPanel.EXTENSIONS) },
                        onOpenPermissions = { openPanelFromSettings(BrowserPanel.SITE_PERMISSIONS) }
                    )
                }
            }
            }
        }

        viewModel.readerData?.let { reader ->
            ReaderScreen(
                data = reader,
                onClose = { viewModel.closeReader() }
            )
        }
        viewModel.editingPdfPath?.let { path ->
            PdfEditorScreen(
                filePath = path,
                onClose = { viewModel.closePdfEditor() },
                onSaved = { viewModel.onPdfEditedSaved(it) },
                onSavingChanged = { viewModel.updatePdfEditorSaving(it) }
            )
        }
        viewModel.mediaPermissionPromptUri?.let { uri ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { viewModel.resolveMediaPermission(false) },
                title = { Text("Allow camera or microphone?") },
                text = { Text("${android.net.Uri.parse(uri).host ?: "This site"} wants to use your camera or microphone.") },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { viewModel.resolveMediaPermission(true) }) {
                        Text("Allow")
                    }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { viewModel.resolveMediaPermission(false) }) {
                        Text("Block")
                    }
                }
            )
        }
        PromptDialogHost(viewModel = viewModel)
        viewModel.extensionInstallPrompt?.let { installPrompt ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { viewModel.resolveExtensionInstallPrompt(false) },
                title = { Text("Install extension?") },
                text = {
                    Text(
                        buildString {
                            append(installPrompt.name)
                            if (installPrompt.permissions.isNotEmpty()) {
                                append("\n\nPermissions:\n")
                                append(installPrompt.permissions.joinToString("\n") { "• $it" })
                            }
                            if (installPrompt.origins.isNotEmpty()) {
                                append("\n\nHost access:\n")
                                append(installPrompt.origins.joinToString("\n") { "• $it" })
                            }
                        }
                    )
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(
                        onClick = { viewModel.resolveExtensionInstallPrompt(true) }
                    ) { Text("Allow") }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(
                        onClick = { viewModel.resolveExtensionInstallPrompt(false) }
                    ) { Text("Deny") }
                }
            )
        }
        ContextLinkDialog(viewModel = viewModel)
        viewModel.imageViewerUrl?.let { url ->
            MediaViewer(uri = url, onClose = { viewModel.closeImageViewer() })
        }
    }
}

@Composable
private fun GeckoViewHost(viewModel: MainViewModel, tab: BrowserTab) {
    // Recreate the GeckoView on resume: after backgrounding, the old
    // SurfaceView surface is destroyed and Gecko never repaints into it
    // (blank/black page until next navigation — verified on device).
    // Keying AndroidView by the resume tick discards the stale view and
    // binds the same session to a fresh surface. The tick is read during
    // composition so resume actually recomposes this host.
    var resumeTick by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val currentResumeTick = resumeTick
    androidx.compose.runtime.key(currentResumeTick) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            val activity = context.findActivity() ?: context
            GeckoView(activity).apply {
                android.util.Log.i("ApexResume", "GeckoView created tick=$currentResumeTick")
                // Keep Gecko's default backend: Compose backdrop capture over a TextureView
                // can suppress or partially render web content on some GPU drivers.
                if (activity is android.app.Activity) {
                    activityContextDelegate = GeckoView.ActivityContextDelegate { activity }
                }
                viewModel.attachGeckoView(this)
                bindSession(tab)
                installSitePullToRefresh(viewModel)
            }
        },
        update = { view ->
            if (view.session !== tab.session) {
                view.bindSession(tab)
            }
        },
        onRelease = { view ->
            // During resume recreation Compose may release the old view
            // after the replacement has already bound the same session.
            // Only the currently attached view may deactivate/detach it;
            // a stale release must not deactivate the live session. In
            // particular, never call releaseSession() on a stale view
            // whose session now belongs to the replacement view: Gecko
            // would detach/clear that session from the new surface too.
            val wasActiveView = viewModel.detachGeckoView(view)
            // Resolve the tab this view is actually bound to now; the
            // captured `tab` may be stale after a tab switch.
            val releasedTab = viewModel.tabs.firstOrNull { it.session === view.session } ?: tab
            android.util.Log.i(
                "ApexResume",
                "GeckoView released tick=$currentResumeTick wasActive=$wasActiveView sessionSame=${view.session === releasedTab.session}"
            )
            if (wasActiveView) {
                runCatching { releasedTab.session.setActive(false) }
                runCatching { view.releaseSession() }
            }
        }
    )
    }
}

/**
 * Observes touches on the page without consuming them: GeckoView still gets
 * every event for scrolling and tapping. When the page is already at the
 * very top and the finger pulls down past the threshold, the page reloads —
 * the same gesture Chrome and Brave offer on websites.
 */
private fun GeckoView.installSitePullToRefresh(viewModel: MainViewModel) {
    var tracking = false
    var boundAtDown: BrowserTab? = null
    var directionLocked = false
    var startX = 0f
    var startY = 0f
    var lastDy = 0f
    setOnTouchListener { view, event ->
        val density = view.resources.displayMetrics.density
        val threshold = 130f * density
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.x
                startY = event.y
                lastDy = 0f
                directionLocked = false
                val tab = viewModel.activeTab
                // The touch must be on the view actually bound to the
                // active tab; during a switch this view may still show the
                // outgoing tab while activeTab already points at the next.
                boundAtDown = viewModel.tabs.firstOrNull { it.session === session }
                tracking = tab != null &&
                    boundAtDown === tab &&
                    tab.scrollY == 0 &&
                    !tab.isLoading &&
                    !viewModel.isFullscreen &&
                    !viewModel.findBarVisible
                if (!tracking) viewModel.clearPullRefreshProgress()
            }
            MotionEvent.ACTION_MOVE -> {
                if (tracking) {
                    val tab = viewModel.activeTab
                    if (tab == null || tab !== boundAtDown || tab.scrollY > 0) {
                        tracking = false
                        viewModel.clearPullRefreshProgress()
                    } else {
                        val dy = event.y - startY
                        val dx = event.x - startX
                        val absDx = if (dx < 0f) -dx else dx
                        if (!directionLocked) {
                            // Lock onto a clearly downward pull early; any
                            // other gesture (scroll up, sideways) disarms.
                            if (maxOf(dy, absDx) > 24f * density) {
                                directionLocked = dy > 0f && dy > absDx
                                if (!directionLocked) {
                                    tracking = false
                                    viewModel.clearPullRefreshProgress()
                                }
                            }
                        }
                        if (tracking && directionLocked) {
                            viewModel.setPullRefreshProgress(dy / threshold)
                            lastDy = dy
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                if (tracking) {
                    val tab = viewModel.activeTab
                    val dy = event.y - startY
                    val dx = event.x - startX
                    val absDx = if (dx < 0f) -dx else dx
                    // Only fire if the finger is still pulling outward at
                    // release — pushing back up (scrolling up) cancels.
                    val stillPullingOut = dy >= lastDy - 12f * density
                    if (tab != null && tab === boundAtDown && tab.scrollY == 0 && directionLocked &&
                        dy >= threshold && dy > absDx && stillPullingOut
                    ) {
                        viewModel.beginPullRefresh()
                    } else {
                        viewModel.clearPullRefreshProgress()
                    }
                }
                tracking = false
            }
            MotionEvent.ACTION_CANCEL -> {
                tracking = false
                viewModel.clearPullRefreshProgress()
            }
        }
        false
    }
}

/** Opens DNS + TLS to [host] ahead of navigation. Best-effort only. */
private fun preconnectToHost(host: String) {
    // C5 defense in depth: callers already skip Tor/private/onion, but a
    // direct connection to an .onion name must never start from here.
    if (TorConfig.isOnionUrl(host)) return
    var connection: java.net.HttpURLConnection? = null
    try {
        connection = java.net.URL("https://$host/").openConnection() as java.net.HttpURLConnection
        connection.connectTimeout = 3000
        connection.readTimeout = 3000
        connection.instanceFollowRedirects = false
        connection.connect()
    } catch (_: Exception) {
        // Preconnect is an optimization; failures are expected offline.
    } finally {
        runCatching { connection?.disconnect() }
    }
}

private fun typedHost(text: String): String? {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed.contains(' ')) return null
    val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
    val host = runCatching { android.net.Uri.parse(candidate).host }.getOrNull() ?: return null
    return host.takeIf { it.contains('.') || it.equals("localhost", ignoreCase = true) }
}

private fun GeckoView.bindSession(tab: BrowserTab) {
    // Popup sessions are opened by Gecko itself; attaching early breaks them.
    if (tab.awaitingGeckoOpen && !tab.session.isOpen) return
    runCatching {
        if (!tab.session.isOpen) {
            val runtime = ApexApplication.instance.engine?.runtime
            if (runtime != null) tab.session.open(runtime)
        }
        if (session !== tab.session) setSession(tab.session)
        tab.session.setActive(true)
    }.onFailure {
        android.util.Log.w("BrowserScreen", "Unable to bind GeckoSession", it)
    }
}

private fun android.content.Context.findActivity(): android.content.Context? {
    var current: android.content.Context? = this
    while (current is android.content.ContextWrapper) {
        if (current is android.app.Activity) return current
        current = current.baseContext
    }
    return null
}

@Composable
private fun EngineError(
    message: String,
    onRestart: (android.content.Context) -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Browser engine unavailable", style = MaterialTheme.typography.titleLarge)
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 12.dp)
        )
        // M19: a real process restart (persist tabs + relaunch) — recreating
        // the activity cannot revive a GeckoRuntime that failed to start.
        Button(onClick = { onRestart(context) }) {
            Text("Restart the app")
        }
    }
}
