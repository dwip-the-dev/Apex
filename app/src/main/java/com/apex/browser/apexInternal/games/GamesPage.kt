package com.apex.browser.apexInternal.games

import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import com.apex.browser.apexInternal.InternalHeader
import java.io.ByteArrayInputStream

private const val HTML_GAME_PREFIX = "html:"
private const val GAMES_DOMAIN = "apex.games"

private data class HtmlGame(val folder: String, val title: String)

/**
 * Games index (styled like the Tools page: a stack of cards) plus one
 * page per game. Games are drop-in HTML folders discovered at runtime
 * from `assets/games/<folder>/index.html` — add a folder and rebuild,
 * no registration needed. They are served by WebViewAssetLoader over
 * the fake https origin https://apex.games (assets map 1:1), which
 * makes ES-module scripts work (file:// module loads are CORS-blocked)
 * while every non-local request is refused: games stay fully offline
 * and can never bypass Tor routing. Wide-viewport + overview loading
 * fits desktop-designed games to phone width.
 */
@Composable
fun ApexGamesPage() {
    val context = LocalContext.current
    val htmlGames = remember { discoverHtmlGames(context) }
    var openGame by rememberSaveable { mutableStateOf<String?>(null) }

    // Back from a game page returns to the games list, not the browser home.
    BackHandler(enabled = openGame != null) { openGame = null }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        val current = openGame
        if (current == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                InternalHeader("Games", "apex://games · tiny games that run offline")
                htmlGames.forEachIndexed { index, game ->
                    if (index > 0) {
                        Spacer(Modifier.height(14.dp))
                    }
                    GameCard(game.title, "HTML game · ${game.folder}") {
                        openGame = HTML_GAME_PREFIX + game.folder
                    }
                }
                Spacer(Modifier.height(28.dp))
            }
        } else {
            val folder = current.removePrefix(HTML_GAME_PREFIX)
            // Only ever open folders found by discovery (single path
            // segments from the asset listing — no traversal possible).
            val game = htmlGames.firstOrNull { it.folder == folder }
            if (game != null) {
                GamePageHeader(title = game.title, onBack = { openGame = null })
                HtmlGamePage(folder = game.folder)
            } else {
                GamePageHeader(title = "Game", onBack = { openGame = null })
            }
        }
    }
}

@Composable
private fun GameCard(title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                "›",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.headlineSmall
            )
        }
    }
}

@Composable
private fun GamePageHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onBack) { Text("‹ Games") }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

// ---------------------------------------------------------------------------
// HTML games: drop-in folders under assets/games/<folder>/index.html
// ---------------------------------------------------------------------------

private fun discoverHtmlGames(context: android.content.Context): List<HtmlGame> {
    val folders = context.assets.list("games").orEmpty()
    return folders.mapNotNull { folder ->
        // Single plain path segment only (asset listings already are,
        // but never trust a name containing separators or dots-only).
        if (!folder.matches(Regex("[A-Za-z0-9._-]+")) || folder == "." || folder == "..") {
            return@mapNotNull null
        }
        // One open serves as existence check + title source.
        val head = runCatching {
            context.assets.open("games/$folder/index.html").use { input ->
                val buffer = ByteArray(64 * 1024)
                val read = input.read(buffer)
                if (read > 0) String(buffer, 0, read, Charsets.UTF_8) else ""
            }
        }.getOrNull() ?: return@mapNotNull null
        val title = Regex("<title[^>]*>([^<]+)</title>", RegexOption.IGNORE_CASE)
            .find(head)
            ?.groupValues?.getOrNull(1)
            ?.replace("&amp;", "&")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: prettyFolderName(folder)
        HtmlGame(folder = folder, title = title)
    }.sortedBy { it.title.lowercase() }
}

private fun prettyFolderName(folder: String): String =
    folder.replace('-', ' ').replace('_', ' ')
        .split(' ')
        .filter { it.isNotBlank() }
        .joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
        .ifBlank { folder }

