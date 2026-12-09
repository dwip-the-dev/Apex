package com.apex.browser.apexInternal.games

import android.content.Context
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.apex.browser.apexInternal.InternalHeader
import java.io.File
import kotlin.math.min
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Minimum gap (fraction of canvas width) kept between consecutive Dino obstacles. */
private const val MIN_OBSTACLE_SPACING = 0.35f

/** Aim Trainer round length in seconds. */
private const val AIM_ROUND_SECONDS = 15f

private const val HTML_GAME_PREFIX = "html:"

private data class HtmlGame(val folder: String, val title: String)

/**
 * Games index (styled like the Tools page: a stack of cards) plus one
 * page per game. Built-in Kotlin games render natively; HTML games are
 * discovered at runtime from `assets/games/<folder>/index.html`, so a
 * new game is added by dropping a self-contained folder there and
 * rebuilding — no Kotlin changes. HTML games are offline-only: the
 * WebView refuses every non-file navigation, so game code can never
 * reach the network (and never bypasses Tor routing).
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
                GameCard("Dino Runner", "Tap to jump over the cacti") { openGame = "dino" }
                Spacer(Modifier.height(14.dp))
                GameCard("Aim Trainer", "Tap the targets against the clock") { openGame = "aim" }
                htmlGames.forEach { game ->
                    Spacer(Modifier.height(14.dp))
                    GameCard(game.title, "HTML game · ${game.folder}") {
                        openGame = HTML_GAME_PREFIX + game.folder
                    }
                }
                Spacer(Modifier.height(28.dp))
            }
        } else {
            val title = when {
                current == "dino" -> "Dino Runner"
                current == "aim" -> "Aim Trainer"
                current.startsWith(HTML_GAME_PREFIX) ->
                    htmlGames.firstOrNull { it.folder == current.removePrefix(HTML_GAME_PREFIX) }?.title
                        ?: current.removePrefix(HTML_GAME_PREFIX)
                else -> "Game"
            }
            GamePageHeader(title = title, onBack = { openGame = null })
            when {
                current == "dino" -> DinoGamePage()
                current == "aim" -> AimTrainerPage()
                current.startsWith(HTML_GAME_PREFIX) ->
                    HtmlGamePage(folder = current.removePrefix(HTML_GAME_PREFIX))
                else -> Unit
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

@Composable
private fun DinoGamePage() {
    var started by remember { mutableStateOf(false) }
    var gameOver by remember { mutableStateOf(false) }
    var airborneHeight by remember { mutableFloatStateOf(0f) }
    var velocity by remember { mutableFloatStateOf(0f) }
    var obstacles by remember { mutableStateOf(listOf(0.85f, 1.25f, 1.7f)) }
    var distance by remember { mutableFloatStateOf(0f) }
    var lastFrame by remember { mutableStateOf(0L) }

    fun reset() {
        airborneHeight = 0f
        velocity = 0f
        obstacles = listOf(0.85f, 1.25f, 1.7f)
        distance = 0f
        gameOver = false
        started = true
    }

    fun jump() {
        if (!started || gameOver) {
            reset()
        } else if (airborneHeight <= 0.001f) {
            velocity = 1.45f
        }
    }

    LaunchedEffect(started, gameOver) {
        if (started && !gameOver) {
            lastFrame = withFrameMillis { it }
            while (started && !gameOver) {
                withFrameMillis { frame ->
                    val dt = ((frame - lastFrame) / 1000f).coerceIn(0f, 0.05f)
                    lastFrame = frame
                    velocity -= 3.4f * dt
                    airborneHeight += velocity * dt
                    if (airborneHeight <= 0f) {
                        airborneHeight = 0f
                        velocity = 0f
                    }
                    val speed = 0.38f + distance * 0.004f
                    distance += speed * dt
                    // Move every obstacle, then recycle any that left the
                    // screen. A recycled obstacle only respawns at least
                    // MIN_OBSTACLE_SPACING past the rightmost other obstacle,
                    // so spawns can never land on top of an existing one.
                    val movedObstacles = obstacles.map { it - speed * dt }.toMutableList()
                    for (i in movedObstacles.indices) {
                        if (movedObstacles[i] < -0.08f) {
                            val rightmostOther = movedObstacles
                                .filterIndexed { otherIndex, _ -> otherIndex != i }
                                .maxOrNull() ?: 0f
                            movedObstacles[i] = maxOf(
                                1.05f + Random.nextFloat() * 0.45f,
                                rightmostOther + MIN_OBSTACLE_SPACING
                            )
                        }
                    }
                    obstacles = movedObstacles
                    val hit = obstacles.any { x -> x in 0.10f..0.20f && airborneHeight < 0.10f }
                    if (hit) gameOver = true
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Text(
            "Score: ${(distance * 10).toInt()} · tap to jump",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(240.dp)) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFFBFE3F2), Color(0xFFF6E7C8))
                        )
                    )
                    .semantics {
                        contentDescription = when {
                            !started -> "Dino Runner game area, tap to start"
                            gameOver -> "Dino Runner game area, tap to restart"
                            else -> "Dino Runner game area, tap to jump"
                        }
                        onClick {
                            jump()
                            true
                        }
                    }
                    .pointerInput(started, gameOver) {
                        detectTapGestures { jump() }
                    }
            ) {
                val groundY = size.height * 0.84f
                drawRect(
                    color = Color(0xFF8A6D4B),
                    topLeft = Offset(0f, groundY),
                    size = Size(size.width, size.height - groundY)
                )
                obstacles.forEach { xFrac ->
                    val w = size.width * 0.035f
                    val h = size.height * 0.16f
                    drawRoundRect(
                        color = Color(0xFF2E7D32),
                        topLeft = Offset(xFrac * size.width, groundY - h),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                    drawRoundRect(
                        color = Color(0xFF2E7D32),
                        topLeft = Offset(xFrac * size.width - w * 0.35f, groundY - h * 0.7f),
                        size = Size(w * 0.7f, h * 0.45f),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                }
                val dinoW = size.width * 0.075f
                val dinoH = size.height * 0.14f
                val dinoX = size.width * 0.12f
                val dinoY = groundY - dinoH - airborneHeight * size.height * 0.5f
                drawRoundRect(
                    color = Color(0xFF455A64),
                    topLeft = Offset(dinoX, dinoY),
                    size = Size(dinoW, dinoH),
                    cornerRadius = CornerRadius(10f, 10f)
                )
                drawCircle(
                    color = Color(0xFF455A64),
                    radius = dinoH * 0.32f,
                    center = Offset(dinoX + dinoW * 0.85f, dinoY + dinoH * 0.15f)
                )
                drawCircle(
                    color = Color.White,
                    radius = dinoH * 0.09f,
                    center = Offset(dinoX + dinoW * 0.95f, dinoY + dinoH * 0.08f)
                )
            }
            if (!started) {
                Text(
                    "Tap to start",
                    modifier = Modifier.align(Alignment.Center),
                    color = Color(0xFF263238),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            if (gameOver) {
                Text(
                    "Game over · ${(distance * 10).toInt()} · tap to restart",
                    modifier = Modifier.align(Alignment.Center),
                    color = Color(0xFFB3261E),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { reset() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (started && !gameOver) "Restart" else "Start")
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun AimTrainerPage() {
    var target by remember { mutableStateOf(0.5f to 0.5f) }
    var score by remember { mutableIntStateOf(0) }
    var timeLeft by remember { mutableFloatStateOf(AIM_ROUND_SECONDS) }
    var running by remember { mutableStateOf(false) }
    var roundStartMillis by remember { mutableLongStateOf(0L) }

    // Timer is derived from the round start timestamp each frame, so
    // frame drops / scheduling delays do not accumulate drift the way a
    // fixed 100ms delay loop would.
    LaunchedEffect(running, roundStartMillis) {
        if (running) {
            while (running) {
                withFrameMillis {
                    val elapsedSeconds =
                        (System.currentTimeMillis() - roundStartMillis) / 1000f
                    timeLeft = (AIM_ROUND_SECONDS - elapsedSeconds)
                        .coerceAtLeast(0f)
                    if (timeLeft <= 0f) running = false
                }
            }
        }
    }

    fun newTarget() {
        target = (0.12f + Random.nextFloat() * 0.76f) to (0.15f + Random.nextFloat() * 0.7f)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Text(
            if (running) "Score: $score · ${"%.1f".format(timeLeft)}s"
            else "Score: $score · tap Start, then tap the target",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(260.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .semantics {
                        contentDescription = if (running) {
                            "Aim Trainer game area, tap the target"
                        } else {
                            "Aim Trainer game area, tap Start to begin"
                        }
                    }
                    .pointerInput(running, target) {
                        detectTapGestures { offset ->
                            if (!running) return@detectTapGestures
                            // Hit-test in actual canvas pixels: the target is
                            // a circle whose radius derives from the smaller
                            // canvas dimension, matching the drawn circle.
                            val centerX = target.first * size.width
                            val centerY = target.second * size.height
                            val radius = min(size.width, size.height) * 0.07f
                            val dx = offset.x - centerX
                            val dy = offset.y - centerY
                            val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                            if (dist <= radius) {
                                score++
                                newTarget()
                            }
                        }
                    }
            ) {
                if (running) {
                    val center = Offset(
                        target.first * size.width,
                        target.second * size.height
                    )
                    val radius = min(size.width, size.height) * 0.07f
                    drawCircle(
                        color = Color(0xFFB3261E),
                        radius = radius,
                        center = center
                    )
                    drawCircle(
                        color = Color.White,
                        radius = radius * 0.45f,
                        center = center
                    )
                }
            }
            if (!running) {
                Text(
                    "Tap Start",
                    modifier = Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                score = 0
                timeLeft = AIM_ROUND_SECONDS
                newTarget()
                roundStartMillis = System.currentTimeMillis()
                running = true
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (running) "Restart 15s round" else "Start 15s round")
        }
        Spacer(Modifier.height(28.dp))
    }
}

// ---------------------------------------------------------------------------
// HTML games: drop-in folders under assets/games/<folder>/index.html
// ---------------------------------------------------------------------------

private fun discoverHtmlGames(context: Context): List<HtmlGame> {
    val folders = context.assets.list("games").orEmpty()
    return folders.mapNotNull { folder ->
        val indexPath = "games/$folder/index.html"
        val title = runCatching {
            context.assets.open(indexPath).use { input ->
                val buffer = ByteArray(64 * 1024)
                val read = input.read(buffer)
                val head = if (read > 0) String(buffer, 0, read, Charsets.UTF_8) else ""
                val match = Regex("<title[^>]*>([^<]+)</title>", RegexOption.IGNORE_CASE)
                    .find(head)
                match?.groupValues?.getOrNull(1)
                    ?.replace("&amp;", "&")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
            }
        }.getOrNull() ?: prettyFolderName(folder)
        // Only folders that actually contain an index.html are games;
        // list() also surfaces plain files, which the open above rejects.
        val hasIndex = runCatching {
            context.assets.open(indexPath).close()
            true
        }.getOrDefault(false)
        if (hasIndex) HtmlGame(folder = folder, title = title) else null
    }.sortedBy { it.title.lowercase() }
}

private fun prettyFolderName(folder: String): String =
    folder.replace('-', ' ').replace('_', ' ')
        .split(' ')
        .filter { it.isNotBlank() }
        .joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
        .ifBlank { folder }

/** Copies a bundled HTML game into cache so WebView can load it from file://. */
private fun copyAssetGame(context: Context, folder: String): File {
    // The folder name ultimately comes from restored UI state; only
    // ever accept a single plain path segment.
    require(folder.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]*")) && !folder.contains("..")) {
        "Invalid game folder: $folder"
    }
    val base = File(context.cacheDir, "games/$folder")
    base.mkdirs()
    val baseCanonical = base.canonicalPath

    fun copyDir(assetPath: String, outDir: File) {
        val entries = context.assets.list(assetPath).orEmpty()
        for (entry in entries) {
            if (entry.isBlank() || entry == "." || entry == "..") continue
            val childPath = "$assetPath/$entry"
            val childOut = File(outDir, entry)
            // Never write outside the game's cache directory, even if a
            // future asset tree contains odd entry names.
            if (!childOut.canonicalPath.startsWith(baseCanonical + File.separator)) continue
            val children = context.assets.list(childPath)
            if (!children.isNullOrEmpty()) {
                childOut.mkdirs()
                copyDir(childPath, childOut)
            } else {
                // list() is empty for regular files AND for empty
                // directories. Only copy when the entry actually opens
                // as a file; an empty directory must not abort the whole
                // game copy with an exception.
                val opened = runCatching { context.assets.open(childPath) }.getOrNull()
                if (opened == null) {
                    childOut.mkdirs()
                    continue
                }
                opened.use { input ->
                    childOut.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
    }

    copyDir("games/$folder", base)
    // Shared libraries (e.g. TomMalbran/games imports ../../utils/*.js
    // relative to each game) live beside the game folders; copy them
    // into the same relative spot so those imports keep resolving.
    val utilsOut = File(base.parentFile, "utils")
    if (!File(utilsOut, "Utils.js").exists()) {
        runCatching { copyDir("games/utils", utilsOut) }
    }
    return base
}

@Composable
private fun HtmlGamePage(folder: String) {
    val context = LocalContext.current
    val gamesRoot = remember {
        runCatching { File(context.cacheDir, "games").canonicalPath }
            .getOrDefault(File(context.cacheDir, "games").absolutePath)
    }
    var copyFailed by remember(folder) { mutableStateOf(false) }
    val gameDir by produceState<File?>(null, folder) {
        value = withContext(Dispatchers.IO) {
            runCatching { copyAssetGame(context, folder) }
                .onFailure { copyFailed = true }
                .getOrNull()
        }
    }
    // A file: URL is allowed only when its canonical path stays inside
    // the games cache root (a raw prefix check would accept
    // ".../games/../secret" and sibling ".../games-evil/..." paths).
    fun isAllowedFileUrl(url: android.net.Uri): Boolean {
        if (url.scheme != "file") return false
        val rawPath = url.path ?: return false
        val canonical = runCatching { File(rawPath).canonicalPath }
            .getOrDefault(rawPath)
        return canonical == gamesRoot || canonical.startsWith(gamesRoot + File.separator)
    }
    val webView = remember(folder) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            // Local bundled files only; network stays unreachable from
            // game pages so nothing can bypass Tor routing.
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            settings.allowFileAccessFromFileURLs = false
            settings.allowUniversalAccessFromFileURLs = false
            settings.setSupportZoom(true)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: android.webkit.WebResourceRequest
                ): Boolean = !isAllowedFileUrl(request.url)

                // Subresource loads (script/img/fetch/XHR) never pass
                // through shouldOverrideUrlLoading, so without this a
                // game could still reach the network directly from the
                // WebView — bypassing Tor routing entirely. Refuse every
                // non-local request with an empty response.
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: android.webkit.WebResourceRequest?
                ): android.webkit.WebResourceResponse? {
                    val url = request?.url ?: return null
                    if (isAllowedFileUrl(url)) return null
                    return android.webkit.WebResourceResponse(
                        "text/plain", "UTF-8", ByteArray(0).inputStream()
                    )
                }
            }
        }
    }
    DisposableEffect(webView) {
        onDispose { webView.destroy() }
    }
    val dir = gameDir
    LaunchedEffect(dir) {
        if (dir != null) {
            webView.loadUrl(android.net.Uri.fromFile(File(dir, "index.html")).toString())
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        if (dir == null && copyFailed) {
            Text(
                "Couldn't load this game.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        } else if (dir == null) {
            CircularProgressIndicator()
        } else {
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
