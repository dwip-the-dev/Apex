package com.apex.browser.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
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
fun BookmarksPanel(
    viewModel: MainViewModel,
    onClose: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val bookmarks by viewModel.bookmarks.collectAsState()

    PanelScaffold(title = "Bookmarks", onClose = onClose) {
        Button(
            onClick = { viewModel.bookmarkCurrent() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Bookmark current page")
        }

        Spacer(Modifier.height(8.dp))

        if (bookmarks.isEmpty()) {
            EmptyState("No bookmarks yet")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(bookmarks, key = { it.id }) { bookmark ->
                    ListItemRow(
                        title = bookmark.title,
                        subtitle = bookmark.url,
                        onClick = {
                            onOpenUrl(bookmark.url)
                            onClose()
                        },
                        onDelete = { viewModel.removeBookmark(bookmark.id) }
                    )
                }
            }
        }
    }
}
