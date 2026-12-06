package com.apex.browser.ui.components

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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

    val rows = listOf(
        RowAction("Bookmark this page", Icons.Default.Star) {
            viewModel.bookmarkCurrent()
            onDismiss()
        },
        RowAction("Find in page", Icons.Default.Search) {
            viewModel.showFindBar()
            onDismiss()
        },
        RowAction(
            if (viewModel.activeTab?.desktopMode == true) "Request mobile site"
            else "Request desktop site",
            Icons.Default.Build
        ) {
            viewModel.toggleDesktopMode()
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
        },
        RowAction("Shields", Icons.Default.Lock) { onOpenPanel(BrowserPanel.SHIELDS) },
        RowAction("Settings", Icons.Default.Settings) { onOpenPanel(BrowserPanel.SETTINGS) },
        RowAction("Clear browsing data", Icons.Default.Delete) {
            viewModel.clearBrowsingData()
            onDismiss()
        },
        RowAction("Exit", Icons.Default.ExitToApp) {
            onDismiss()
            onExit()
        }
    )

    val backdrop = apexBackdrop()
    val sheetTint = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxWidth()
                .apexGlass(
                    backdrop,
                    RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    sheetTint
                )
        ) {
        LazyColumn(modifier = Modifier.padding(bottom = 28.dp)) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = viewModel.activeTab?.title?.ifBlank { "New Tab" } ?: "Apex",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    if (viewModel.activeTab?.isPrivate == true) {
                        Text(
                            "PRIVATE",
                            color = ApexSemanticColors.privateAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    quick.take(3).forEach { action ->
                        QuickTile(action = action, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    quick.drop(3).forEach { action ->
                        QuickTile(action = action, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            }

            items(rows.size) { index ->
                val action = rows[index]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = action.onClick)
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        action.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(18.dp))
                    Text(action.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        }
    }
}

@Composable
private fun QuickTile(action: QuickAction, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .clickable(onClick = action.onClick)
            .apexGlass(
                apexBackdrop(),
                RoundedCornerShape(18.dp),
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
            ),
        shape = RoundedCornerShape(18.dp),
        color = Color.Transparent
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                action.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(action.label, fontSize = 12.sp, maxLines = 1)
        }
    }
}
