package com.apex.browser.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apex.browser.data.preferences.PreferencesRepository
import com.apex.browser.ui.theme.ApexSemanticColors
import com.apex.browser.ui.theme.ApexTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    preferencesRepository: PreferencesRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    // Theme
    val themeMode by preferencesRepository.themeMode.collectAsStateWithLifecycle(0)
    val toolbarPosition by preferencesRepository.toolbarPosition.collectAsStateWithLifecycle(0)

    // Search
    val searchSuggestions by preferencesRepository.searchSuggestionsEnabled.collectAsStateWithLifecycle(true)
    val defaultSearchEngine by preferencesRepository.defaultSearchEngine.collectAsStateWithLifecycle("")

    // Privacy
    val shieldsMode by preferencesRepository.shieldsMode.collectAsStateWithLifecycle(0)
    val trackerProtection by preferencesRepository.trackerProtectionEnabled.collectAsStateWithLifecycle(true)
    val cookieProtection by preferencesRepository.cookieProtectionEnabled.collectAsStateWithLifecycle(true)
    val fingerprintingProtection by preferencesRepository.fingerprintingProtectionEnabled.collectAsStateWithLifecycle(true)
    val httpsOnly by preferencesRepository.httpsOnlyMode.collectAsStateWithLifecycle(false)
    val secureDnsEnabled by preferencesRepository.secureDnsEnabled.collectAsStateWithLifecycle(false)
    val secureDnsProvider by preferencesRepository.secureDnsProvider.collectAsStateWithLifecycle("cloudflare")

    // Browsing
    val blockPopups by preferencesRepository.blockPopups.collectAsStateWithLifecycle(true)
    val blockAutoplay by preferencesRepository.blockAutoplay.collectAsStateWithLifecycle(true)
    val enableReaderMode by preferencesRepository.enableReaderMode.collectAsStateWithLifecycle(true)

    // Advanced
    val experimentalFeatures by preferencesRepository.experimentalFeatures.collectAsStateWithLifecycle(false)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.material3.IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                }
                Text(text = "Settings", style = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth())
            }

            // Settings list
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 100.dp)
            ) {
                // Appearance Section
                SettingsSection(title = "Appearance") {
                    SettingsItem(
                        icon = Icons.Default.Palette,
                        title = "Theme",
                        subtitle = when (themeMode) {
                            0 -> "System default"
                            1 -> "Light"
                            2 -> "Dark"
                            else -> "System default"
                        },
                        onClick = { /* Show theme dialog */ }
                    )
                    SettingsItem(
                        icon = Icons.Default.Colorize,
                        title = "Toolbar position",
                        subtitle = if (toolbarPosition == 0) "Top" else "Bottom",
                        onClick = { /* Toggle */ }
                    )
                }

                // Search Section
                SettingsSection(title = "Search") {
                    SettingsItem(
                        icon = Icons.Default.Search,
                        title = "Default search engine",
                        subtitle = "DuckDuckGo",
                        onClick = { /* Show search engine picker */ }
                    )
                    SettingsItem(
                        icon = Icons.Default.Tune,
                        title = "Search suggestions",
                        subtitle = "Get suggestions as you type",
                        trailing = {
                            Switch(checked = searchSuggestions, onCheckedChange = { preferencesRepository.setSearchSuggestionsEnabled(it) })
                        }
                    )
                    SettingsItem(
                        icon = Icons.Default.Settings,
                        title = "Custom search engines",
                        subtitle = "Manage custom search engines",
                        onClick = { /* Navigate */ }
                    )
                }

                // Privacy Section
                SettingsSection(title = "Privacy") {
                    SettingsItem(
                        icon = Icons.Default.Shield,
                        title = "Shields mode",
                        subtitle = when (shieldsMode) {
                            0 -> "Standard"
                            1 -> "Strict"
                            2 -> "Custom"
                            else -> "Standard"
                        },
                        onClick = { /* Show shields mode picker */ }
                    )
                    SettingsItem(
                        icon = Icons.Default.Security,
                        title = "Tracker protection",
                        subtitle = "Block known tracking domains",
                        trailing = {
                            Switch(checked = trackerProtection, onCheckedChange = { preferencesRepository.setTrackerProtectionEnabled(it) })
                        }
                    )
                    SettingsItem(
                        icon = Icons.Default.Lock,
                        title = "Cookie protection",
                        subtitle = "Restrict third-party cookies",
                        trailing = {
                            Switch(checked = cookieProtection, onCheckedChange = { preferencesRepository.setCookieProtectionEnabled(it) })
                        }
                    )
                    SettingsItem(
                        icon = Icons.Default.Fingerprint,
                        title = "Fingerprinting protection",
                        subtitle = "Reduce browser fingerprinting",
                        trailing = {
                            Switch(checked = fingerprintingProtection, onCheckedChange = { preferencesRepository.setFingerprintingProtectionEnabled(it) })
                        }
                    )
                    SettingsItem(
                        icon = Icons.Default.Security,
                        title = "HTTPS-only mode",
                        subtitle = "Upgrade connections to HTTPS",
                        trailing = {
                            Switch(checked = httpsOnly, onCheckedChange = { preferencesRepository.setHttpsOnlyMode(it) })
                        }
                    )
                    SettingsItem(
                        icon = Icons.Default.Dns,
                        title = "Secure DNS",
                        subtitle = if (secureDnsEnabled) "Enabled ($secureDnsProvider)" else "Disabled",
                        trailing = {
                            Switch(checked = secureDnsEnabled, onCheckedChange = { preferencesRepository.setSecureDnsEnabled(it) })
                        },
                        onClick = { /* Show DNS picker */ }
                    )
                    SettingsItem(
                        icon = Icons.Default.Delete,
                        title = "Clear browsing data",
                        subtitle = "History, cookies, cache, downloads",
                        onClick = { /* Show clear data dialog */ }
                    )
                }

                // Security Section
                SettingsSection(title = "Security") {
                    SettingsItem(
                        icon = Icons.Default.Lock,
                        title = "Permissions",
                        subtitle = "Camera, microphone, location, notifications",
                        onClick = { /* Navigate to permissions */ }
                    )
                    SettingsItem(
                        icon = Icons.Default.Info,
                        title = "Site security",
                        subtitle = "View certificates and security info",
                        onClick = { /* Navigate */ }
                    )
                }

                // Browsing Section
                SettingsSection(title = "Browsing") {
                    SettingsItem(
                        icon = Icons.Default.Home,
                        title = "Homepage",
                        subtitle = "Set custom homepage",
                        onClick = { /* Show homepage dialog */ }
                    )
                    SettingsItem(
                        icon = Icons.Default.Tune,
                        title = "Tab behavior",
                        subtitle = "New tab page, homepage, or blank",
                        onClick = { /* Navigate */ }
                    )
                    SettingsItem(
                        icon = Icons.Default.History,
                        title = "History",
                        subtitle = "Manage browsing history",
                        onClick = { /* Navigate */ }
                    )
                    SettingsItem(
                        icon = Icons.Default.Download,
                        title = "Downloads",
                        subtitle = "Manage downloads and location",
                        onClick = { /* Navigate */ }
                    )
                    SettingsItem(
                        icon = Icons.Default.Colorize,
                        title = "Reader mode",
                        subtitle = "Simplified reading view",
                        trailing = {
                            Switch(checked = enableReaderMode, onCheckedChange = { preferencesRepository.setEnableReaderMode(it) })
                        }
                    )
                    SettingsItem(
                        icon = Icons.Default.Settings,
                        title = "Website preferences",
                        subtitle = "Per-site settings and permissions",
                        onClick = { /* Navigate */ }
                    )
                }

                // Advanced Section
                SettingsSection(title = "Advanced") {
                    SettingsItem(
                        icon = Icons.Default.Tune,
                        title = "Custom filter lists",
                        subtitle = "Add third-party filter lists",
                        onClick = { /* Navigate */ }
                    )
                    SettingsItem(
                        icon = Icons.Default.Settings,
                        title = "Custom filtering rules",
                        subtitle = "Add custom adblock rules",
                        onClick = { /* Navigate */ }
                    )
                    SettingsItem(
                        icon = Icons.Default.Info,
                        title = "Experimental features",
                        subtitle = "Enable features in development",
                        trailing = {
                            Switch(checked = experimentalFeatures, onCheckedChange = { preferencesRepository.setExperimentalFeatures(it) })
                        }
                    )
                    SettingsItem(
                        icon = Icons.Default.Download,
                        title = "Update filter lists",
                        subtitle = "Download latest filter lists",
                        onClick = { /* Trigger update */ }
                    )
                    SettingsItem(
                        icon = Icons.Default.Info,
                        title = "Diagnostics",
                        subtitle = "View debug information",
                        onClick = { /* Navigate */ }
                    )
                }

                // About Section
                SettingsSection(title = "About") {
                    SettingsItem(
                        icon = Icons.Default.Info,
                        title = "Version",
                        subtitle = "1.0.0 (build 1)",
                        onClick = { /* Show version info */ }
                    )
                    SettingsItem(
                        icon = Icons.Default.Settings,
                        title = "Open source licenses",
                        subtitle = "View third-party licenses",
                        onClick = { /* Navigate */ }
                    )
                    SettingsItem(
                        icon = Icons.Default.Security,
                        title = "Privacy policy",
                        subtitle = "Read our privacy commitments",
                        onClick = { /* Open URL */ }
                    )
                    SettingsItem(
                        icon = Icons.Default.Info,
                        title = "Source code",
                        subtitle = "View on GitHub",
                        onClick = { /* Open GitHub */ }
                    )
                    SettingsItem(
                        icon = Icons.Default.Settings,
                        title = "Report an issue",
                        subtitle = "Help improve Apex",
                        onClick = { /* Open issue tracker */ }
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 0.5.sp
            ),
            modifier = Modifier.padding(vertical = 8.dp)
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            content()
        }
    }
}

@Composable
fun SettingsItem(
    icon: androidx.compose.material.icons.filled.ImageVector,
    title: String,
    subtitle: String,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val clickable = onClick != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 16.dp)
            .background(if (clickable) MaterialTheme.colorScheme.surface else Color.Transparent)
            .clickable(onClick = onClick ?: {}),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp)
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
        }
        trailing?.invoke()
        if (clickable) {
            Icon(Icons.Default.ArrowForward, contentDescription = "", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        }
    }
}