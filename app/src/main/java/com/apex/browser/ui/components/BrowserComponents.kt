package com.apex.browser.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apex.browser.R
import com.apex.browser.data.Bookmark
import com.apex.browser.data.FaviconStore
import com.apex.browser.data.HistoryEntry
import com.apex.browser.apexInternal.home.HomeShortcuts
import com.apex.browser.ui.theme.ApexSemanticColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Staggered fade/rise entrance. Animates only alpha + translation (draw-phase
 * transforms), so it stays on the 120 Hz path without layout relabeling.
 *
 * Plays once per process: on activity recreation / resume the items would
 * otherwise replay mid-animation (perceived as chips "attached" to the
 * search bar / tiles sliding in), so later compositions start settled.
 */
private val hasPlayedEnterAnimation =
    java.util.concurrent.atomic.AtomicBoolean(false)

@Composable
fun EnterAnimation(
    delayMs: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val alreadyPlayed = remember { hasPlayedEnterAnimation.get() }
    val progress = remember { Animatable(if (alreadyPlayed) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!alreadyPlayed) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 420,
                    delayMillis = delayMs,
                    easing = FastOutSlowInEasing
                )
            )
            hasPlayedEnterAnimation.set(true)
        }
    }
    Box(
        modifier = modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * 28.dp.toPx()
        }
    ) {
        content()
    }
}

