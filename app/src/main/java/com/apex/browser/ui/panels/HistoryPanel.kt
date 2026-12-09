package com.apex.browser.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import com.apex.browser.data.HistoryEntry
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.EmptyState
import com.apex.browser.ui.components.ListItemRow
import com.apex.browser.ui.components.PanelScaffold

@Composable
fun HistoryPanel(
    viewModel: MainViewModel,
    onClose: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val history by viewModel.history.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    var showClearConfirm by remember { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<HistoryEntry?>(null) }
    val visibleHistory = remember(history, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            history
        } else {
            history.filter { entry ->
                entry.title.contains(q, ignoreCase = true) ||
                    entry.url.contains(q, ignoreCase = true)
            }
        }
    }

    PanelScaffold(title = "History", onClose = onClose) {
        OutlinedButton(
            onClick = { showClearConfirm = true },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            enabled = history.isNotEmpty()
        ) {
            Text("Clear history")
        }

        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search history") },
            placeholder = { Text("Titles or URLs") }
        )

        Spacer(Modifier.height(10.dp))

        if (history.isEmpty()) {
            EmptyState("No history yet. Pages you visit will appear here.")
        } else if (visibleHistory.isEmpty()) {
            EmptyState("No history matches your search")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(visibleHistory, key = { it.id }) { entry ->
                    val host = runCatching { android.net.Uri.parse(entry.url).host.orEmpty() }
                        .getOrNull().orEmpty()
                    ListItemRow(
                        // Title fallback: title -> host -> url (never blank).
                        title = entry.title.ifBlank { host.ifBlank { entry.url } },
                        subtitle = entry.url,
                        onClick = {
                            onOpenUrl(entry.url)
                            onClose()
                        },
                        onDelete = { pendingRemove = entry },
                        url = entry.url,
                        favicons = viewModel.favicons
                    )
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear history?") },
            text = { Text("This will permanently delete your browsing history. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearHistory()
                    showClearConfirm = false
                }) { Text("Clear history") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            }
        )
    }

    pendingRemove?.let { entry ->
        val host = runCatching { android.net.Uri.parse(entry.url).host.orEmpty() }
            .getOrNull().orEmpty()
        val displayTitle = entry.title.ifBlank { host.ifBlank { entry.url } }
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text("Remove from history?") },
            text = { Text("“$displayTitle” will be removed from your history. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeHistory(entry.id)
                    pendingRemove = null
                }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) { Text("Cancel") }
            }
        )
    }
}
