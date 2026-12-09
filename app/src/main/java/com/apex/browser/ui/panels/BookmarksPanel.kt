package com.apex.browser.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.apex.browser.data.Bookmark
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.EmptyState
import com.apex.browser.ui.components.ListItemRow
import com.apex.browser.ui.components.PanelScaffold

@Composable
fun BookmarksPanel(
    viewModel: MainViewModel,
    onClose: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val bookmarks by viewModel.bookmarks.collectAsState()
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var pendingRemove by remember { mutableStateOf<Bookmark?>(null) }
    val visibleBookmarks = remember(bookmarks, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            bookmarks
        } else {
            bookmarks.filter { bookmark ->
                bookmark.title.contains(q, ignoreCase = true) ||
                    bookmark.url.contains(q, ignoreCase = true) ||
                    bookmark.text.contains(q, ignoreCase = true)
            }
        }
    }
    val focusManager = LocalFocusManager.current

    fun submit() {
        if (viewModel.addBookmark(title, url)) {
            title = ""
            url = ""
            focusManager.clearFocus()
        }
    }

    PanelScaffold(title = "Bookmarks", onClose = onClose) {
        Text(
            "Add bookmark",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Website URL") },
            placeholder = { Text("https://example.com") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(
                onNext = { focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) }
            )
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Name") },
            placeholder = { Text("Optional") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() })
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { submit() },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            enabled = url.isNotBlank()
        ) {
            Text("Add bookmark")
        }

        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search bookmarks") },
            placeholder = { Text("Titles, URLs or page text") }
        )

        Spacer(Modifier.height(10.dp))

        if (bookmarks.isEmpty()) {
            EmptyState("No bookmarks yet. Add one above and it will appear here.")
        } else if (visibleBookmarks.isEmpty()) {
            EmptyState("No bookmarks match your search")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(visibleBookmarks, key = { it.id }) { bookmark ->
                    val host = runCatching { android.net.Uri.parse(bookmark.url).host.orEmpty() }
                        .getOrNull().orEmpty()
                    ListItemRow(
                        // Title fallback: title -> host -> url (never blank).
                        title = bookmark.title.ifBlank { host.ifBlank { bookmark.url } },
                        subtitle = bookmark.url,
                        onClick = {
                            onOpenUrl(bookmark.url)
                            onClose()
                        },
                        onDelete = { pendingRemove = bookmark },
                        url = bookmark.url,
                        favicons = viewModel.favicons
                    )
                }
            }
        }
    }

    pendingRemove?.let { bookmark ->
        val host = runCatching { android.net.Uri.parse(bookmark.url).host.orEmpty() }
            .getOrNull().orEmpty()
        val displayTitle = bookmark.title.ifBlank { host.ifBlank { bookmark.url } }
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text("Remove bookmark?") },
            text = { Text("“$displayTitle” will be removed from your bookmarks. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeBookmark(bookmark.id)
                    pendingRemove = null
                }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) { Text("Cancel") }
            }
        )
    }
}
