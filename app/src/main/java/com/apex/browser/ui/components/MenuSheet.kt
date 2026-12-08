package com.apex.browser.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apex.browser.ui.BrowserPanel
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.theme.ApexSemanticColors

private data class QuickAction(val label: String, val icon: ImageVector, val onClick: () -> Unit)
private data class RowAction(val label: String, val icon: ImageVector, val onClick: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuSheet(
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    onOpenPanel: (BrowserPanel) -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val settings by viewModel.settings.collectAsState()

    val quick = listOf(
        QuickAction("New tab", Icons.Default.Add) {
            viewModel.newTab()
            onDismiss()
        },
        QuickAction("Private tab", Icons.Default.Lock) {
            viewModel.newTab(isPrivate = true)
            onDismiss()
        },
        QuickAction("Bookmarks", Icons.Default.Star) { onOpenPanel(BrowserPanel.BOOKMARKS) },
        QuickAction("History", Icons.Default.DateRange) { onOpenPanel(BrowserPanel.HISTORY) },
        QuickAction("Downloads", Icons.Default.KeyboardArrowDown) {
            onOpenPanel(BrowserPanel.DOWNLOADS)
        },
        QuickAction("Share", Icons.Default.Share) {
            viewModel.sharePage(context)
            onDismiss()
        }
    )

    val tabActions = listOf(
        RowAction("New tab", Icons.Default.Add) {
            viewModel.newTab()
            onDismiss()
        },
        RowAction("New private tab", Icons.Default.Lock) {
            viewModel.newTab(isPrivate = true)
            onDismiss()
        },
        RowAction("Close this tab", Icons.Default.Delete) {
            viewModel.activeTab?.let { viewModel.closeTab(it) }
            onDismiss()
        }
    )

    val pageActions = listOf(
        RowAction("Find in page", Icons.Default.Search) {
            viewModel.showFindBar()
            onDismiss()
        },
        RowAction("Duplicate tab", Icons.Default.Add) {
            viewModel.activeTab?.let { viewModel.duplicateTab(it) }
            onDismiss()
        },
        RowAction("Add bookmark", Icons.Default.Star) {
            onOpenPanel(BrowserPanel.BOOKMARKS)
        },
        RowAction("Save as PDF", Icons.Default.KeyboardArrowDown) {
            viewModel.savePageAsPdf(context)
            onDismiss()
        },
        RowAction("Add to home screen", Icons.Default.Home) {
            viewModel.addToHomeScreen(context)
            onDismiss()
        },
        RowAction("Open in external app", Icons.Default.Send) {
            viewModel.openExternally(context)
            onDismiss()
        }
    )

    val browserActions = listOf(
        RowAction("Shields", Icons.Default.Lock) { onOpenPanel(BrowserPanel.SHIELDS) },
        RowAction("Search engines", Icons.Default.Search) {
            onOpenPanel(BrowserPanel.SEARCH_ENGINES)
        },
        RowAction("Extensions", Icons.Default.Build) {
            onOpenPanel(BrowserPanel.EXTENSIONS)
        },
        RowAction("Site permissions", Icons.Default.Lock) {
            onOpenPanel(BrowserPanel.SITE_PERMISSIONS)
        },
        RowAction("Settings", Icons.Default.Settings) { onOpenPanel(BrowserPanel.SETTINGS) },
        RowAction("Clear browsing data", Icons.Default.Delete) {
            viewModel.clearBrowsingData()
            onDismiss()
        },
        RowAction("Exit Apex", Icons.Default.ExitToApp) {
            onDismiss()
            onExit()
        }
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            LazyColumn(modifier = Modifier.padding(bottom = 28.dp)) {
                item {
                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                        Text(
                            "Apex",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            viewModel.activeTab?.url?.ifBlank { "New tab" } ?: "New tab",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }

                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                    ) {
                        repeat(2) { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)
                            ) {
                                quick.drop(row * 3).take(3).forEach { action ->
                                    MenuTile(action, Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                item {
                    MenuSectionTitle("Tabs")
                    MenuGroup(tabActions)
                }
                item {
                    MenuSectionTitle("Page")
                    MenuGroup(pageActions)
                }
                item {
                    MenuSectionTitle("Preferences")
                    MenuGroup(browserActions)
                }
                item {
                    MenuSectionTitle("Quick controls")
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(vertical = 6.dp, horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Lock,
                                null,
                                tint = if (settings.shieldsEnabled && settings.blockTrackers) {
                                    ApexSemanticColors.shieldsUp
                                } else {
                                    ApexSemanticColors.shieldsDown
                                }
                            )
                            Spacer(Modifier.width(14.dp))
                            Text("Shields", color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                            Switch(
                                checked = settings.shieldsEnabled,
                                onCheckedChange = { viewModel.setShieldsEnabled(it) }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Build, null, tint = ApexSemanticColors.privateAccent)
                            Spacer(Modifier.width(14.dp))
                            Text(
                                "Desktop site",
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = viewModel.activeTab?.desktopMode == true,
                                onCheckedChange = { viewModel.toggleDesktopMode() }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuSectionTitle(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 6.dp)
    )
}

@Composable
private fun MenuGroup(
    actions: List<RowAction>
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(vertical = 4.dp)
    ) {
        actions.forEach { action ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = action.onClick)
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    action.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(16.dp))
                Text(action.label, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun MenuTile(action: QuickAction, modifier: Modifier) {
    Column(
        modifier = modifier
            .clickable(onClick = action.onClick)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            action.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.height(7.dp))
        Text(
            action.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}
