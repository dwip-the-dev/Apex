package com.apex.browser.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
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
import com.apex.browser.data.ReadingItem
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.EmptyState
import com.apex.browser.ui.components.ListItemRow
import com.apex.browser.ui.components.PanelScaffold

/** Safari-style Reading List: pages saved for later, stored on-device. */
@Composable
fun ReadingListPanel(
    viewModel: MainViewModel,
    onClose: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val readingList by viewModel.readingList.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    var showClearConfirm by remember { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<ReadingItem?>(null) }
    val visibleItems = remember(readingList, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            readingList
        } else {
            readingList.filter { item ->
                item.title.contains(q, ignoreCase = true) ||
                    item.url.contains(q, ignoreCase = true) ||
                    item.text.contains(q, ignoreCase = true)
            }
        }
    }

    PanelScaffold(title = "Reading List", onClose = onClose) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(
                "${readingList.size} saved for later",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = { showClearConfirm = true },
                enabled = readingList.isNotEmpty()
            ) {
                Text("Clear all")
            }
        }

        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search reading list") },
            placeholder = { Text("Titles, URLs or page text") }
        )

        Spacer(Modifier.height(10.dp))

        if (readingList.isEmpty()) {
            EmptyState("Nothing saved yet. Use the menu → Add to Reading List on any page.")
        } else if (visibleItems.isEmpty()) {
            EmptyState("No reading list items match your search")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(visibleItems, key = { it.id }) { item ->
                    val host = runCatching { android.net.Uri.parse(item.url).host.orEmpty() }
                        .getOrNull().orEmpty()
                    ListItemRow(
                        title = item.title.ifBlank { host.ifBlank { item.url } },
                        subtitle = item.url,
                        onClick = {
                            onOpenUrl(item.url)
                            onClose()
                        },
                        onDelete = { pendingRemove = item },
                        url = item.url,
                        favicons = viewModel.favicons
                    )
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear reading list?") },
            text = { Text("This removes every saved item from your Reading List. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearReadingList()
                    showClearConfirm = false
                }) { Text("Clear all") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            }
        )
    }

    pendingRemove?.let { item ->
        val host = runCatching { android.net.Uri.parse(item.url).host.orEmpty() }
            .getOrNull().orEmpty()
        val displayTitle = item.title.ifBlank { host.ifBlank { item.url } }
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text("Remove from reading list?") },
            text = { Text("“$displayTitle” will be removed. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeReadingItem(item.id)
                    pendingRemove = null
                }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) { Text("Cancel") }
            }
        )
    }
}
