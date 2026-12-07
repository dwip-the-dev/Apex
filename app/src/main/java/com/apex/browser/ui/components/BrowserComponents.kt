package com.apex.browser.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apex.browser.R
import com.apex.browser.data.Bookmark
import com.apex.browser.data.HistoryEntry
import com.apex.browser.ui.glass.GlassIconButton
import com.apex.browser.ui.glass.apexBackdrop
import com.apex.browser.ui.glass.apexGlass
import com.apex.browser.ui.theme.ApexSemanticColors

@Composable
private fun glassTint(): Color = Color(0x2EFFFFFF)
@Composable
private fun cardTint(): Color = Color(0x1FFFFFF)

@Composable
fun ApexWallpaper(modifier: Modifier = Modifier, variant: Int = 0) {
    // Only plain content belongs here: this is the layer the glass samples.
    val transition = rememberInfiniteTransition(label = "wallpaper")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(26000), RepeatMode.Reverse),
        label = "drift"
    )
    val images = listOf(
        R.drawable.wallpaper_earth,
        R.drawable.wallpaper_nebula,
        R.drawable.wallpaper_stars
    )
    val painter = painterResource(images[variant % images.size])

    Box(modifier = modifier.fillMaxSize()) {
        Image(
            painter = painter,
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val scale = 1.06f + 0.05f * drift
                    scaleX = scale
                    scaleY = scale
                    translationX = -12f * drift
                    translationY = 8f * drift
                },
            contentScale = ContentScale.Crop
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xAA05050A),
                            Color(0x6605050A),
                            Color(0xDD05050A)
                        )
                    )
                )
        )
    }
}

@Composable
fun AddressBar(
    text: String,
    onTextChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    isLoading: Boolean,
    isSecure: Boolean,
    progress: Int,
    canGoBack: Boolean,
    canGoForward: Boolean,
    tabCount: Int,
    isPrivate: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onReload: () -> Unit,
    onStop: () -> Unit,
    onShieldsClick: () -> Unit,
    onTabs: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backdrop = apexBackdrop()

    Column(modifier = modifier.padding(horizontal = 10.dp, vertical = 5.dp)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .apexGlass(backdrop, RoundedCornerShape(24.dp), Color(0xF2F4F6FA)),
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFFF4F6FA)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, enabled = canGoBack, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Default.ArrowBack,
                        "Back",
                        tint = if (canGoBack) Color(0xFF202124) else Color(0xFF202124).copy(alpha = 0.35f),
                        modifier = Modifier.size(21.dp)
                    )
                }
                IconButton(onClick = onForward, enabled = canGoForward, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Default.ArrowForward,
                        "Forward",
                        tint = if (canGoForward) Color(0xFF202124) else Color(0xFF202124).copy(alpha = 0.35f),
                        modifier = Modifier.size(19.dp)
                    )
                }
                TextField(
                    value = text,
                    onValueChange = onTextChange,
                    modifier = Modifier.weight(1f).height(48.dp),
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = if (isSecure) Icons.Default.Lock else Icons.Default.Search,
                            contentDescription = if (isSecure) "Secure connection" else "Search or address",
                            tint = if (isSecure) Color(0xFF188038) else Color(0xFF5F6368),
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    placeholder = {
                        Text(
                            "Search or enter address",
                            color = Color(0xFF5F6368),
                            fontSize = 13.sp
                        )
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onSubmit(text) }),
                    colors = TextFieldDefaults.colors(
                        focusedTextColor = Color(0xFF202124),
                        unfocusedTextColor = Color(0xFF202124),
                        focusedContainerColor = Color(0xFFE8EAED),
                        unfocusedContainerColor = Color(0xFFE8EAED),
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    )
                )
                IconButton(onClick = onHome, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Home, "Home", tint = Color(0xFF3C4043), modifier = Modifier.size(19.dp))
                }
                if (text.isNotEmpty()) {
                    IconButton(onClick = { onTextChange("") }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Clear, "Clear", tint = Color(0xFF5F6368), modifier = Modifier.size(16.dp))
                    }
                }
                IconButton(onClick = if (isLoading) onStop else onReload, modifier = Modifier.size(36.dp)) {
                    Icon(
                        if (isLoading) Icons.Default.Close else Icons.Default.Refresh,
                        contentDescription = if (isLoading) "Stop" else "Reload",
                        tint = Color(0xFF3C4043),
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = onShieldsClick, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Default.Lock,
                        "Shields",
                        tint = ApexSemanticColors.shieldsUp,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Transparent,
                    modifier = Modifier.clickable(onClick = onTabs).padding(horizontal = 2.dp)
                ) {
                    Text(
                        tabCount.toString(),
                        Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        color = Color(0xFF202124),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                IconButton(onClick = onMenu, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.MoreVert, "Menu", tint = Color(0xFF3C4043), modifier = Modifier.size(20.dp))
                }
            }
        }

        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.12f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceIn(2, 100) / 100f)
                        .height(3.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(ApexSemanticColors.privateAccent, Color(0xFF60A5FA))
                            )
                        )
                )
            }
        }
    }
}

