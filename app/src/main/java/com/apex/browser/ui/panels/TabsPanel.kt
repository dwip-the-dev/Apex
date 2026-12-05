package com.apex.browser.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.EmptyState
import com.apex.browser.ui.components.PanelScaffold
import com.apex.browser.ui.components.TabCard

@Composable
fun TabsPanel(viewModel: MainViewModel, onClose: () -> Unit) {
    PanelScaffold(title = "Tabs", onClose = onClose) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = {
                    viewModel.newTab()
                    onClose()
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("New tab")
            }
            OutlinedButton(
                onClick = {
                    viewModel.newTab(isPrivate = true)
                    onClose()
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Private")
            }
        }

        Spacer(Modifier.height(12.dp))

        if (viewModel.tabs.isEmpty()) {
            EmptyState("No tabs open")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(viewModel.tabs, key = { it.id }) { tab ->
                    TabCard(
                        tab = tab,
                        isActive = tab == viewModel.activeTab,
                        onSelect = {
                            viewModel.selectTab(tab)
                            onClose()
                        },
                        onClose = { viewModel.closeTab(tab) }
                    )
                }
            }
        }
    }
}