@Composable
fun SiteIcon(
    url: String,
    title: String,
    favicons: FaviconStore?,
    modifier: Modifier = Modifier,
    isPrivate: Boolean = false
) {
    val icon = favicons?.icon(url, isPrivate)
    val fallback = title.ifBlank {
        runCatching { android.net.Uri.parse(url).host.orEmpty() }.getOrNull().orEmpty()
    }.trim()
    val initial = fallback.firstOrNull()?.uppercase() ?: "•"
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (icon == null) MaterialTheme.colorScheme.surfaceContainerHighest
                else Color.White.copy(alpha = 0.94f)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().padding(5.dp),
                contentScale = ContentScale.Fit
            )
        } else {
            Text(
                initial,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/**
 * Swipe gestures on the (unfocused) address bar: swipe down focuses the
 * field for search, swipe sideways switches tabs. Events are observed in
 * the Initial pass and never consumed, so buttons and typing still work.
 */
private fun Modifier.addressBarGestures(
    editing: Boolean,
    focusRequester: FocusRequester,
    onSwipeTab: (Int) -> Unit
): Modifier = pointerInput(editing, focusRequester, onSwipeTab) {
    if (editing) return@pointerInput
    awaitPointerEventScope {
        var downId: PointerId? = null
        var downPos = Offset.Zero
        var isDown = false
        val threshold = 72.dp.toPx()
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull() ?: continue
            if (change.pressed && !isDown) {
                isDown = true
                downId = change.id
                downPos = change.position
            } else if (isDown && !change.pressed && change.id == downId) {
                val dx = change.position.x - downPos.x
                val dy = change.position.y - downPos.y
                val absDx = if (dx < 0f) -dx else dx
                val absDy = if (dy < 0f) -dy else dy
                when {
                    dy > threshold && dy > absDx -> focusRequester.requestFocus()
                    absDx > threshold && absDx > absDy ->
                        onSwipeTab(if (dx < 0f) 1 else -1)
                }
                isDown = false
                downId = null
            }
        }
    }
}

@Composable
fun AddressBar(
    text: String,
    onTextChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    onClear: () -> Unit,
    onReload: () -> Unit,
    onStop: () -> Unit,
    onShieldsClick: () -> Unit,
    shieldsEnabled: Boolean,
    isLoading: Boolean,
    isSecure: Boolean,
    torActive: Boolean = false,
    progress: Int,
    tabCount: Int,
    onBack: () -> Unit,
    onTabs: () -> Unit,
    onMenu: () -> Unit,
    onSwipeTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var addressHasFocus by remember { mutableStateOf(false) }
    val lockTint by animateColorAsState(
        targetValue = if (shieldsEnabled) ApexSemanticColors.shieldsUp else ApexSemanticColors.shieldsDown,
        animationSpec = tween(320),
        label = "lockTint"
    )
    val animatedProgress by animateFloatAsState(
        targetValue = if (isLoading) progress.coerceIn(2, 100) / 100f else 0f,
        animationSpec = tween(260),
        label = "loadProgress"
    )

    // iOS-style floating capsule address field: translucent rounded pill
    // with a hairline border instead of a heavy elevated bar.
    Column(modifier = modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .addressBarGestures(addressHasFocus, focusRequester, onSwipeTab),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
            tonalElevation = 0.dp,
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        "Back",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
                TextField(
                    value = text,
                    onValueChange = onTextChange,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .widthIn(min = 80.dp)
                        .focusRequester(focusRequester)
                        .onFocusChanged {
                            addressHasFocus = it.isFocused
                            onFocusChanged(it.isFocused)
                        },
                    singleLine = true,
                    leadingIcon = {
                        IconButton(onClick = onShieldsClick, modifier = Modifier.size(48.dp)) {
                            Icon(
                                Icons.Default.Lock,
                                if (isSecure) {
                                    if (shieldsEnabled) "Secure connection. Privacy and security"
                                    else "Secure connection. Privacy and security. Protection is off"
                                } else {
                                    if (shieldsEnabled) "Not secure. Privacy and security"
                                    else "Not secure. Privacy and security. Protection is off"
                                },
                                tint = if (isSecure) lockTint else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    placeholder = {
                        Text(
                            "Search or enter address",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = {
                        onSubmit(text)
                        keyboardController?.hide()
                        focusManager.clearFocus()
                    }),
                    colors = TextFieldDefaults.colors(
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    )
                )
                if (torActive) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.padding(end = 2.dp)
                    ) {
                        Text(
                            "Tor",
                            Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                AnimatedContent(
                    targetState = when {
                        addressHasFocus && text.isNotEmpty() -> "clear"
                        isLoading -> "stop"
                        else -> "reload"
                    },
                    transitionSpec = {
                        (fadeIn(tween(160)) +
                            scaleIn(
                                initialScale = 0.65f,
                                animationSpec = spring(dampingRatio = 0.55f, stiffness = 520f)
                            )) togetherWith
                            (fadeOut(tween(110)) +
                                scaleOut(
                                    targetScale = 0.65f,
                                    animationSpec = tween(110)
                                ))
                    },
                    label = "addressAction"
                ) { action ->
                    when (action) {
                        "clear" -> IconButton(onClick = onClear, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Clear, "Clear address", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                        "stop" -> IconButton(onClick = onStop, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Close, "Stop loading", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
                        }
                        else -> IconButton(onClick = onReload, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Refresh, "Reload page", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
                    modifier = Modifier.clickable(onClick = onTabs)
                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .semantics { contentDescription = "Tabs, $tabCount" }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AnimatedContent(
                            targetState = tabCount,
                            transitionSpec = {
                                (fadeIn(tween(140)) +
                                    scaleIn(
                                        initialScale = 0.55f,
                                        animationSpec = spring(dampingRatio = 0.5f, stiffness = 560f)
                                    )) togetherWith
                                    (fadeOut(tween(100)) + scaleOut(targetScale = 0.55f))
                            },
                            label = "tabCount"
                        ) { count ->
                            Text(
                                count.toString(),
                                Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                IconButton(onClick = onMenu, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.MoreVert, "Menu", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
                }
            }
        }

        // Reserve the progress slot even when idle so the page does not
        // jump when loading starts/stops.
        Box(modifier = Modifier.fillMaxWidth().height(6.dp)) {
            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 3.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedProgress.coerceIn(0.02f, 1f))
                            .height(3.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(ApexSemanticColors.privateAccent, ApexSemanticColors.privateAccent.copy(alpha = 0.35f))
                                )
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun BlockedBarChart(
    totalSeries: List<Int>,
    adSeries: List<Int>,
    trackersBlocked: Int,
    adsBlocked: Int
) {
    val isLightChart = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val trackerColor = if (isLightChart) {
        MaterialTheme.colorScheme.primary
    } else {
        ApexSemanticColors.privateAccent
    }
    val adColor = ApexSemanticColors.warning
    val baselineColor = if (isLightChart) Color.Black.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.18f)
    val legendColor = if (isLightChart) Color(0xFF17171C).copy(alpha = 0.82f) else Color.White.copy(alpha = 0.82f)
    val mutedColor = if (isLightChart) Color(0xFF17171C).copy(alpha = 0.62f) else Color.White.copy(alpha = 0.62f)
    val count = maxOf(totalSeries.size, adSeries.size, 24).coerceAtLeast(1)
    val totals = List(count) { index -> totalSeries.getOrElse(index) { 0 }.coerceAtLeast(0) }
    val ads = List(count) { index ->
        minOf(adSeries.getOrElse(index) { 0 }.coerceAtLeast(0), totals[index])
    }
    val maxValue = (totals.maxOrNull() ?: 0).coerceAtLeast(1)
    val hasData = totals.any { it > 0 }
    val grow = remember { Animatable(0f) }
    LaunchedEffect(totalSeries, adSeries) {
        grow.snapTo(0f)
        grow.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
    }

    Column {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(76.dp)
                .semantics {
                    contentDescription =
                        "Blocked requests chart: $trackersBlocked trackers blocked, $adsBlocked ads blocked"
                }
        ) {
            val slot = size.width / count.toFloat()
            val barWidth = (slot * 0.62f).coerceAtLeast(2.dp.toPx())
            drawRect(
                color = baselineColor,
                topLeft = Offset(0f, size.height - 1.dp.toPx()),
                size = Size(size.width, 1.dp.toPx())
            )
            val growth = grow.value
            totals.forEachIndexed { index, total ->
                if (total <= 0) return@forEachIndexed
                val x = index * slot + (slot - barWidth) / 2f
                val trackerHeight = size.height * growth * ((total - ads[index]).toFloat() / maxValue.toFloat())
                val adHeight = size.height * growth * (ads[index].toFloat() / maxValue.toFloat())
                var bottom = size.height
                if (trackerHeight > 0f) {
                    val top = bottom - trackerHeight
                    drawRect(
                        color = trackerColor,
                        topLeft = Offset(x, top),
                        size = Size(barWidth, trackerHeight)
                    )
                    bottom = top
                }
                if (adHeight > 0f) {
                    val top = bottom - adHeight
                    drawRect(
                        color = adColor,
                        topLeft = Offset(x, top),
                        size = Size(barWidth, adHeight)
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(trackerColor)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "Trackers · $trackersBlocked",
                color = legendColor,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.width(16.dp))
            Box(
                Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(adColor)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "Ads · $adsBlocked",
                color = legendColor,
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (!hasData) {
            Spacer(Modifier.height(6.dp))
            Text(
                "No requests blocked in the last 6 hours yet",
                color = mutedColor,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewTabPage(
    bookmarks: List<Bookmark>,
    history: List<HistoryEntry>,
    shieldsEnabled: Boolean,
    trackersBlocked: Int,
    adsBlocked: Int,
    blockedSeries: List<Int>,
    adSeries: List<Int>,
    tabCount: Int,
    isPrivate: Boolean,
    wallpaperVariant: Int,
    wallpaperBitmap: ImageBitmap?,
    wallpaperCredit: String?,
    favicons: FaviconStore?,
    openTabs: List<com.apex.browser.ui.BrowserTab>,
    searchSuggestionsEnabled: Boolean,
    torActive: Boolean = false,
    onSearch: (String) -> Unit,
    onOpenBookmark: (String) -> Unit,
    onOpenHistory: (String) -> Unit,
    onSwitchTab: ((Long) -> Unit)? = null,
    onShields: () -> Unit,
    onHistory: () -> Unit,
    onTabs: () -> Unit,
    onMenu: () -> Unit,
    onAddShortcut: () -> Unit,
    onRemoveBookmark: (Long) -> Unit,
    onRefreshHome: () -> Unit,
    onOpenInternal: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val pageBackground = MaterialTheme.colorScheme.background
    val isLightHome = pageBackground.luminance() > 0.5f
    val textColor = if (isLightHome) Color(0xFF17171C) else Color.White
    val secondaryText = if (isLightHome) {
        Color(0xFF4A4A57)
    } else {
        Color.White.copy(alpha = 0.74f)
    }
    val surfaceColor = if (isLightHome) Color(0xE6FFFFFF) else Color(0xD9111318)
    val fieldColor = if (isLightHome) Color(0xF2FFFFFF) else Color(0xE61B1E24)
    val accentOnPhoto = if (isLightHome) {
        MaterialTheme.colorScheme.primary
    } else {
        ApexSemanticColors.privateAccent
    }
    var query by remember { mutableStateOf("") }
    var refreshing by remember { mutableStateOf(false) }
    val refreshScope = rememberCoroutineScope()
    val destinations = if (isPrivate) emptyList<Bookmark>() else bookmarks.take(8)
    val recentHistory = if (isPrivate) emptyList<HistoryEntry>() else history.take(5)
    // iOS Safari-style "Frequently Visited": most-visited hosts from local
    // history (never for private tabs; history is already local-only).
    val frequentSites = remember(history, isPrivate) {
        if (isPrivate) {
            emptyList()
        } else {
            history.asSequence()
                .filter { it.url.startsWith("http", ignoreCase = true) }
                .mapNotNull { entry ->
                    val host = runCatching {
                        android.net.Uri.parse(entry.url).host
                    }.getOrNull()?.lowercase()?.removePrefix("www.")
                    if (host.isNullOrBlank()) null else host to entry.url
                }
                .groupBy({ it.first }, { it.second })
                .entries
                .sortedByDescending { it.value.size }
                .take(8)
                .map { (host, urls) -> host to urls.first() }
        }
    }
    // blockedSeries already counts every blocked request (ads included).
    val blockedCount = blockedSeries.sum()
    val homeSuggestions = remember(query, bookmarks, history, openTabs, searchSuggestionsEnabled, isPrivate) {
        if (isPrivate) {
            emptyList()
        } else {
            buildSuggestions(query, openTabs, bookmarks, history, searchSuggestionsEnabled)
        }
    }
    val wallpaperRes = listOf(
        R.drawable.wallpaper_earth,
        R.drawable.wallpaper_nebula,
        R.drawable.wallpaper_stars
    )[wallpaperVariant.mod(3)]

    val driftTransition = rememberInfiniteTransition(label = "wallpaperDrift")
    val drift by driftTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(24000, easing = FastOutSlowInEasing),
            RepeatMode.Reverse
        ),
        label = "drift"
    )

    Box(modifier = modifier.fillMaxSize().background(pageBackground)) {
        AnimatedContent(
            targetState = wallpaperVariant to (wallpaperBitmap != null),
            transitionSpec = { fadeIn(tween(550)) togetherWith fadeOut(tween(400)) },
            label = "wallpaper",
            modifier = Modifier.fillMaxSize()
        ) { target ->
            val kenBurns = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val scale = 1.04f + 0.05f * drift
                    scaleX = scale
                    scaleY = scale
                }
            if (wallpaperBitmap != null) {
                Image(
                    bitmap = wallpaperBitmap,
                    contentDescription = null,
                    modifier = kenBurns,
                    contentScale = ContentScale.Crop
                )
            } else {
                Image(
                    painter = painterResource(wallpaperRes),
                    contentDescription = null,
                    modifier = kenBurns,
                    contentScale = ContentScale.Crop
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        if (isLightHome) {
                            listOf(
                                Color(0x59FFFFFF),
                                Color(0xB3FFFFFF),
                                Color(0xE6FFFFFF)
                            )
                        } else {
                            listOf(
                                Color(0x99000000),
                                Color(0x66000000),
                                Color(0xD9000000)
                            )
                        }
                    )
                )
        )
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                if (!refreshing) {
                    refreshing = true
                    onRefreshHome()
                    refreshScope.launch {
                        delay(650)
                        refreshing = false
                    }
                }
            },
            modifier = Modifier.fillMaxSize().statusBarsPadding().padding(top = 8.dp)
        ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                top = 20.dp,
                bottom = 24.dp
            )
        ) {
            item {
                EnterAnimation(delayMs = 0) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = onShields,
                        shape = CircleShape,
                        color = if (shieldsEnabled) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Lock,
                                if (shieldsEnabled) "Privacy and security" else "Privacy and security. Protection is off",
                                tint = if (shieldsEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text("Apex", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = textColor)
                    if (isPrivate) {
                        Spacer(Modifier.width(10.dp))
                        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer) {
                            Text("Private", Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isLightHome) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.16f),
                        modifier = Modifier.clickable(onClick = onTabs)
                            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                            .semantics { contentDescription = "Tabs, $tabCount" }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AnimatedContent(
                                targetState = tabCount,
                                transitionSpec = {
                                    (fadeIn(tween(140)) +
                                        scaleIn(
                                            initialScale = 0.55f,
                                            animationSpec = spring(dampingRatio = 0.5f, stiffness = 560f)
                                        )) togetherWith
                                        (fadeOut(tween(100)) + scaleOut(targetScale = 0.55f))
                                },
                                label = "homeTabCount"
                            ) { count ->
                                Text(
                                    count.toString(),
                                    Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                    color = textColor,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    IconButton(onClick = onMenu, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.MoreVert, "Menu", tint = textColor, modifier = Modifier.size(22.dp))
                    }
                }
                }
            }

            item {
                EnterAnimation(delayMs = 70) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp).height(54.dp),
                    singleLine = true,
                    placeholder = { Text("Search or enter address", color = secondaryText) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = accentOnPhoto) },
                    trailingIcon = {
                        IconButton(onClick = { if (query.isNotBlank()) onSearch(query) }, enabled = query.isNotBlank()) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Search", tint = if (query.isNotBlank()) accentOnPhoto else secondaryText)
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (query.isNotBlank()) onSearch(query) }),
                    shape = RoundedCornerShape(27.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = fieldColor,
                        unfocusedContainerColor = fieldColor,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = textColor,
                        unfocusedTextColor = textColor
                    )
                )
                if (homeSuggestions.isNotEmpty()) {
                    AddressSuggestions(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(top = 8.dp),
                        suggestions = homeSuggestions,
                        favicons = favicons,
                        onSelect = { suggestion ->
                            when {
                                suggestion.kind == SuggestionKind.SEARCH -> onSearch(suggestion.url)
                                suggestion.kind == SuggestionKind.TAB &&
                                    suggestion.tabId != null && onSwitchTab != null ->
                                    onSwitchTab(suggestion.tabId)
                                else -> onOpenBookmark(suggestion.url)
                            }
                        }
                    )
                }
                Spacer(Modifier.height(32.dp))
                }
            }

            item {
                EnterAnimation(delayMs = 175) {
                    HomeShortcuts(
                        onOpenInternal = onOpenInternal,
                        containerColor = surfaceColor,
                        contentColor = textColor,
                        accentColor = accentOnPhoto
                    )
                }
            }

            item {
                EnterAnimation(delayMs = 140) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Favorites", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = textColor, modifier = Modifier.weight(1f))
                    TextButton(onClick = onAddShortcut) { Text("Add", color = accentOnPhoto) }
                }
                }
            }

            if (destinations.isEmpty()) {
                item {
                    EnterAnimation(delayMs = 210) {
                    Surface(
                        onClick = onAddShortcut,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = surfaceColor
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Star, null, tint = secondaryText)
                            Spacer(Modifier.width(12.dp))
                            Text("Bookmarks you save appear here as favorites", color = secondaryText, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    }
                }
            } else {
                itemsIndexed(destinations.chunked(2)) { rowIndex, rowBookmarks ->
                    EnterAnimation(
                        delayMs = 210 + rowIndex * 70,
                        modifier = Modifier.animateItem()
                    ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowBookmarks.forEach { bookmark ->
                            Surface(
                                onClick = { onOpenBookmark(bookmark.url) },
                                modifier = Modifier.weight(1f).height(72.dp),
                                shape = RoundedCornerShape(16.dp),
                                color = surfaceColor
                            ) {
                                Row(Modifier.fillMaxSize().padding(start = 10.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                    SiteIcon(
                                        url = bookmark.url,
                                        title = bookmark.title,
                                        favicons = favicons,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(bookmark.title.ifBlank { bookmark.url }, modifier = Modifier.weight(1f), color = textColor, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    IconButton(onClick = { onRemoveBookmark(bookmark.id) }, modifier = Modifier.size(44.dp)) {
                                        Icon(Icons.Default.Close, contentDescription = "Remove ${bookmark.title}", tint = secondaryText, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                        if (rowBookmarks.size == 1) Spacer(Modifier.weight(1f))
                    }
                    }
                }
            }

            if (frequentSites.isNotEmpty()) {
                item {
                    EnterAnimation(delayMs = 260) {
                        Column {
                            Text(
                                "Frequently visited",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = textColor,
                                modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 8.dp)
                            )
                            LazyRow(
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(frequentSites, key = { it.first }) { site ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .width(74.dp)
                                            .clickable { onOpenHistory(site.second) }
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = surfaceColor,
                                            modifier = Modifier.size(58.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                SiteIcon(
                                                    url = site.second,
                                                    title = site.first,
                                                    favicons = favicons,
                                                    modifier = Modifier.size(38.dp)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            site.first,
                                            color = textColor,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                EnterAnimation(delayMs = 300) {
                Surface(
                    onClick = onShields,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = surfaceColor
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Lock,
                                "Privacy and security",
                                tint = if (shieldsEnabled) accentOnPhoto else ApexSemanticColors.shieldsDown,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (shieldsEnabled) "Protection on" else "Protection off",
                                    color = textColor,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    "Blocked in the last 6 hours",
                                    color = secondaryText,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                if (torActive) {
                                    Text(
                                        "Tor routing active",
                                        color = accentOnPhoto,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            Text("$blockedCount blocked", color = secondaryText, style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(14.dp))
                        BlockedBarChart(
                            totalSeries = blockedSeries,
                            adSeries = adSeries,
                            trackersBlocked = trackersBlocked,
                            adsBlocked = adsBlocked
                        )
                    }
                }
                }
            }

            if (recentHistory.isNotEmpty()) {
                item {
                    EnterAnimation(delayMs = 380) {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Recent", style = MaterialTheme.typography.titleMedium, color = textColor, modifier = Modifier.weight(1f))
                        TextButton(onClick = onHistory) { Text("See all", color = accentOnPhoto) }
                    }
                    }
                }
                itemsIndexed(recentHistory) { entryIndex, entry ->
                    EnterAnimation(
                        delayMs = 450 + entryIndex * 60,
                        modifier = Modifier.animateItem()
                    ) {
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpenHistory(entry.url) }.padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SiteIcon(
                            url = entry.url,
                            title = entry.title,
                            favicons = favicons,
                            modifier = Modifier.size(38.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(entry.title.ifBlank { entry.url }, color = textColor, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(android.net.Uri.parse(entry.url).host.orEmpty(), color = secondaryText, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    }
                }
            }

            if (!wallpaperCredit.isNullOrBlank()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Spacer(Modifier.weight(1f))
                        Text(
                            "Photo by $wallpaperCredit · Pexels",
                            color = secondaryText,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
        }
    }
}

enum class SuggestionKind { SEARCH, TAB, BOOKMARK, HISTORY }

data class AddressSuggestion(
    val title: String,
    val url: String,
    val kind: SuggestionKind = SuggestionKind.HISTORY,
    val subtitle: String = "",
    val tabId: Long? = null
)

/**
 * Unified suggestions for the address bar and the home search field:
 * a search-the-web action first, then matches from open tabs, bookmarks
 * and history, de-duplicated by URL.
 */
fun buildSuggestions(
    queryRaw: String,
    openTabs: List<com.apex.browser.ui.BrowserTab>,
    bookmarks: List<Bookmark>,
    history: List<HistoryEntry>,
    enabled: Boolean
): List<AddressSuggestion> {
    val query = queryRaw.trim()
    if (!enabled || query.isEmpty()) return emptyList()
    val lower = query.lowercase()
    fun matches(title: String, url: String): Boolean =
        title.contains(lower, ignoreCase = true) || url.contains(lower, ignoreCase = true)

    val tabMatches = openTabs.asSequence()
        .filter { it.url.isNotBlank() && matches(it.title, it.url) }
        .take(3)
        .map { tab ->
            AddressSuggestion(
                title = tab.title.ifBlank { tab.url },
                url = tab.url,
                kind = SuggestionKind.TAB,
                tabId = tab.id
            )
        }
        .toList()
    val saved = (bookmarks.asSequence()
        .filter { matches(it.title, it.url) }
        .map { bookmark ->
            AddressSuggestion(
                title = bookmark.title.ifBlank { bookmark.url },
                url = bookmark.url,
                kind = SuggestionKind.BOOKMARK
            )
        } + history.asSequence()
        .filter { matches(it.title, it.url) }
        .map { entry ->
            AddressSuggestion(
                title = entry.title.ifBlank { entry.url },
                url = entry.url,
                kind = SuggestionKind.HISTORY
            )
        })
        .distinctBy { it.url }
        .take(5)
        .toList()
    val matchesAll = (tabMatches + saved).distinctBy { it.url }
    val results = mutableListOf<AddressSuggestion>()
    if (matchesAll.none { it.url.equals(query, ignoreCase = true) }) {
        results += AddressSuggestion(
            title = "Search \"$query\"",
            url = query,
            kind = SuggestionKind.SEARCH,
            subtitle = "Search"
        )
    }
    results += matchesAll
    return results.take(7)
}

@Composable
fun AddressSuggestions(
    suggestions: List<AddressSuggestion>,
    onSelect: (AddressSuggestion) -> Unit,
    modifier: Modifier = Modifier,
    favicons: FaviconStore? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth().heightIn(max = 380.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(vertical = 6.dp)
        ) {
            suggestions.take(7).forEach { suggestion ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(suggestion) }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (suggestion.kind == SuggestionKind.SEARCH) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Search,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    } else {
                        SiteIcon(
                            url = suggestion.url,
                            title = suggestion.title,
                            favicons = favicons,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(suggestion.title, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            suggestion.subtitle.ifBlank {
                                android.net.Uri.parse(suggestion.url).host.orEmpty()
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PanelScaffold(
    title: String,
    onClose: () -> Unit,
    actions: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .height(56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onSurface)
                }
                Text(
                    title,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f).padding(start = 4.dp)
                )
                actions?.invoke()
            }
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
                content = content
            )
        }
    }
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 64.dp), Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        letterSpacing = 1.2.sp,
        modifier = Modifier.padding(top = 22.dp, bottom = 10.dp)
    )
}

@Composable
fun SettingSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val titleColor = if (enabled) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = titleColor)
            if (subtitle != null) {
                Text(
                    subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun SettingClickRow(
    title: String,
    subtitle: String? = null,
    icon: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            icon()
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) {
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun ListItemRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
    url: String? = null,
    favicons: FaviconStore? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (url != null) {
            SiteIcon(
                url = url,
                title = title,
                favicons = favicons,
                modifier = Modifier.size(40.dp)
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onDelete != null) {
            androidx.compose.material3.IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun TabCard(
    title: String,
    url: String,
    isActive: Boolean,
    isPrivate: Boolean,
    isDiscarded: Boolean = false,
    torActive: Boolean = false,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    favicons: FaviconStore? = null
) {
    Surface(
        onClick = onSelect,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (url.isNotBlank()) {
                    SiteIcon(
                        url = url,
                        title = title,
                        favicons = favicons,
                        modifier = Modifier.size(32.dp),
                        isPrivate = isPrivate
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    title.ifBlank { "New Tab" },
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isPrivate) {
                    Icon(
                        Icons.Default.Lock, "Private",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                if (torActive) {
                    Text(
                        "Tor",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Default.Close,
                        "Close tab",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(Modifier.height(5.dp))
            Text(
                if (isDiscarded) "Sleeping · tap to wake" else url.ifBlank { "New tab page" },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
