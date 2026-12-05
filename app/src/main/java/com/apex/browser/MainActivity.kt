package com.apex.browser

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.PopupProperties
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.apex.browser.engine.GeckoSessionWrapper
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.AddressBar
import com.apex.browser.ui.components.BrowserToolbar
import com.apex.browser.ui.components.NewTabPage
import com.apex.browser.ui.components.RecentSite
import com.apex.browser.ui.components.TabPreview
import com.apex.browser.ui.components.ToolbarPosition
import com.apex.browser.ui.theme.ApexSemanticColors
import com.apex.browser.ui.theme.ApexTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoView
import timber.log.Timber

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var geckoView: GeckoView? = null
    private var currentSession: GeckoSessionWrapper? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Enable edge-to-edge
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // Set up system bar appearance
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false

        setContent {
            ApexTheme {
                BrowserScreen(
                    viewModel = viewModel,
                    onGeckoViewCreated = { view ->
                        geckoView = view
                        initializeGeckoSession()
                    }
                )
            }
        }

        // Handle intent (e.g., from external links)
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        intent?.let { handleIntent(it) }
    }

    private fun handleIntent(intent: Intent) {
        val action = intent.action
        val data = intent.data
        if (action == Intent.ACTION_VIEW && data != null) {
            val url = data.toString()
            viewModel.onAddressSubmitted(url)
        }
    }

    private fun initializeGeckoSession() {
        val app = application as ApexApplication
        val manager = app.getGeckoViewManager()

        currentSession = manager.createSessionForView(geckoView!!, false)

        // Set up session observers
        currentSession?.session?.navigationDelegate = object : GeckoSessionWrapper(currentSession!!).navigationDelegate {
            override fun onPageStart(session: org.mozilla.geckoview.GeckoSession, url: String) {
                viewModel.onPageLoadStart(url)
            }

            override fun onPageStop(session: org.mozilla.geckoview.GeckoSession, url: String, success: Boolean) {
                viewModel.onPageLoadStop(url, success)
            }

            override fun onTitleChange(session: org.mozilla.geckoview.GeckoSession, title: String?) {
                viewModel.onTitleChanged(title)
            }

            override fun onLocationChange(session: org.mozilla.geckoview.GeckoSession, uri: android.net.Uri) {
                runOnUiThread {
                    viewModel.onAddressChanged(uri.toString())
                }
            }

            override fun onHistoryChange(session: org.mozilla.geckoview.GeckoSession) {
                runOnUiThread {
                    viewModel.onNavigationStateChanged(session.canGoBack, session.canGoForward)
                }
            }
        }

        // Load homepage or new tab page
        loadHomepage()
    }

    private fun loadHomepage() {
        val app = application as ApexApplication
        val prefs = app.getPreferencesRepository()
        lifecycleScope.launch {
            val homepage = prefs.getHomepageUrl()
            if (homepage == "apex://newtab") {
                // New tab page is handled by Compose UI
            } else {
                currentSession?.loadUrl(homepage)
            }
        }
    }

    override fun onBackPressed() {
        if (currentSession?.canGoBack() == true) {
            currentSession?.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        currentSession?.session?.close()
        super.onDestroy()
    }
}

