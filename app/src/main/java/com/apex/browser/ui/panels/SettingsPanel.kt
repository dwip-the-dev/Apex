package com.apex.browser.ui.panels

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apex.browser.BuildConfig
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.PanelScaffold
import com.apex.browser.ui.components.SectionTitle
import com.apex.browser.ui.theme.ApexSemanticColors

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
    val context = LocalContext.current
    var torHost by remember(settings.torSocksHost) { mutableStateOf(settings.torSocksHost) }
    var torPort by remember(settings.torSocksPort) { mutableStateOf(settings.torSocksPort.toString()) }

    LaunchedEffect(Unit) { viewModel.refreshTorInfo(context) }

    PanelScaffold(title = "Settings", onClose = onClose) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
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
                            modifier = Modifier.weight(1f).height(44.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (selected) {
                                    Icon(
                                        Icons.Default.Check,
                                        null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                }
                                Text(
                                    label,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.sp
                                )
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
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = { viewModel.setHomepage(homepage.trim().ifBlank { "apex://newtab" }) }
                    )
                )
                Spacer(Modifier.height(10.dp))
                GradientButton("Save homepage") {
                    viewModel.setHomepage(homepage.trim().ifBlank { "apex://newtab" })
                }
            }

            SectionTitle("Search")
            SettingsCard {
                SettingLinkRow(
                    icon = Icons.Default.Search,
                    title = "Default search engine",
                    subtitle = engines.firstOrNull { it.id == settings.defaultSearchEngineId }?.name
                        ?: "DuckDuckGo"
                ) { onOpenSearchEngines() }
                SettingToggleRow(
                    title = "Search suggestions",
                    subtitle = "Show bookmarks and history matches",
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
                SettingToggleRow("Shields", "Master privacy switch", settings.shieldsEnabled) {
                    viewModel.setShieldsEnabled(it)
                }
                SettingToggleRow("Block trackers", "Enhanced Tracking Protection", settings.blockTrackers) {
                    viewModel.setBlockTrackers(it)
                }
                SettingToggleRow("Block third-party cookies", null, settings.blockCookies) {
                    viewModel.setBlockCookies(it)
                }
                SettingToggleRow("Fingerprinting protection", null, settings.blockFingerprinting) {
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
                    "Cloudflare secure DNS; applies after restarting Apex",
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

            SectionTitle("Network engine")
            SettingsCard {
                Text("Connection", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("Direct" to false, "Tor" to true).forEach { (label, tor) ->
                        val selected = settings.torEnabled == tor
                        Surface(
                            onClick = { viewModel.setTorEnabled(tor, context) },
                            modifier = Modifier.weight(1f).height(44.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (selected) {
                                    Icon(
                                        Icons.Default.Check,
                                        null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                }
                                Text(
                                    label,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    when {
                        viewModel.torRestartPending() ->
                            "Restart required to apply the network engine change."
                        settings.torEnabled && viewModel.torRoutingApplied() ->
                            "Tor routing active via ${settings.torSocksHost}:${settings.torSocksPort}. Keep Orbot connected."
                        settings.torEnabled ->
                            "Tor selected — routing starts after Apex restarts."
                        else ->
                            "Direct connection. No proxy."
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )

                if (settings.torEnabled) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Tor proxy (SOCKS5)",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = torHost,
                            onValueChange = { torHost = it },
                            modifier = Modifier.weight(1.6f),
                            singleLine = true,
                            label = { Text("SOCKS host") },
                            placeholder = { Text("127.0.0.1") }
                        )
                        OutlinedTextField(
                            value = torPort,
                            onValueChange = { torPort = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text("Port") },
                            placeholder = { Text("9050") },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { viewModel.setTorSocks(torHost, torPort) }
                            )
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { viewModel.setTorSocks(torHost, torPort) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Save Tor proxy") }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        if (viewModel.torOrbotInstalled) "Orbot: installed" else "Orbot: not installed",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                    viewModel.torStatusMessage?.let { message ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            message,
                            color = if (viewModel.torConfirmed) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            fontSize = 12.sp
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.startOrbot(context) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Start Orbot") }
                        OutlinedButton(
                            onClick = { viewModel.openOrbot(context) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Open Orbot") }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { viewModel.testTorConnection() },
                        enabled = !viewModel.torTesting,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (viewModel.torTesting) "Testing Tor connection…" else "Test Tor connection")
                    }
                    if (viewModel.torRestartPending()) {
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { viewModel.restartApp(context) },
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) { Text("Restart Apex to apply Tor") }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "How it works: Apex routes page traffic through Orbot's SOCKS " +
                            "proxy with DNS resolved by Tor, so .onion sites open and " +
                            "lookups never leak. If Orbot stops, pages fail to load " +
                            "instead of falling back to your real IP (fail-closed).\n\n" +
                            "Bridges: if Tor is blocked on your network, open Orbot → " +
                            "Settings → Bridges and enable obfs4 or Snowflake (or paste " +
                            "bridge lines from bridges.torproject.org). A custom Tor " +
                            "daemon with bridges in its torrc can use the SOCKS fields " +
                            "above instead.\n\n" +
                            ".onion: paste a .onion address in the address bar. " +
                            "Private tabs are recommended for onion browsing.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                }
            }

            SectionTitle("Performance")
            SettingsCard {
                InfoRow("Rendering", "WebRender + GPU compositing")
                InfoRow("Video", "Hardware decoding preferred")
                InfoRow("Engine", "GeckoView ${BuildConfig.VERSION_NAME}")
                Text(
                    "Some engine options apply after restarting Apex.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            SectionTitle("Data")
            SettingsCard {
                OutlinedButton(
                    onClick = { viewModel.clearHistory() },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Clear browsing history") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { viewModel.clearBrowsingData() },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Clear cookies, cache and site data") }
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
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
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
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
            if (subtitle != null) {
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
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
            .padding(vertical = 10.dp),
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
private fun GradientButton(text: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().height(46.dp)) {
        Text(text, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
    }
}
