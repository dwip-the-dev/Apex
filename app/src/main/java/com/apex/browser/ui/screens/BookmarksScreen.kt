package com.apex.browser.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apex.browser.data.local.BookmarkEntity
import com.apex.browser.data.local.BookmarkFolderEntity
import com.apex.browser.ui.theme.ApexTheme

@Composable
fun BookmarksScreen(
    onBack: () -> Unit,
    bookmarks: List<BookmarkEntity> = emptyList(),
    folders: List<BookmarkFolderEntity> = emptyList(),
    onBookmarkClick: (BookmarkEntity) -> Unit = {},
    onFolderClick: (BookmarkFolderEntity) -> Unit = {},
    onAddBookmark: () -> Unit = {},
    onAddFolder: () -> Unit = {},
    onEditBookmark: (BookmarkEntity) -> Unit = {},
    onDeleteBookmark: (BookmarkEntity) -> Unit = {}
) {
    val context = LocalContext.current
    var searchText by remember { mutableStateOf("") }
    var showSearch by remember { mutableStateOf(false) }
    var selectedFolderId by remember { mutableStateOf<Long?>(BookmarkFolderEntity.ROOT_FOLDER_ID) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.material3.IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                }
                if (showSearch) {
                    androidx.compose.material3.TextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        placeholder = { Text("Search bookmarks...") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                        trailingIcon = {
                            IconButton(onClick = { showSearch = false; searchText = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear")
                            }
                        }
                    )
                } else {
                    Text(text = "Bookmarks", style = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth())
                    IconButton(onClick = { showSearch = true }) {
                        Icon(Icons.Default.Search, contentDescription = "Search")
                    }
                    IconButton(onClick = onAddFolder) {
                        Icon(Icons.Default.Folder, contentDescription = "New folder")
                    }
                    IconButton(onClick = onAddBookmark) {
                        Icon(Icons.Default.Add, contentDescription = "New bookmark")
                    }
                }
            }

            // Folder tabs
            if (folders.isNotEmpty()) {
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 8.dp)
                ) {
                    androidx.compose.foundation.lazy.LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)
                    ) {
                        items(folders.filter { it.parentId == BookmarkFolderEntity.ROOT_FOLDER_ID }) { folder ->
                            item {
                                FolderTab(
                                    folder = folder,
                                    isSelected = selectedFolderId == folder.id,
                                    onClick = { selectedFolderId = folder.id }
                                )
                            }
                        }
                    }
                }
            }

            // Bookmarks list
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 100.dp)
            ) {
                val filteredBookmarks = bookmarks.filter { bm ->
                    (selectedFolderId == BookmarkFolderEntity.ROOT_FOLDER_ID && bm.folderId == null) ||
                    (bm.folderId == selectedFolderId)
                }.filter { bm ->
                    searchText.isBlank() ||
                    bm.title.lowercase().contains(searchText.lowercase()) ||
                    bm.url.lowercase().contains(searchText.lowercase())
                }

                if (filteredBookmarks.isEmpty() && folders.filter { it.parentId == selectedFolderId }.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.Bookmark, contentDescription = "", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(48.dp))
                                androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))
                                Text(text = if (searchText.isBlank()) "No bookmarks yet" else "No results found", style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                                if (searchText.isBlank()) {
                                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(8.dp))
                                    Text(text = "Tap + to add a bookmark", style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                                }
                            }
                        }
                    }
                }

                // Subfolders
                items(folders.filter { it.parentId == selectedFolderId }) { folder ->
                    item {
                        BookmarkFolderItem(
                            folder = folder,
                            onClick = { onFolderClick(folder) },
                            onLongClick = { /* Show context menu */ }
                        )
                    }
                }

                // Bookmarks
                items(filteredBookmarks) { bookmark ->
                    item {
                        BookmarkItem(
                            bookmark = bookmark,
                            onClick = { onBookmarkClick(bookmark) },
                            onEdit = { onEditBookmark(bookmark) },
                            onDelete = { onDeleteBookmark(bookmark) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FolderTab(
    folder: BookmarkFolderEntity,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    androidx.compose.material3.FilterChip(
        selected = isSelected,
        onClick = onClick,
        label = { Text(text = folder.name, maxLines = 1, overflow = androidx.compose.ui.text.TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Default.Folder, contentDescription = "", tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        modifier = Modifier.height(32.dp),
        colors = androidx.compose.material3.FilterChipDefaults.colors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            unselectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            unselectedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    )
}

@Composable
fun BookmarkFolderItem(
    folder: BookmarkFolderEntity,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(64.dp)
            .clickable(onClick = onClick)
            .combinedClickable(onLongClick = onLongClick),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(40.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            ) {
                Icon(Icons.Default.Folder, contentDescription = "", tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp))
            }
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = folder.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.TextOverflow.Ellipsis)
                Text(text = "${folder.id} items", style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
            }
            Icon(Icons.Default.ArrowForward, contentDescription = "", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun BookmarkItem(
    bookmark: BookmarkEntity,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(56.dp)
            .clickable(onClick = onClick),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(40.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainer, androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
            ) {
                // Favicon or domain initial
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = extractDomain(bookmark.url).firstOrNull()?.uppercase() ?: "?",
                        style = MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                        textAlign = androidx.compose.ui.text.TextAlign.Center
                    )
                }
            }
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = bookmark.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.TextOverflow.Ellipsis)
                Text(text = bookmark.url, style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant), maxLines = 1, overflow = androidx.compose.ui.text.TextOverflow.Ellipsis)
            }
            androidx.compose.material3.IconButton(onClick = onEdit) {
                Icon(Icons.Default.Edit, contentDescription = "Edit", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun extractDomain(url: String): String {
    return try {
        val uri = android.net.Uri.parse(url)
        uri.host ?: url
    } catch (e: Exception) {
        url
    }
}