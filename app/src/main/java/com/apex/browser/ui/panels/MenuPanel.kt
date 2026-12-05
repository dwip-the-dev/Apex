package com.apex.browser.ui.panels

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.apex.browser.ui.BrowserPanel
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.MenuRow
import com.apex.browser.ui.components.PanelScaffold

@Composable
fun MenuPanel(
    viewModel: MainViewModel,
    onClose: () -> Unit,
    onOpenPanel: (BrowserPanel) -> Unit
) {
    PanelScaffold(title = "Menu", onClose = onClose) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            MenuRow(
                label = "New tab",
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                onClick = {
                    viewModel.newTab()
                    onClose()
                }
            )
            MenuRow(
                label = "New private tab",
                icon = { Icon(Icons.Default.Lock, contentDescription = null) },
                onClick = {
                    viewModel.newTab(isPrivate = true)
                    onClose()
                }
            )
            HorizontalDivider()
            MenuRow(
                label = "Bookmarks",
                icon = { Icon(Icons.Default.Star, contentDescription = null) },
                onClick = { onOpenPanel(BrowserPanel.BOOKMARKS) }
            )
            MenuRow(
                label = "History",
                icon = { Icon(Icons.Default.DateRange, contentDescription = null) },
                onClick = { onOpenPanel(BrowserPanel.HISTORY) }
            )
            MenuRow(
                label = "Downloads",
                icon = { Icon(Icons.Default.KeyboardArrowDown, contentDescription = null) },
                onClick = { onOpenPanel(BrowserPanel.DOWNLOADS) }
            )
            HorizontalDivider()
            MenuRow(
                label = "Search engines",
                icon = { Icon(Icons.Default.Search, contentDescription = null) },
                onClick = { onOpenPanel(BrowserPanel.SEARCH_ENGINES) }
            )
            MenuRow(
                label = "Shields",
                icon = { Icon(Icons.Default.Lock, contentDescription = null) },
                onClick = { onOpenPanel(BrowserPanel.SHIELDS) }
            )
            MenuRow(
                label = "Settings",
                icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                onClick = { onOpenPanel(BrowserPanel.SETTINGS) }
            )
            HorizontalDivider()
            MenuRow(
                label = if (viewModel.activeTab?.desktopMode == true) {
                    "Request mobile site"
                } else {
                    "Request desktop site"
                },
                icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                onClick = {
                    viewModel.toggleDesktopMode()
                    onClose()
                }
            )
        }
    }
}
