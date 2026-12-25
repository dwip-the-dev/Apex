package com.apex.browser.ui.panels

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.apex.browser.data.SearchEngine
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.EmptyState
import com.apex.browser.ui.components.PanelScaffold

@Composable
fun SearchEnginesPanel(viewModel: MainViewModel, onClose: () -> Unit) {
    val engines by viewModel.searchEngines.collectAsState()
    val settings by viewModel.settings.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<SearchEngine?>(null) }

    PanelScaffold(title = "Search engines", onClose = onClose) {
        Button(
            onClick = { showAddDialog = true },
            modifier = Modifier.fillMaxWidth().height(48.dp)
        ) {
            Text("Add search engine")
        }

        Spacer(Modifier.height(12.dp))

        if (engines.isEmpty()) {
            EmptyState("No search engines yet. Add one above to search the web.")
        } else {
            Text(
                text = "Tap an engine to make it the default.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(engines, key = { it.id }) { engine ->
                    val isDefault = engine.id == settings.defaultSearchEngineId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.setDefaultSearchEngine(engine.id) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                engine.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = engine.searchUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isDefault) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = "Current default search engine",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "Default",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = { pendingRemove = engine },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Remove ${engine.name}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    pendingRemove?.let { engine ->
        val isDefault = engine.id == settings.defaultSearchEngineId
        val isLastEngine = engines.size <= 1
        val message = when {
            isLastEngine ->
                "“${engine.name}” is your only search engine. Removing it will leave " +
                    "no default search engine until you add another one."
            isDefault ->
                "“${engine.name}” is your current default. It will be removed and " +
                    "the next engine in the list will become the default."
            else ->
                "“${engine.name}” will be removed from your search engines."
        }
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text("Remove ${engine.name}?") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeSearchEngine(engine.id)
                    pendingRemove = null
                }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) { Text("Cancel") }
            }
        )
    }

    if (showAddDialog) {
        AddSearchEngineDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { name, url ->
                viewModel.addSearchEngine(name, url)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun AddSearchEngineDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    val trimmedUrl = url.trim()
    val urlValid = trimmedUrl.contains("%s") &&
        (trimmedUrl.startsWith("http://", ignoreCase = true) ||
            trimmedUrl.startsWith("https://", ignoreCase = true)) &&
        trimmedUrl.substringAfter("://").substringBefore('/').substringBefore('?').isNotBlank() &&
        trimmedUrl.none { it <= ' ' }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add search engine") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Search URL (use %s for the query)") },
                    singleLine = true,
                    isError = trimmedUrl.isNotEmpty() && !urlValid,
                    supportingText = {
                        if (trimmedUrl.isNotEmpty() && !urlValid) {
                            Text("Enter an http(s) URL that contains %s for the query")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && urlValid,
                onClick = { onAdd(name.trim(), trimmedUrl) }
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
