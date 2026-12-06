package com.apex.browser.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.apex.browser.ApexApplication
import com.apex.browser.ui.components.AddressBar
import com.apex.browser.ui.components.BrowserToolbar
import com.apex.browser.ui.components.NewTabPage
import com.apex.browser.ui.panels.BookmarksPanel
import com.apex.browser.ui.panels.DownloadsPanel
import com.apex.browser.ui.panels.HistoryPanel
import com.apex.browser.ui.panels.MenuPanel
import com.apex.browser.ui.panels.SearchEnginesPanel
import com.apex.browser.ui.panels.SettingsPanel
import com.apex.browser.ui.panels.ShieldsPanel
import com.apex.browser.ui.panels.TabsPanel
import com.apex.browser.ui.theme.ApexTheme
import org.mozilla.geckoview.GeckoView

@Composable
fun BrowserScreen(viewModel: MainViewModel, onExit: () -> Unit) {
    val settings by viewModel.settings.collectAsState()
    val darkTheme = when (settings.themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }

    ApexTheme(darkTheme = darkTheme) {
        Surface(modifier = Modifier.fillMaxSize()) {
            BrowserContent(viewModel = viewModel, onExit = onExit)
        }
    }
}

@Composable
private fun BrowserContent(viewModel: MainViewModel, onExit: () -> Unit) {
    val bookmarks by viewModel.bookmarks.collectAsState()
    val active = viewModel.activeTab

    var panel by remember { mutableStateOf<BrowserPanel?>(null) }
    var addressText by remember { mutableStateOf("") }

    LaunchedEffect(active?.url) {
        addressText = active?.url.orEmpty()
    }

    BackHandler {
        when {
            panel != null -> panel = null
            active?.canGoBack == true -> viewModel.goBack()
            else -> onExit()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (viewModel.engineError != null) {
                EngineError(viewModel.engineError!!)
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                ) {
                    AddressBar(
                        text = addressText,
                        onTextChange = { addressText = it },
                        onSubmit = { viewModel.loadAddress(it) },
                        isLoading = active?.isLoading == true,
                        canGoBack = active?.canGoBack == true,
                        canGoForward = active?.canGoForward == true,
                        isSecure = active?.isSecure == true,
                        onBack = { viewModel.goBack() },
                        onForward = { viewModel.goForward() },
                        onReload = { viewModel.reload() },
                        onStop = { viewModel.stop() },
                        onShieldsClick = { panel = BrowserPanel.SHIELDS }
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (active != null) {
                        GeckoViewHost(viewModel = viewModel, tab = active)
                    }
                    if (active == null || active.url.isBlank()) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            NewTabPage(
                                bookmarks = bookmarks,
                                isPrivate = active?.isPrivate == true,
                                onSearch = { viewModel.loadAddress(it) },
                                onOpenBookmark = { viewModel.loadAddress(it) }
                            )
                        }
                    }
                }

                BrowserToolbar(
                    tabCount = viewModel.tabs.size,
                    isPrivate = active?.isPrivate == true,
                    onHome = { viewModel.goHome() },
                    onBookmark = { viewModel.bookmarkCurrent() },
                    onTabs = { panel = BrowserPanel.TABS },
                    onMenu = { panel = BrowserPanel.MENU }
                )
            }
        }

        panel?.let { current ->
            Surface(modifier = Modifier.fillMaxSize()) {
                when (current) {
                    BrowserPanel.TABS -> TabsPanel(viewModel) { panel = null }
                    BrowserPanel.MENU -> MenuPanel(
                        viewModel = viewModel,
                        onClose = { panel = null },
                        onOpenPanel = { panel = it }
                    )
                    BrowserPanel.BOOKMARKS -> BookmarksPanel(
                        viewModel = viewModel,
                        onClose = { panel = null },
                        onOpenUrl = { viewModel.loadAddress(it) }
                    )
                    BrowserPanel.HISTORY -> HistoryPanel(
                        viewModel = viewModel,
                        onClose = { panel = null },
                        onOpenUrl = { viewModel.loadAddress(it) }
                    )
                    BrowserPanel.DOWNLOADS -> DownloadsPanel(
                        viewModel = viewModel,
                        onClose = { panel = null }
                    )
                    BrowserPanel.SEARCH_ENGINES -> SearchEnginesPanel(
                        viewModel = viewModel,
                        onClose = { panel = null }
                    )
                    BrowserPanel.SHIELDS -> ShieldsPanel(
                        viewModel = viewModel,
                        onClose = { panel = null }
                    )
                    BrowserPanel.SETTINGS -> SettingsPanel(
                        viewModel = viewModel,
                        onClose = { panel = null },
                        onOpenSearchEngines = { panel = BrowserPanel.SEARCH_ENGINES },
                        onOpenShields = { panel = BrowserPanel.SHIELDS }
                    )
                }
            }
        }
    }
}

@Composable
private fun GeckoViewHost(viewModel: MainViewModel, tab: BrowserTab) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            val activity = context.findActivity() ?: context
            GeckoView(activity).apply {
                if (activity is android.app.Activity) {
                    activityContextDelegate = GeckoView.ActivityContextDelegate { activity }
                }
                viewModel.attachGeckoView(this)
                bindSession(tab)
            }
        },
        update = { view ->
            if (view.session !== tab.session) {
                view.bindSession(tab)
            }
        },
        onRelease = { view ->
            runCatching { view.releaseSession() }
            viewModel.detachGeckoView(view)
        }
    )
}

private fun GeckoView.bindSession(tab: BrowserTab) {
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
private fun EngineError(message: String) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
    ) {
        Text(
            text = "Browser engine unavailable",
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 12.dp)
        )
        Button(onClick = {}) {
            Text("Restart the app")
        }
    }
}