@Composable
fun BrowserScreen(
    viewModel: MainViewModel,
    onGeckoViewCreated: (GeckoView) -> Unit
) {
    var showAddressBar by remember { mutableStateOf(true) }
    var showToolbar by remember { mutableStateOf(true) }
    var showTabSwitcher by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var addressText by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }

    val context = LocalContext.current

    // Observe view model state
    val vmAddressText by viewModel.addressText.observeAsState("")
    val vmIsLoading by viewModel.isLoading.observeAsState(false)
    val vmCanGoBack by viewModel.canGoBack.observeAsState(false)
    val vmCanGoForward by viewModel.canGoForward.observeAsState(false)
    val vmCurrentTitle by viewModel.currentTitle.observeAsString("")
    val vmCurrentUrl by viewModel.currentUrl.observeAsString("")
    val vmShieldsStatus by viewModel.shieldsStatus.observeAsState(null)
    val vmTabCount by viewModel.tabCount.observeAsState(0)
    val vmIsPrivate by viewModel.isPrivate.observeAsState(false)
    val vmRecentSites by viewModel.recentSites.observeAsState(emptyList())
    val vmBookmarks by viewModel.bookmarks.observeAsState(emptyList())

    // Sync address text
    LaunchedEffect(vmAddressText) {
        if (vmAddressText != addressText) {
            addressText = vmAddressText
        }
    }

    LaunchedEffect(vmIsLoading) {
        isLoading = vmIsLoading
    }

    // Back handler
    BackHandler(enabled = true) {
        if (showTabSwitcher) {
            showTabSwitcher = false
        } else if (showMenu) {
            showMenu = false
        } else {
            // Let activity handle back
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Main content
        Column(modifier = Modifier.fillMaxSize()) {
            // Address bar (top)
            AnimatedVisibility(visible = showAddressBar) {
                AddressBar(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .statusBarsPadding(),
                    text = addressText,
                    onTextChange = { addressText = it },
                    onSubmit = { viewModel.onAddressSubmitted(it) },
                    onVoiceSearch = { /* TODO: Voice search */ },
                    onSecurityClick = { showMenu = true },
                    isLoading = isLoading,
                    canGoBack = vmCanGoBack,
                    canGoForward = vmCanGoForward,
                    onBack = { viewModel.goBack() },
                    onForward = { viewModel.goForward() },
                    onRefresh = { viewModel.reload() },
                    onStop = { viewModel.stop() },
                    onHome = { loadHomepage() }
                )
            }

            // GeckoView or New Tab Page
            Box(modifier = Modifier.fillMaxSize().weight(1f)) {
                if (vmCurrentUrl.isEmpty() && !isLoading) {
                    // New Tab Page
                    NewTabPage(
                        modifier = Modifier.fillMaxSize(),
                        onSearch = { query ->
                            viewModel.onAddressSubmitted(query)
                        },
                        onVoiceSearch = { /* TODO */ },
                        recentSites = vmRecentSites,
                        bookmarks = vmBookmarks
                    )
                } else {
                    // GeckoView
                    GeckoViewContainer(
                        modifier = Modifier.fillMaxSize(),
                        onViewCreated = onGeckoViewCreated
                    )
                }
            }

            // Bottom toolbar
            AnimatedVisibility(visible = showToolbar) {
                BrowserToolbar(
                    modifier = Modifier.fillMaxWidth(),
                    position = ToolbarPosition.BOTTOM,
                    onNewTab = { viewModel.newTab() },
                    onTabs = { showTabSwitcher = true },
                    onMenu = { showMenu = true },
                    tabCount = vmTabCount,
                    showPrivateIndicator = vmIsPrivate
                )
            }
        }

        // Tab Switcher Overlay
        AnimatedVisibility(visible = showTabSwitcher, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
            TabSwitcherOverlay(
                modifier = Modifier.fillMaxSize(),
                tabs = emptyList(), // Would come from tab manager
                onTabSelected = { showTabSwitcher = false },
                onTabClosed = { },
                onNewTab = { viewModel.newTab(); showTabSwitcher = false },
                onNewPrivateTab = { viewModel.newTab(true); showTabSwitcher = false },
                onClose = { showTabSwitcher = false }
            )
        }

        // Menu Overlay
        AnimatedVisibility(visible = showMenu, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
            MenuOverlay(
                modifier = Modifier.fillMaxSize(),
                onDismiss = { showMenu = false },
                onNewTab = { viewModel.newTab(); showMenu = false },
                onNewPrivateTab = { viewModel.newTab(true); showMenu = false },
                onBookmarks = { /* Navigate to bookmarks */ showMenu = false },
                onHistory = { /* Navigate to history */ showMenu = false },
                onDownloads = { /* Navigate to downloads */ showMenu = false },
                onSettings = { /* Navigate to settings */ showMenu = false },
                onShields = { /* Show shields panel */ showMenu = false }
            )
        }
    }
}