@Composable
fun BrowserToolbar(
    tabCount: Int,
    isPrivate: Boolean,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onTabs: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backdrop = apexBackdrop()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .apexGlass(backdrop, RoundedCornerShape(32.dp), glassTint()),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassIconButton(backdrop, onBack, Modifier.size(46.dp), tint = Color.Transparent) {
                Icon(
                    Icons.Default.ArrowBack, "Back",
                    tint = if (canGoBack) Color.White else Color.White.copy(alpha = 0.35f)
                )
            }
            GlassIconButton(backdrop, onForward, Modifier.size(46.dp), tint = Color.Transparent) {
                Icon(
                    Icons.Default.ArrowForward, "Forward",
                    tint = if (canGoForward) Color.White else Color.White.copy(alpha = 0.35f)
                )
            }
            GlassIconButton(backdrop, onHome, Modifier.size(46.dp), tint = Color.Transparent) {
                Icon(Icons.Default.Home, "Home", tint = ApexSemanticColors.privateAccent)
            }
            GlassIconButton(backdrop, onTabs, Modifier.size(52.dp), tint = Color.Transparent) {
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (isPrivate) ApexSemanticColors.privateAccent
                    else ApexSemanticColors.privateAccent.copy(alpha = 0.22f)
                ) {
                    Text(
                        tabCount.toString(),
                        Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                }
            }
            GlassIconButton(backdrop, onMenu, Modifier.size(46.dp), tint = Color.Transparent) {
                Icon(Icons.Default.MoreVert, "Menu", tint = Color.White)
            }
        }
    }
}

