package com.apex.browser.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apex.browser.ui.BrowserPanel
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.glass.apexBackdrop
import com.apex.browser.ui.glass.apexGlass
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
    val backdrop = apexBackdrop()
    val settings by viewModel.settings.collectAsState()
    val glassCard = MaterialTheme.colorScheme.surface.copy(alpha = 0.42f)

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
        RowAction("Bookmark this page", Icons.Default.Star) {
            viewModel.bookmarkCurrent()
            onDismiss()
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
        containerColor = Color.Transparent,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .apexGlass(
                    backdrop,
                    RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                )
        ) {
            LazyColumn(modifier = Modifier.padding(bottom = 28.dp)) {
                item {
                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                        Text(
                            "APEX",
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 5.sp
                        )
                        Text(
                            viewModel.activeTab?.url?.ifBlank { "New tab" } ?: "New tab",
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }

                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .apexGlass(backdrop, RoundedCornerShape(24.dp), glassCard)
                            .padding(16.dp)
                    ) {
                        repeat(2) { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                quick.drop(row * 3).take(3).forEach { action ->
                                    MenuTile(action, backdrop, Modifier.weight(1f))
                                }
                            }
                            if (row == 0) Spacer(Modifier.height(10.dp))
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }

                item {
                    MenuSectionTitle("TABS")
                    MenuGroup(tabActions, backdrop, glassCard)
                }
                item {
                    MenuSectionTitle("PAGE")
                    MenuGroup(pageActions, backdrop, glassCard)
                }
                item {
                    MenuSectionTitle("PREFERENCES")
                    MenuGroup(browserActions, backdrop, glassCard)
                }
                item {
                    MenuSectionTitle("QUICK CONTROLS")
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .apexGlass(backdrop, RoundedCornerShape(22.dp), glassCard)
                            .padding(vertical = 6.dp, horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Lock, null, tint = ApexSemanticColors.shieldsUp)
                            Spacer(Modifier.width(14.dp))
                            Text("Shields", color = Color.White, modifier = Modifier.weight(1f))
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
                                color = Color.White,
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
        color = ApexSemanticColors.privateAccent,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 2.sp,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
    )
}

@Composable
private fun MenuGroup(
    actions: List<RowAction>,
    backdrop: com.kyant.backdrop.Backdrop,
    tint: Color
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .apexGlass(backdrop, RoundedCornerShape(22.dp), tint)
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
                    tint = Color.White.copy(alpha = 0.75f),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(16.dp))
                Text(action.label, color = Color.White, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun MenuTile(action: QuickAction, backdrop: com.kyant.backdrop.Backdrop, modifier: Modifier) {
    Column(
        modifier = modifier
            .clickable(onClick = action.onClick)
            .apexGlass(backdrop, RoundedCornerShape(18.dp), Color(0x2AFFFFFF))
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                action.icon,
                contentDescription = null,
                tint = ApexSemanticColors.privateAccent,
                modifier = Modifier.size(23.dp)
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(
            action.label,
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}