@Composable
fun GeckoViewContainer(
    modifier: Modifier = Modifier,
    onViewCreated: (GeckoView) -> Unit
) {
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { ctx ->
            GeckoView(ctx).apply {
                layoutParams = android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
        },
        modifier = modifier.fillMaxSize(),
        update = { view ->
            onViewCreated(view)
        }
    )
}

@Composable
fun TabSwitcherOverlay(
    modifier: Modifier = Modifier,
    tabs: List<TabPreviewData>,
    onTabSelected: (Long) -> Unit,
    onTabClosed: (Long) -> Unit,
    onNewTab: () -> Unit,
    onNewPrivateTab: () -> Unit,
    onClose: () -> Unit
) {
    val scrollState = rememberScrollState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f))
            .clickable(onClick = onClose)
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "Tabs", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = onNewPrivateTab) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Lock, contentDescription = "", tint = ApexSemanticColors.privateAccent, modifier = Modifier.size(20.dp))
                            Text(text = "Private", style = MaterialTheme.typography.labelMedium.copy(color = ApexSemanticColors.privateAccent))
                        }
                    }
                    IconButton(onClick = onNewTab) {
                        Icon(Icons.Default.Add, contentDescription = "New tab", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }

            // Tabs list
            if (tabs.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Tab, contentDescription = "", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(48.dp))
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))
                        Text(text = "No tabs open", style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                        Text(text = "Tap + to open a new tab", style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                    }
                }
            } else {
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 100.dp)
                ) {
                    items(tabs) { tab ->
                        item {
                            TabPreview(
                                modifier = Modifier.fillMaxWidth(),
                                title = tab.title,
                                url = tab.url,
                                thumbnail = tab.thumbnail,
                                isPrivate = tab.isPrivate,
                                isSelected = tab.isSelected,
                                onClick = { onTabSelected(tab.id) },
                                onClose = { onTabClosed(tab.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

data class TabPreviewData(
    val id: Long,
    val title: String?,
    val url: String?,
    val thumbnail: androidx.compose.ui.graphics.Bitmap? = null,
    val isPrivate: Boolean = false,
    val isSelected: Boolean = false
)

@Composable
fun MenuOverlay(
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit,
    onNewTab: () -> Unit,
    onNewPrivateTab: () -> Unit,
    onBookmarks: () -> Unit,
    onHistory: () -> Unit,
    onDownloads: () -> Unit,
    onSettings: () -> Unit,
    onShields: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.3f))
            .clickable(onClick = onDismiss)
    ) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp).statusBarsPadding()
        ) {
            Card(
                modifier = Modifier.width(280.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MenuItem(icon = Icons.Default.Add, text = "New tab", onClick = onNewTab)
                    MenuItem(icon = Icons.Default.Lock, text = "New private tab", onClick = onNewPrivateTab, iconTint = ApexSemanticColors.privateAccent)
                    androidx.compose.material.Divider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
                    MenuItem(icon = Icons.Default.BookmarkBorder, text = "Bookmarks", onClick = onBookmarks)
                    MenuItem(icon = Icons.Default.History, text = "History", onClick = onHistory)
                    MenuItem(icon = Icons.Default.Download, text = "Downloads", onClick = onDownloads)
                    MenuItem(icon = Icons.Default.Security, text = "Shields", onClick = onShields)
                    androidx.compose.material.Divider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(horizontal = 16.dp))
                    MenuItem(icon = Icons.Default.Settings, text = "Settings", onClick = onSettings)
                }
            }
        }
    }
}

@Composable
fun MenuItem(
    icon: androidx.compose.material.icons.filled.ImageVector,
    text: String,
    onClick: () -> Unit,
    iconTint: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(horizontal = 16.dp)
            .clickable(onClick = onClick)
            .background(Color.Transparent),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(16.dp))
        Text(text = text, style = MaterialTheme.typography.bodyLarge)
    }
}

// Helper extensions
inline fun <T> LiveData<T>.observeAsState(initial: T): T {
    return androidx.lifecycle.compose.observeAsState(this, initial).value
}

inline fun LiveData<String>.observeAsString(initial: String): String {
    return observeAsState(initial)
}