@Composable
fun NewTabPage(
    bookmarks: List<Bookmark>,
    history: List<HistoryEntry>,
    shieldsEnabled: Boolean,
    blockedCount: Int,
    blockedSeries: List<Int>,
    tabCount: Int,
    isPrivate: Boolean,
    onSearch: (String) -> Unit,
    onOpenBookmark: (String) -> Unit,
    onOpenHistory: (String) -> Unit,
    onShields: () -> Unit,
    onHistory: () -> Unit,
    onTabs: () -> Unit,
    onMenu: () -> Unit,
    onAddShortcut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backdrop = apexBackdrop()

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(
                    backdrop,
                    onShields,
                    Modifier.size(44.dp),
                    tint = glassTint(),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Icon(
                        Icons.Default.Lock,
                        contentDescription = if (shieldsEnabled) "Shields on" else "Shields off",
                        tint = if (shieldsEnabled) Color(0xFF4ADE80) else Color(0xFFCF6679),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                GlassIconButton(backdrop, onTabs, Modifier.size(44.dp),
                    tint = glassTint(), shape = RoundedCornerShape(20.dp)) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ApexSemanticColors.privateAccent.copy(alpha = 0.25f)
                    ) {
                        Text(
                            tabCount.toString(),
                            Modifier.padding(horizontal = 7.dp, vertical = 1.dp),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                GlassIconButton(backdrop, onMenu, Modifier.size(44.dp),
                    tint = glassTint(), shape = RoundedCornerShape(20.dp)) {
                    Icon(Icons.Default.MoreVert, "Menu", tint = Color.White)
                }
            }
        }

        item {
            Spacer(Modifier.height(46.dp))
            Text(
                "APEX",
                fontSize = 38.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 12.sp,
                color = Color.White
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "PRIVATE BY DESIGN. FAST BY DEFAULT.",
                fontSize = 11.sp,
                letterSpacing = 2.sp,
                color = Color.White.copy(alpha = 0.55f)
            )
            Spacer(Modifier.height(34.dp))
        }

        item {
            var query by remember { mutableStateOf("") }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .height(58.dp)
                    .apexGlass(backdrop, RoundedCornerShape(30.dp), glassTint())
                    .clickable { if (query.isNotBlank()) onSearch(query) },
                shape = RoundedCornerShape(30.dp),
                color = Color.Transparent
            ) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = {
                        Text(
                            "Search or enter address...",
                            color = Color.White.copy(alpha = 0.55f)
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Default.Search,
                            null,
                            tint = Color.White.copy(alpha = 0.7f)
                        )
                    },
                    trailingIcon = {
                        Icon(
                            Icons.Default.ArrowForward,
                            contentDescription = "Go",
                            tint = Color.White.copy(alpha = 0.7f)
                        )
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(
                        onGo = { if (query.isNotBlank()) onSearch(query) }
                    ),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )
            }
            Spacer(Modifier.height(22.dp))
        }

        item {
            val shortcuts = listOf(
                BrandShortcut("YouTube", "https://youtube.com", R.drawable.ic_brand_youtube),
                BrandShortcut("GitHub", "https://github.com", R.drawable.ic_brand_github),
                BrandShortcut("Discord", "https://discord.com", R.drawable.ic_brand_discord),
                BrandShortcut("X", "https://x.com", R.drawable.ic_brand_x)
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .apexGlass(backdrop, RoundedCornerShape(24.dp), cardTint()),
                shape = RoundedCornerShape(24.dp),
                color = Color.Transparent
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    shortcuts.forEach { shortcut ->
                        ShortcutTile(shortcut.name, shortcut.iconRes, Color(0x33FFFFFF)) {
                            onOpenBookmark(shortcut.url)
                        }
                    }
                    ShortcutTile("Add", null, ApexSemanticColors.privateAccent, onAddShortcut)
                }
            }
            Spacer(Modifier.height(18.dp))
        }

        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .apexGlass(backdrop, RoundedCornerShape(24.dp), cardTint()),
                shape = RoundedCornerShape(24.dp),
                color = Color.Transparent
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ApexSemanticColors.privateAccent.copy(alpha = 0.2f),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Lock,
                                    null,
                                    tint = ApexSemanticColors.privateAccent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Enhanced Protection",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            )
                            Text(
                                "Trackers & Ads Blocked",
                                color = Color.White.copy(alpha = 0.5f),
                                fontSize = 12.sp
                            )
                        }
                        Text(
                            blockedCount.toString(),
                            color = ApexSemanticColors.privateAccent,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Sparkline(blockedSeries, color = ApexSemanticColors.privateAccent)
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onShields)
                            .padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Lock,
                            null,
                            tint = Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Privacy Dashboard",
                            color = ApexSemanticColors.privateAccent,
                            fontSize = 13.sp
                        )
                        Spacer(Modifier.weight(1f))
                        Icon(
                            Icons.Default.ArrowForward,
                            null,
                            tint = Color.White.copy(alpha = 0.5f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Refresh,
                    null,
                    tint = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "RECENTLY VISITED",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 12.sp,
                    letterSpacing = 1.sp
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "See All →",
                    color = ApexSemanticColors.privateAccent,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable(onClick = onHistory)
                )
            }
            Spacer(Modifier.height(10.dp))
        }

        item {
            val recent = history.take(3).map { it.title to it.url }
                .ifEmpty { bookmarks.take(3).map { it.title to it.url } }
            if (recent.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(recent) { (title, url) ->
                        Surface(
                            modifier = Modifier
                                .size(width = 150.dp, height = 92.dp)
                                .apexGlass(backdrop, RoundedCornerShape(18.dp), cardTint())
                                .clickable { onOpenHistory(url) },
                            shape = RoundedCornerShape(18.dp),
                            color = Color.Transparent
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                ApexSemanticColors.privateAccent.copy(alpha = 0.25f),
                                                Color(0x3305050A)
                                            )
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    title.take(14).ifBlank { "Site" },
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }

        }
    }
}

