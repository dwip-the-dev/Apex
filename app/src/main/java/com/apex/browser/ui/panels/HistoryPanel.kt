package com.apex.browser.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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

    PanelScaffold(title = "History", onClose = onClose) {
        OutlinedButton(
            onClick = { viewModel.clearHistory() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Clear history")
        }

        Spacer(Modifier.height(8.dp))

        if (history.isEmpty()) {
            EmptyState("No history")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(history, key = { it.id }) { entry ->
                    ListItemRow(
                        title = entry.title,
                        subtitle = entry.url,
                        onClick = {
                            onOpenUrl(entry.url)
                            onClose()
                        },
                        onDelete = { viewModel.removeHistory(entry.id) },
                        url = entry.url,
                        favicons = viewModel.favicons
                    )
                }
            }
        }
    }
}