@Composable
private fun HtmlGamePage(folder: String) {
    val context = LocalContext.current
    val assetLoader = remember(context) {
        WebViewAssetLoader.Builder()
            .setDomain(GAMES_DOMAIN)
            .addPathHandler("/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
    }
    var loadError by remember(folder) { mutableStateOf<String?>(null) }
    val webView = remember(folder, assetLoader) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            // Assets come through the loader over https; file access is
            // both unneeded and a needless attack surface here.
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            // No wide-viewport/overview scaling: it squeezes desktop
            // layouts into a 980px viewport (tiny Bounce). The fit-to-width
            // zoom injected on page finish handles phone widths instead.
            settings.useWideViewPort = false
            settings.loadWithOverviewMode = false
            @Suppress("DEPRECATION")
            settings.setSupportZoom(true)
            settings.mediaPlaybackRequiresUserGesture = false
            // Games run in this separate Android WebView — Gecko, the
            // Shield extension, and all page content scripts never apply
            // here. Block network loads at the WebView level too, so a
            // game page cannot reach the network (or bypass Tor) at all.
            settings.blockNetworkLoads = true
            @Suppress("DEPRECATION")
            settings.setSafeBrowsingEnabled(false)
            setBackgroundColor(android.graphics.Color.BLACK)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    // Only the local fake origin may navigate; anything
                    // else (http/https/file/intent) is consumed/blocked.
                    return request.url.host != GAMES_DOMAIN
                }

                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? {
                    val url = request.url
                    if (url.host == GAMES_DOMAIN) {
                        val loaded = assetLoader.shouldInterceptRequest(url)
                        // Inject a device-width viewport into game index
                        // pages that lack one: without it the layout
                        // viewport is 980px and narrow games (Bounce)
                        // render tiny. Served bytes only; assets untouched.
                        val path = url.path.orEmpty()
                        if (loaded != null && path.endsWith("/index.html")) {
                            return injectViewportMeta(loaded)
                        }
                        return loaded
                    }
                    // Offline-only sandbox: refuse every non-local
                    // subresource so games can never reach the network
                    // (and never bypass Tor routing).
                    return WebResourceResponse(
                        "text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))
                    )
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceError
                ) {
                    if (request.isForMainFrame) {
                        loadError = "This game couldn't load. ${error.description}"
                    }
                }

                // onPageCommitVisible is not called for WebView's own error
                // page, so clearing the error here lets a successful Retry
                // hide the overlay while a failed retry keeps it.
                override fun onPageCommitVisible(view: WebView, url: String?) {
                    loadError = null
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    // Do not clear loadError here: WebView also calls
                    // onPageFinished after its own error page, which would
                    // hide the Retry overlay behind a blank screen.
                    // Mobile fit: shrink desktop layouts to phone width
                    // (zoom on <body> only, so injected controls stay
                    // full-size), and add touch controls for keyboard
                    // games. Re-runs are idempotent/guarded in-page.
                    view.evaluateJavascript(GAME_FIT_SCRIPT, null)
                }
            }
        }
    }
    DisposableEffect(webView) {
        onDispose { webView.destroy() }
    }
    LaunchedEffect(folder, webView) {
        webView.loadUrl("https://$GAMES_DOMAIN/games/$folder/index.html")
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        AndroidView(
            factory = { webView },
            modifier = Modifier.fillMaxSize()
        )
        val error = loadError
        if (error != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = { webView.reload() }) { Text("Retry") }
            }
        }
    }
}

/**
 * Inserts width=device-width viewport meta into a game index.html that
 * lacks one (desktop layouts otherwise lay out at 980px and render
 * tiny). Already-responsive pages (ours) pass through unchanged.
 */
private fun injectViewportMeta(loaded: WebResourceResponse): WebResourceResponse {
    val bytes = loaded.data?.readBytes() ?: return loaded
    val html = try {
        String(bytes, Charsets.UTF_8)
    } catch (_: Exception) {
        return WebResourceResponse(
            loaded.mimeType ?: "text/html",
            loaded.encoding ?: "utf-8",
            ByteArrayInputStream(bytes)
        )
    }
    if (html.contains("name=\"viewport\"", ignoreCase = true) ||
        html.contains("name='viewport'", ignoreCase = true)
    ) {
        return WebResourceResponse(
            loaded.mimeType ?: "text/html",
            loaded.encoding ?: "utf-8",
            ByteArrayInputStream(bytes)
        )
    }
    val meta = "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
    // Must match <head> exactly, not <header> (which [^>]* would consume).
    val withMeta = Regex("<head(?:\\s[^>]*)?>", RegexOption.IGNORE_CASE)
        .replaceFirst(html, "$0" + meta)
    val out = if (withMeta == html) html else withMeta
    return WebResourceResponse(
        loaded.mimeType ?: "text/html",
        loaded.encoding ?: "utf-8",
        ByteArrayInputStream(out.toByteArray(Charsets.UTF_8))
    )
}

// (controls injected on <html> stay full-size). Re-measures on resize
// and periodically while fonts/assets settle. No-op when already fitting.
private val GAME_FIT_SCRIPT =
    """
    (function(){function meas(){var minL=Infinity,maxR=-Infinity;try{document.querySelectorAll('*').forEach(function(el){var r=el.getBoundingClientRect();if(r.left<minL)minL=r.left;if(r.right>maxR)maxR=r.right;});}catch(e){}return{minL:minL,maxR:maxR};}function fit(){try{var t=document.body;if(!t)return;t.style.zoom='1';t.style.width='';t.style.marginLeft='0px';var vw=window.visualViewport?window.visualViewport.width:window.innerWidth;var m=meas();if(!isFinite(m.minL))return;var w=Math.max(m.maxR-m.minL,t.scrollWidth||0,document.documentElement.scrollWidth||0);var s=vw/Math.max(w,1);if(s>=1)return;t.style.width=w+'px';var z=s;t.style.zoom=String(z);var m2=meas();var w2=m2.maxR-m2.minL;if(w2>vw){z=z*vw/Math.max(w2,1);t.style.zoom=String(z);m2=meas();}if(m2.minL<0&&isFinite(m2.minL)){t.style.marginLeft=String(-m2.minL/Math.max(z,0.01))+'px';}}catch(e){}}fit();window.addEventListener('resize',fit);try{setInterval(fit,1500);}catch(e){}})();
    """.trim()