private data class BrandShortcut(val name: String, val url: String, val iconRes: Int)

@Composable
private fun ShortcutTile(name: String, iconRes: Int?, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            modifier = Modifier
                .size(48.dp)
                .clickable(onClick = onClick),
            shape = RoundedCornerShape(15.dp),
            color = color.copy(alpha = 0.9f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (iconRes != null) {
                    Image(
                        painter = painterResource(iconRes),
                        contentDescription = name,
                        modifier = Modifier.size(26.dp)
                    )
                } else {
                    Text("+", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(name, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
    }
}

@Composable
private fun Sparkline(values: List<Int>, color: Color) {
    val maxValue = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    val points = values.map { it.toFloat() / maxValue }.ifEmpty { listOf(0f) }
    Canvas(modifier = Modifier.fillMaxWidth().height(46.dp)) {
        val path = Path()
        val step = size.width / (points.size - 1)
        points.forEachIndexed { index, value ->
            val x = step * index
            val y = size.height - value * size.height * 0.85f
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

data class AddressSuggestion(val title: String, val url: String, val isSearch: Boolean)

@Composable
fun AddressSuggestions(
    suggestions: List<AddressSuggestion>,
    onSelect: (AddressSuggestion) -> Unit
) {
    val backdrop = apexBackdrop()
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .apexGlass(backdrop, RoundedCornerShape(22.dp), glassTint()),
        shape = RoundedCornerShape(22.dp),
        color = Color.Transparent
    ) {
        Column(modifier = Modifier.padding(vertical = 6.dp)) {
            suggestions.forEach { suggestion ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(suggestion) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (suggestion.isSearch) Icons.Default.Search else Icons.Default.Star,
                        null,
                        tint = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(suggestion.title, color = Color.White, maxLines = 1)
                        if (!suggestion.isSearch) {
                            Text(
                                suggestion.url,
                                color = Color.White.copy(alpha = 0.5f),
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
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
    val backdrop = apexBackdrop()
    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xE608080D)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp)
                    .height(56.dp)
                    .apexGlass(backdrop, RoundedCornerShape(28.dp), glassTint()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(backdrop, onClose, Modifier.size(44.dp), tint = Color.Transparent) {
                    Icon(Icons.Default.ArrowBack, "Back", tint = Color.White)
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier.weight(1f).padding(start = 8.dp)
                )
                actions?.invoke()
            }
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
                content = content
            )
        }
    }
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 64.dp), Alignment.Center) {
        Text(text, color = Color.White.copy(alpha = 0.6f))
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = ApexSemanticColors.privateAccent,
        letterSpacing = 2.sp,
        modifier = Modifier.padding(top = 22.dp, bottom = 10.dp)
    )
}

@Composable
fun SettingSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White)
            if (subtitle != null) {
                Text(
                    subtitle,
                    color = Color.White.copy(alpha = 0.5f),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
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
            Text(title, color = Color.White)
            if (subtitle != null) {
                Text(subtitle, color = Color.White.copy(alpha = 0.5f),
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
    onDelete: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                color = Color.White.copy(alpha = 0.5f),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onDelete != null) {
            androidx.compose.material3.IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, "Delete", tint = Color.White)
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
    onSelect: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backdrop = apexBackdrop()
    Card(
        modifier = modifier
            .fillMaxWidth()
            .apexGlass(
                backdrop,
                RoundedCornerShape(22.dp),
                if (isActive) ApexSemanticColors.privateAccent.copy(alpha = 0.28f) else glassTint()
            )
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title.ifBlank { "New Tab" },
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isPrivate) {
                    Icon(
                        Icons.Default.Lock, "Private",
                        tint = ApexSemanticColors.privateAccent,
                        modifier = Modifier.size(15.dp)
                    )
                }
                GlassIconButton(backdrop, onClose, Modifier.size(30.dp), tint = Color.Transparent) {
                    Icon(
                        Icons.Default.Close,
                        "Close tab",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(Modifier.height(5.dp))
            Text(
                url.ifBlank { "New tab page" },
                color = Color.White.copy(alpha = 0.55f),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
