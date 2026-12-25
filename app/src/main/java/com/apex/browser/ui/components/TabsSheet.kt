package com.apex.browser.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.apex.browser.ui.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
// See MenuSheet: modal sheet state deprecation handled deliberately.
@Suppress("DEPRECATION")
@Composable
fun TabsSheet(viewModel: MainViewModel, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tabQuery by remember { mutableStateOf("") }
    // Computed on every composition (no remember): a tab's title/url
    // changes after the page loads and must re-filter an active search.
    val visibleTabs = run {
        val q = tabQuery.trim().lowercase()
        if (q.isEmpty()) {
            viewModel.tabs.toList()
        } else {
            viewModel.tabs.filter { tab ->
                tab.title.contains(q, ignoreCase = true) ||
                    tab.url.contains(q, ignoreCase = true)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Tabs",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = {
                    viewModel.closeAllTabs()
                    onDismiss()
                }) {
                    Text("Close all")
                }
            }
            // Secondary actions live on their own scrollable row so they
            // can never squeeze the title off-screen on narrow displays.
            if (viewModel.closedTabs.isNotEmpty() || viewModel.tabs.size > 1 ||
                viewModel.tabs.any { it.isPrivate }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.End
                ) {
                    if (viewModel.closedTabs.isNotEmpty()) {
                        TextButton(onClick = {
                            viewModel.reopenClosedTab()
                            onDismiss()
                        }) {
                            Text("Reopen closed")
                        }
                    }
                    if (viewModel.tabs.size > 1) {
                        TextButton(onClick = {
                            viewModel.closeDuplicateTabs()
                        }) {
                            Text("Close duplicates")
                        }
                    }
                    if (viewModel.tabs.any { it.isPrivate }) {
                        TextButton(onClick = {
                            viewModel.closePrivateTabs()
                        }) {
                            Text("Close private")
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = tabQuery,
                onValueChange = { tabQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Search tabs") },
                placeholder = { Text("Titles or URLs") }
            )

            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        viewModel.newTab()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text("New tab", modifier = Modifier.padding(start = 6.dp))
                }
                OutlinedButton(
                    onClick = {
                        viewModel.newTab(isPrivate = true)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null)
                    Text("Private", modifier = Modifier.padding(start = 6.dp))
                }
            }

            Spacer(Modifier.height(16.dp))

            if (visibleTabs.isEmpty()) {
                Text(
                    "No tabs match your search",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(visibleTabs, key = { it.id }) { tab ->
                    TabCard(
                        title = tab.title,
                        url = tab.url,
                        isActive = tab == viewModel.activeTab,
                        isPrivate = tab.isPrivate,
                        isDiscarded = tab.discarded,
                        torActive = viewModel.tor.routingApplied(),
                        onSelect = {
                            viewModel.selectTab(tab)
                            onDismiss()
                        },
                        onClose = { viewModel.closeTab(tab) },
                        favicons = viewModel.favicons
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}
