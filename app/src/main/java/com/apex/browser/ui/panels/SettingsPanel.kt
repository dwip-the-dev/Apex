package com.apex.browser.ui.panels

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apex.browser.BuildConfig
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.PanelScaffold
import com.apex.browser.ui.components.SectionTitle
import com.apex.browser.ui.theme.ApexSemanticColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsPanel(
    viewModel: MainViewModel,
    onClose: () -> Unit,
    onOpenSearchEngines: () -> Unit,
    onOpenShields: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenPermissions: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val engines by viewModel.searchEngines.collectAsState()
    var homepage by remember(settings.homepage) { mutableStateOf(settings.homepage) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var showClearDataConfirm by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Default-browser role (Android 10+): lets Apex open http(s) links.
    val roleManager = remember {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            context.getSystemService(android.app.role.RoleManager::class.java)
        } else {
            null
        }
    }
    val canBeDefaultBrowser = roleManager != null &&
        roleManager.isRoleAvailable(android.app.role.RoleManager.ROLE_BROWSER)
    var isDefaultBrowser by remember {
        mutableStateOf(
            canBeDefaultBrowser &&
                roleManager?.isRoleHeld(android.app.role.RoleManager.ROLE_BROWSER) == true
        )
    }
    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        isDefaultBrowser = canBeDefaultBrowser &&
            roleManager?.isRoleHeld(android.app.role.RoleManager.ROLE_BROWSER) == true
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val data = viewModel.exportBackup()
                if (data == null) {
                    viewModel.toast("Couldn't build the backup file")
                    return@launch
                }
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(data.toByteArray(Charsets.UTF_8))
                        } ?: error("no output stream")
                    }.isSuccess
                }
                viewModel.toast(if (ok) "Backup saved" else "Couldn't save the backup file")
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = withContext(Dispatchers.IO) { readTextCapped(context, uri) }
                if (raw == null) {
                    viewModel.toast("Couldn't read that file")
                } else {
                    viewModel.importBackup(raw)
                }
            }
        }
    }
    PanelScaffold(title = "Settings", onClose = onClose) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) })
        ) {
            SectionTitle("Appearance")
            SettingsCard {
                Text("Theme", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("System" to 0, "Light" to 1, "Dark" to 2, "OLED" to 3).forEach { (label, value) ->
                        val selected = settings.themeMode == value
                        Surface(
                            onClick = { viewModel.setThemeMode(value) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .semantics(mergeDescendants = true) {
                                    contentDescription =
                                        "$label theme, ${if (selected) "selected" else "not selected"}"
                                },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Check slot on the left, balanced by an
                                // equal trailing spacer, so the label is
                                // always centered in the pill (selected or
                                // not) instead of sitting right of center.
                                Box(Modifier.size(15.dp), contentAlignment = Alignment.Center) {
                                    if (selected) {
                                        Icon(
                                            Icons.Default.Check,
                                            "Selected",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    label,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(20.dp))
                            }
                        }
                    }
                }
            }

            SectionTitle("Homepage")
            SettingsCard {
                OutlinedTextField(
                    value = homepage,
                    onValueChange = { homepage = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Homepage URL") },
                    placeholder = { Text("apex://newtab") },
                    supportingText = { Text("Blank uses the new-tab page") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = { viewModel.setHomepage(homepage.trim().ifBlank { "apex://newtab" }) }
                    )
                )
                Spacer(Modifier.height(10.dp))
                FullWidthButton("Save homepage") {
                    viewModel.setHomepage(homepage.trim().ifBlank { "apex://newtab" })
                }
            }

            SectionTitle("Search")
            SettingsCard {
                SettingLinkRow(
                    icon = Icons.Default.Search,
                    title = "Default search engine",
                    subtitle = engines.firstOrNull { it.id == settings.defaultSearchEngineId }?.name
                        ?: "Not set"
                ) { onOpenSearchEngines() }
                SettingToggleRow(
                    title = "Search suggestions",
                    subtitle = "Show search, open-tab, bookmark and history suggestions",
                    checked = settings.searchSuggestions,
                    onCheckedChange = { viewModel.setSearchSuggestions(it) }
                )
            }

            SectionTitle("Privacy & security")
            SettingsCard {
                SettingLinkRow(
                    icon = Icons.Default.Lock,
                    title = "Shields dashboard",
                    subtitle = "Trackers, ads, cookies and HTTPS"
                ) { onOpenShields() }
                SettingLinkRow(
                    icon = Icons.Default.Lock,
                    title = "Site permissions",
                    subtitle = "Camera, microphone, location and more"
                ) { onOpenPermissions() }
                SettingLinkRow(
                    icon = Icons.Default.Build,
                    title = "Extensions",
                    subtitle = "Built-in Shield and installed add-ons"
                ) { onOpenExtensions() }
                SettingToggleRow("Shields", "Master privacy switch", settings.shieldsEnabled) {
                    viewModel.setShieldsEnabled(it)
                }
                // Mirror ShieldsPanel/engine gating: tracker blocking only
                // applies when Shields is on, and fingerprinting protection
                // only when both are on. Ungated toggles here looked
                // effective while the engine ignored them.
                SettingToggleRow(
                    "Block trackers",
                    "Enhanced Tracking Protection",
                    settings.blockTrackers,
                    enabled = settings.shieldsEnabled
                ) {
                    viewModel.setBlockTrackers(it)
                }
                SettingToggleRow("Block third-party cookies", null, settings.blockCookies) {
                    viewModel.setBlockCookies(it)
                }
                SettingToggleRow(
                    "Fingerprinting protection",
                    null,
                    settings.blockFingerprinting,
                    enabled = settings.shieldsEnabled && settings.blockTrackers
                ) {
                    viewModel.setBlockFingerprinting(it)
                }
                SettingToggleRow(
                    "Load web fonts",
                    "Turning off reduces third-party font requests and data use",
                    settings.webFontsEnabled
                ) {
                    viewModel.setWebFontsEnabled(it)
                }
                SettingToggleRow("HTTPS-only mode", "Upgrade pages to HTTPS", settings.httpsOnly) {
                    viewModel.setHttpsOnly(it)
                }
                SettingToggleRow(
                    "Encrypted DNS (DoH)",
                    if (settings.torEnabled) {
                        "Cloudflare secure DNS; Tor is on, so DNS stays inside Tor instead"
                    } else {
                        "Cloudflare secure DNS; applies after restarting Apex"
                    },
                    settings.dohEnabled
                ) {
                    viewModel.setDohEnabled(it)
                }
                SettingToggleRow(
                    "Force dark mode for sites",
                    "Darken pages that have no dark theme; applies after restarting Apex",
                    settings.forceDarkSites
                ) {
                    viewModel.setForceDarkSites(it)
                }
            }

            TorSettingsCard(viewModel, onClose)

            SectionTitle("Engine")
            SettingsCard {
                InfoRow("Rendering", "WebRender + GPU compositing")
                InfoRow("Video", "Hardware decoding preferred")
                InfoRow("Engine", "GeckoView (bundled)")
            }

            SectionTitle("Data")
            SettingsCard {
                OutlinedButton(
                    onClick = { showClearHistoryConfirm = true },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("Clear browsing history") }
                Spacer(Modifier.height(14.dp))
                OutlinedButton(
                    onClick = { showClearDataConfirm = true },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("Clear cookies, cache and site data") }
                Spacer(Modifier.height(14.dp))
                OutlinedButton(
                    onClick = { exportLauncher.launch("apex-backup.json") },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("Back up bookmarks, history, reading list & search engines") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("Restore from backup file") }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Backups are plain JSON files you choose the location for — they never leave " +
                        "your device, and cookies, passwords and private tabs are never included.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }

            if (canBeDefaultBrowser) {
                SectionTitle("Default browser")
                SettingsCard {
                    Text(
                        if (isDefaultBrowser) {
                            "Apex is your default browser"
                        } else {
                            "Make Apex open web links by default"
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            val intent = roleManager?.createRequestRoleIntent(
                                android.app.role.RoleManager.ROLE_BROWSER
                            )
                            if (intent != null) roleLauncher.launch(intent)
                        },
                        enabled = !isDefaultBrowser,
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text(if (isDefaultBrowser) "Default browser" else "Set as default browser")
                    }
                }
            }

            SectionTitle("About")
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Settings, null, tint = ApexSemanticColors.privateAccent)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Apex ${BuildConfig.VERSION_NAME}",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 15.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "A private, fast browser built with GeckoView. No analytics, no telemetry, no accounts.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "MIT License",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }

    if (showClearHistoryConfirm) {
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirm = false },
            title = { Text("Clear browsing history?") },
            text = { Text("This will permanently delete your browsing history. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearHistory()
                    showClearHistoryConfirm = false
                }) { Text("Clear history") }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryConfirm = false }) { Text("Cancel") }
            }
        )
    }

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
                }) { Text("Clear data") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDataConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

/** Reads a user-picked backup file, refusing anything over 8 MiB. */
private fun readTextCapped(context: android.content.Context, uri: android.net.Uri): String? {
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val limit = 8 * 1024 * 1024
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > limit) return null
                out.write(buffer, 0, read)
            }
            out.toString("UTF-8")
        }
    }.getOrNull()
}

@Composable
internal fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val titleColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        // Whole row toggles (the Switch itself still consumes its own taps),
        // with a full-width target of at least ~48dp including row padding.
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = titleColor, fontSize = 14.sp)
            if (subtitle != null) {
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingLinkRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            null,
            tint = ApexSemanticColors.privateAccent,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
        }
        Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 22.sp)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Spacer(Modifier.weight(1f))
        Text(value, color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp)
    }
}

@Composable
private fun FullWidthButton(text: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().height(46.dp)) {
        Text(text, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
    }
}
