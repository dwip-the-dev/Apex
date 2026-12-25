package com.apex.browser.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apex.browser.ui.BrowserPanel
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.theme.ApexSemanticColors

private data class QuickAction(val label: String, val icon: ImageVector, val onClick: () -> Unit)
private data class RowAction(
    val label: String,
    val icon: ImageVector,
    val destructive: Boolean = false,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
// rememberModalBottomSheetState is deprecated in favor of
// rememberBottomSheetState(Hidden), but ModalBottomSheet in this BOM
// still expects the modal state holder's skip-partially-expanded
// behavior from here; migrate deliberately with the BOM, not blind.
@Suppress("DEPRECATION")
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
    var showSignDialog by remember { mutableStateOf(false) }
    var showClearDataConfirm by remember { mutableStateOf(false) }
    var signText by remember { mutableStateOf("") }
    // Accordion sections: exactly one open at a time (tap header to switch).
    var openSection by remember { mutableStateOf<String?>("tabs") }
    fun toggleSection(id: String) {
        openSection = if (openSection == id) null else id
    }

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

    // New tab / Private tab stay as quick tiles above (and in TabsSheet);
    // repeating them here made the Tabs section duplicate the tile row.
    val tabActions = mutableListOf(
        RowAction("Duplicate tab", Icons.Default.Add) {
            viewModel.activeTab?.let { viewModel.duplicateTab(it) }
            onDismiss()
        }
    ).apply {
        if (viewModel.closedTabs.isNotEmpty()) {
            add(
                RowAction("Reopen closed tab", Icons.Default.DateRange) {
                    viewModel.reopenClosedTab()
                    onDismiss()
                }
            )
        }
        add(
            RowAction("Close this tab", Icons.Default.Delete) {
                viewModel.activeTab?.let { viewModel.closeTab(it) }
                onDismiss()
            }
        )
    }

    val translated = viewModel.activeTab?.isTranslated == true
    val pageActions = listOf(
        RowAction(if (translated) "Show original" else "Translate page", Icons.Default.Search) {
            viewModel.toggleTranslatePage()
            onDismiss()
        },
        RowAction("Reader mode", Icons.Default.Info) {
            viewModel.openReader()
            onDismiss()
        },
        RowAction("Hide element", Icons.Default.Close) {
            viewModel.hideElement()
            onDismiss()
        },
        RowAction("Autofill", Icons.Default.Person) {
            viewModel.requestAutofill()
            onDismiss()
        },
        RowAction(
            if (viewModel.isJavaScriptBlockedForActiveTab()) "Allow JavaScript" else "Block JavaScript",
            Icons.Default.Lock
        ) {
            viewModel.toggleBlockJavaScript()
            onDismiss()
        },
        RowAction("Copy clean link", Icons.Default.Share) {
            viewModel.copyCleanLink(context)
            onDismiss()
        },
        RowAction("Find in page", Icons.Default.Search) {
            viewModel.showFindBar()
            onDismiss()
        },
        RowAction("Bookmark this page", Icons.Default.Star) {
            viewModel.bookmarkCurrent()
            onDismiss()
        },
        RowAction("Add to Reading List", Icons.Default.Info) {
            viewModel.addCurrentToReadingList()
            onDismiss()
        },
        RowAction("Save as PDF", Icons.Default.KeyboardArrowDown) {
            viewModel.savePageAsPdf(context)
            onDismiss()
        },
        RowAction("Sign PDF", Icons.Default.Build) {
            showSignDialog = true
        },
        RowAction("Edit PDF", Icons.Default.Build) {
            viewModel.openPdfEditorForUrl(viewModel.activeTab?.url.orEmpty())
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

    // Bookmarks / History / Downloads stay as quick tiles above; listing
    // them again here duplicated the tile row inside the Library section.
    val libraryActions = listOf(
        RowAction("Reading List", Icons.Default.DateRange) {
            onOpenPanel(BrowserPanel.READING_LIST)
        },
        RowAction("Extensions", Icons.Default.Build) {
            onOpenPanel(BrowserPanel.EXTENSIONS)
        },
        RowAction("Site permissions", Icons.Default.Lock) {
            onOpenPanel(BrowserPanel.SITE_PERMISSIONS)
        }
    )

    val browserActions = listOf(
        RowAction("Shields", Icons.Default.Lock) { onOpenPanel(BrowserPanel.SHIELDS) },
        RowAction("Search engines", Icons.Default.Search) {
            onOpenPanel(BrowserPanel.SEARCH_ENGINES)
        },
        RowAction("Settings", Icons.Default.Settings) { onOpenPanel(BrowserPanel.SETTINGS) },
        RowAction("Clear browsing data", Icons.Default.Delete, onClick = {
            // Keep the sheet open: onDismiss would unmount this composable
            // (and the confirmation dialog with it) before it can show.
            showClearDataConfirm = true
        }, destructive = true),
        RowAction("Exit Apex", Icons.Default.ExitToApp) {
            onDismiss()
            onExit()
        }
    )

    if (showClearDataConfirm) {
        AlertDialog(
            onDismissRequest = { showClearDataConfirm = false },
            title = { Text("Clear browsing data?") },
            text = {
                Text(
                    "This will permanently delete your browsing history, cookies, " +
                        "cache and site data, and reset your Shields statistics. " +
                        "This cannot be undone."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearBrowsingData()
                    showClearDataConfirm = false
                    onDismiss()
                }) { Text("Clear data") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDataConfirm = false }) { Text("Cancel") }
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            LazyColumn(modifier = Modifier.padding(bottom = 28.dp)) {
                item {
                    val activeTab = viewModel.activeTab
                    val protectionOn = settings.shieldsEnabled && settings.blockTrackers
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SiteIcon(
                            url = activeTab?.url.orEmpty(),
                            title = activeTab?.title.orEmpty(),
                            favicons = viewModel.favicons,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                activeTab?.title?.ifBlank { "New tab" } ?: "Apex",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                activeTab?.url?.ifBlank { "New tab" } ?: "New tab",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (protectionOn) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.errorContainer
                                    }
                                )
                                .clickable(role = Role.Button) { onOpenPanel(BrowserPanel.SHIELDS) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.foundation.layout.Box(
                                Modifier
                                    .size(8.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (protectionOn) {
                                            ApexSemanticColors.shieldsUp
                                        } else {
                                            ApexSemanticColors.shieldsDown
                                        }
                                    )
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (protectionOn) "Protected" else "Unprotected",
                                color = if (protectionOn) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }

                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                    ) {
                        repeat(2) { row ->
                            if (row > 0) Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
                            ) {
                                quick.drop(row * 3).take(3).forEach { action ->
                                    MenuTile(action, Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                item {
                    CollapsibleSectionTitle("Tabs", openSection == "tabs") { toggleSection("tabs") }
                    AnimatedVisibility(
                        visible = openSection == "tabs",
                        enter = expandVertically(animationSpec = tween(240)) + fadeIn(tween(200)),
                        exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(tween(140))
                    ) {
                        MenuGroup(tabActions)
                    }
                }
                item {
                    CollapsibleSectionTitle("Page", openSection == "page") { toggleSection("page") }
                    AnimatedVisibility(
                        visible = openSection == "page",
                        enter = expandVertically(animationSpec = tween(240)) + fadeIn(tween(200)),
                        exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(tween(140))
                    ) {
                        MenuGroup(pageActions)
                    }
                }
                item {
                    CollapsibleSectionTitle("Library", openSection == "library") { toggleSection("library") }
                    AnimatedVisibility(
                        visible = openSection == "library",
                        enter = expandVertically(animationSpec = tween(240)) + fadeIn(tween(200)),
                        exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(tween(140))
                    ) {
                        MenuGroup(libraryActions)
                    }
                }
                item {
                    CollapsibleSectionTitle("Preferences", openSection == "preferences") { toggleSection("preferences") }
                    AnimatedVisibility(
                        visible = openSection == "preferences",
                        enter = expandVertically(animationSpec = tween(240)) + fadeIn(tween(200)),
                        exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(tween(140))
                    ) {
                        MenuGroup(browserActions)
                    }
                }
                item {
                    CollapsibleSectionTitle("Quick controls", openSection == "quick") { toggleSection("quick") }
                    AnimatedVisibility(
                        visible = openSection == "quick",
                        enter = expandVertically(animationSpec = tween(240)) + fadeIn(tween(200)),
                        exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(tween(140))
                    ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(vertical = 8.dp, horizontal = 16.dp)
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

    if (showSignDialog) {
        AlertDialog(
            onDismissRequest = {
                signText = ""
                showSignDialog = false
            },
            title = { Text("Sign PDF") },
            text = {
                OutlinedTextField(
                    value = signText,
                    onValueChange = { signText = it },
                    singleLine = true,
                    label = { Text("Signature text") },
                    placeholder = { Text("Your name") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addPdfSignature(signText)
                        signText = ""
                        showSignDialog = false
                        onDismiss()
                    },
                    enabled = signText.isNotBlank()
                ) {
                    Text("Place signature")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    signText = ""
                    showSignDialog = false
                }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun CollapsibleSectionTitle(text: String, expanded: Boolean, onClick: () -> Unit) {
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, tween(220), label = "menuChevron")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
            modifier = Modifier.weight(1f)
        )
        Icon(
            Icons.Default.KeyboardArrowDown,
            contentDescription = if (expanded) "Collapse $text" else "Expand $text",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .graphicsLayer { rotationZ = rotation }
                .size(18.dp)
        )
    }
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
            .padding(vertical = 8.dp)
    ) {
        actions.forEachIndexed { index, action ->
            val tint = if (action.destructive) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurface
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = action.onClick)
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            if (action.destructive) {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        action.icon,
                        contentDescription = null,
                        tint = if (action.destructive) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Text(action.label, color = tint, fontSize = 15.sp)
            }
            if (index != actions.lastIndex) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 66.dp, end = 16.dp)
                        .height(0.5.dp)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                )
            }
        }
    }
}

@Composable
private fun MenuTile(action: QuickAction, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = action.onClick)
            .height(78.dp)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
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
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
