package com.apex.browser.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
fun DownloadsPanel(viewModel: MainViewModel, onClose: () -> Unit) {
    val downloads by viewModel.downloadsList.collectAsState()

    PanelScaffold(title = "Downloads", onClose = onClose) {
        if (downloads.isEmpty()) {
            EmptyState("No downloads yet")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(downloads, key = { it.id }) { entry ->
                    ListItemRow(
                        title = entry.fileName,
                        subtitle = entry.url,
                        onClick = { viewModel.openDownload(entry) },
                        onDelete = { viewModel.removeDownload(entry) }
                    )
                }
            }
        }
    }
}
