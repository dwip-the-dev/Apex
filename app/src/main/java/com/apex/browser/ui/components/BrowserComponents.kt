package com.apex.browser.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filed.Stop
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import com.apex.browser.R
import com.apex.browser.ui.theme.ApexSemanticColors
import com.apex.browser.ui.theme.ApexTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

// Address/Search Bar Component
@Composable
fun AddressBar(
    modifier: Modifier = Modifier,
    text: String,
    onTextChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onVoiceSearch: () -> Unit = {},
    onSecurityClick: () -> Unit = {},
    isLoading: Boolean = false,
    canGoBack: Boolean = false,
    canGoForward: Boolean = false,
    onBack: () -> Unit = {},
    onForward: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onStop: () -> Unit = {},
    showHome: Boolean = true,
    onHome: () -> Unit = {},
    readOnly: Boolean = false,
    placeholder: String = "Search or enter address"
) {
    val isFocused = remember { mutableStateOf(false) }
    val animatedElevation = animateFloatAsState(
        targetValue = if (isFocused.value) 4f else 0f,
        animationSpec = tween(150)
    )

    val textStyle = MaterialTheme.typography.bodyLarge.copy(
        fontWeight = FontWeight.Normal
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(horizontal = 12.dp)
            .background(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(24.dp)
            )
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(24.dp)
            )
            .animateContentSize()
            .clip(RoundedCornerShape(24.dp))
            .shadow(animatedElevation.value.dp)
    ) {
        // Navigation buttons
        if (canGoBack) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (canGoForward) {
            IconButton(
                onClick = onForward,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(Icons.Default.ArrowForward, contentDescription = "Forward", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Home button
        if (showHome) {
            IconButton(
                onClick = onHome,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(Icons.Default.Home, contentDescription = "Home", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Address field
        androidx.compose.material3.TextField(
            value = text,
            onValueChange = onTextChange,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 8.dp),
            readOnly = readOnly,
            singleLine = true,
            textStyle = textStyle,
            placeholder = { Text(text = placeholder, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
            leadingIcon = {
                if (isLoading) {
                    androidx.compose.material3.ProgressIndicator(
                        modifier = Modifier.size(20.dp).padding(end = 8.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Icon(Icons.Default.Search, contentDescription = "Search", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            trailingIcon = {
                if (isLoading) {
                    IconButton(onClick = onStop, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.Stop, contentDescription = "Stop", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    Row(modifier = Modifier.size(40.dp)) {
                        IconButton(onClick = onVoiceSearch, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Default.Mic, contentDescription = "Voice search", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = onSecurityClick, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Default.Security, contentDescription = "Site security", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            colors = androidx.compose.material3.TextFieldDefaults.textFieldColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                cursorColor = MaterialTheme.colorScheme.primary,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                errorIndicatorColor = Color.Transparent
            ),
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            keyboardOptions = androidx.compose.ui.text.input.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Url,
                imeAction = androidx.compose.ui.text.input.ImeAction.Go
            ),
            keyboardActions = androidx.compose.ui.text.input.KeyboardActions(
                onDone = { onSubmit(text) }
            )
        )

        // Bookmark button
        IconButton(
            onClick = { /* Toggle bookmark */ },
            modifier = Modifier.size(40.dp)
        ) {
            Icon(Icons.Default.BookmarkBorder, contentDescription = "Bookmark", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // Menu button
        IconButton(
            onClick = { /* Show menu */ },
            modifier = Modifier.size(40.dp)
        ) {
            Icon(Icons.Default.Menu, contentDescription = "Menu", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// Shields/Privacy indicator
@Composable
fun ShieldsIndicator(
    modifier: Modifier = Modifier,
    shieldsUp: Boolean,
    blockedCount: Int = 0,
    onClick: () -> Unit
) {
    val (color, icon, description) = if (shieldsUp) {
        ApexSemanticColors.shieldsUp to Icons.Default.Security to "Shields Up - $blockedCount blocked"
    } else {
        ApexSemanticColors.shieldsDown to Icons.Default.Security to "Shields Down"
    }

    Box(
        modifier = modifier
            .fillMaxHeight()
            .padding(horizontal = 8.dp)
            .clickable(onClick = onClick)
            .background(color.copy(alpha = 0.15f), RoundedCornerShape(20.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = color,
                modifier = Modifier.size(20.dp)
            )
            if (blockedCount > 0) {
                Text(
                    text = blockedCount.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(color = color),
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }
    }
}

// Toolbar (bottom or top)
@Composable
fun BrowserToolbar(
    modifier: Modifier = Modifier,
    position: ToolbarPosition = ToolbarPosition.BOTTOM,
    onNewTab: () -> Unit,
    onTabs: () -> Unit,
    onMenu: () -> Unit,
    tabCount: Int = 0,
    showPrivateIndicator: Boolean = false
) {
    val backgroundColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(backgroundColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // New tab button
            IconButton(onClick = onNewTab) {
                Icon(Icons.Default.Add, contentDescription = "New tab", tint = MaterialTheme.colorScheme.onSurface)
            }

            // Tab count / tabs button
            IconButton(onClick = onTabs) {
                Box(modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Tab, contentDescription = "Tabs ($tabCount)", tint = MaterialTheme.colorScheme.onSurface)
                    if (tabCount > 0) {
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(16.dp)
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                                .padding(horizontal = 4.dp)
                        ) {
                            Text(
                                text = if (tabCount > 99) "99+" else tabCount.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onPrimary),
                                textAlign = androidx.compose.ui.text.TextAlign.Center,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }

            // Private indicator
            if (showPrivateIndicator) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .background(ApexSemanticColors.privateAccent.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Private browsing",
                            tint = ApexSemanticColors.privateAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Private",
                            style = MaterialTheme.typography.labelSmall.copy(color = ApexSemanticColors.privateAccent)
                        )
                    }
                }
            }

            // Menu button
            IconButton(onClick = onMenu) {
                Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

enum class ToolbarPosition {
    TOP, BOTTOM
}

// Tab preview for tab switcher
@Composable
fun TabPreview(
    modifier: Modifier = Modifier,
    title: String?,
    url: String?,
    thumbnail: androidx.compose.ui.graphics.Bitmap? = null,
    isPrivate: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onClose: () -> Unit
) {
    val backgroundColor = if (isPrivate) {
        ApexSemanticColors.privateSurface
    } else {
        MaterialTheme.colorScheme.surface
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .background(backgroundColor)
            .clip(RoundedCornerShape(12.dp))
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
        ) {
            // Thumbnail or placeholder
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(8.dp))
            ) {
                thumbnail?.let { bitmap ->
                    androidx.compose.foundation.Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(8.dp))
                    )
                }
            }

            // Title and URL
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title ?: "New Tab",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.TextOverflow.Ellipsis
                )
                Text(
                    text = url ?: "",
                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.TextOverflow.Ellipsis
                )
            }

            // Close button
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                contentAlignment = Alignment.End
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close tab", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Private badge
            if (isPrivate) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    contentAlignment = Alignment.Start
                ) {
                    Box(
                        modifier = Modifier
                            .background(ApexSemanticColors.privateAccent.copy(alpha = 0.2f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "",
                                tint = ApexSemanticColors.privateAccent,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Private",
                                style = MaterialTheme.typography.labelSmall.copy(color = ApexSemanticColors.privateAccent)
                            )
                        }
                    }
                }
            }
        }
    }
}

// New Tab Page
@Composable
fun NewTabPage(
    modifier: Modifier = Modifier,
    onSearch: (String) -> Unit,
    onVoiceSearch: () -> Unit,
    recentSites: List<RecentSite> = emptyList(),
    bookmarks: List<BookmarkItem> = emptyList()
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Logo/Brand
        Box(
            modifier = Modifier.size(64.dp)
            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
        ) {
            Icon(
                imageVector = Icons.Default.Security,
                contentDescription = "Apex",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            )
        }

        Text(
            text = "Apex",
            style = MaterialTheme.typography.displaySmall.copy(color = MaterialTheme.colorScheme.onBackground)
        )
        Text(
            text = "Private by design. Fast by default.",
            style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
        )

        // Search box
        androidx.compose.material3.TextField(
            value = "",
            onValueChange = onSearch,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(min = 300.dp)
                .height(56.dp),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge,
            placeholder = { Text(text = "Search or enter address", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) },
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = "Search", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp))
            },
            trailingIcon = {
                IconButton(onClick = onVoiceSearch) {
                    Icon(Icons.Default.Mic, contentDescription = "Voice search", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 16.dp))
                }
            },
            colors = androidx.compose.material3.TextFieldDefaults.textFieldColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                cursorColor = MaterialTheme.colorScheme.primary,
                focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
                disabledIndicatorColor = Color.Transparent,
                errorIndicatorColor = Color.Transparent
            ),
            keyboardOptions = androidx.compose.ui.text.input.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Url,
                imeAction = androidx.compose.ui.text.input.ImeAction.Go
            ),
            keyboardActions = androidx.compose.ui.text.input.KeyboardActions(onDone = { onSearch("") })
        )

        // Quick actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            QuickActionButton(
                icon = Icons.Default.Home,
                label = "Home",
                onClick = { onSearch("") }
            )
            QuickActionButton(
                icon = Icons.Default.BookmarkBorder,
                label = "Bookmarks",
                onClick = { /* Navigate to bookmarks */ }
            )
            QuickActionButton(
                icon = Icons.Default.History,
                label = "History",
                onClick = { /* Navigate to history */ }
            )
            QuickActionButton(
                icon = Icons.Default.Download,
                label = "Downloads",
                onClick = { /* Navigate to downloads */ }
            )
        }

        // Recent sites
        if (recentSites.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
            ) {
                Row {
                    Text(text = "Recent sites", style = MaterialTheme.typography.titleMedium)
                }
                androidx.compose.foundation.lazy.LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp)
                ) {
                    recentSites.forEach { site ->
                        item {
                            RecentSiteCard(site = site, onClick = { onSearch(site.url) })
                        }
                    }
                }
            }
        }

        // Bookmarks
        if (bookmarks.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
            ) {
                Row {
                    Text(text = "Bookmarks", style = MaterialTheme.typography.titleMedium)
                }
                androidx.compose.foundation.lazy.LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp)
                ) {
                    bookmarks.forEach { bookmark ->
                        item {
                            BookmarkCard(bookmark = bookmark, onClick = { onSearch(bookmark.url) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QuickActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    androidx.compose.material3.Card(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .height(80.dp)
            .clickable(onClick = onClick),
        elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(8.dp))
            Text(text = label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun RecentSiteCard(site: RecentSite, onClick: () -> Unit) {
    androidx.compose.material3.Card(
        modifier = Modifier
            .width(120.dp)
            .height(120.dp)
            .clickable(onClick = onClick),
        elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.size(40.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp))
            ) {
                // Favicon or domain initial
                Text(
                    text = site.domain.first().uppercase(),
                    style = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onPrimaryContainer),
                    textAlign = androidx.compose.ui.text.TextAlign.Center,
                    modifier = Modifier.fillMaxSize().wrapContentSize(Alignment.Center)
                )
            }
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = site.title,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.TextAlign.Center
            )
            Text(
                text = site.domain,
                style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                maxLines = 1,
                overflow = androidx.compose.ui.text.TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.TextAlign.Center
            )
        }
    }
}

@Composable
fun BookmarkCard(bookmark: BookmarkItem, onClick: () -> Unit) {
    androidx.compose.material3.Card(
        modifier = Modifier
            .width(120.dp)
            .height(120.dp)
            .clickable(onClick = onClick),
        elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.BookmarkBorder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = bookmark.title,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.TextAlign.Center
            )
        }
    }
}

// Data classes for UI
data class RecentSite(
    val title: String,
    val url: String,
    val domain: String,
    val faviconUrl: String? = null,
    val lastVisited: Long = System.currentTimeMillis()
)

data class BookmarkItem(
    val id: Long,
    val title: String,
    val url: String,
    val folderId: Long? = null
)