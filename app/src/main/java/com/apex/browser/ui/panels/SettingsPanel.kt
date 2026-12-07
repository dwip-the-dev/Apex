package com.apex.browser.ui.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apex.browser.BuildConfig
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.PanelScaffold
import com.apex.browser.ui.components.SectionTitle
import com.apex.browser.ui.glass.apexBackdrop
import com.apex.browser.ui.glass.apexGlass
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
    val backdrop = apexBackdrop()
    val card = MaterialTheme.colorScheme.surface.copy(alpha = 0.42f)

    PanelScaffold(title = "Settings", onClose = onClose) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            SectionTitle("Appearance")
            SettingsCard(backdrop, card) {
                Text("Theme", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("System" to 0, "Light" to 1, "Dark" to 2).forEach { (label, value) ->
                        val selected = settings.themeMode == value
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clickable { viewModel.setThemeMode(value) }
                                .apexGlass(
                                    backdrop,
                                    RoundedCornerShape(16.dp),
                                    if (selected) ApexSemanticColors.privateAccent.copy(alpha = 0.35f)
                                    else Color(0x1AFFFFFF)
                                ),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (selected) {
                                Icon(
                                    Icons.Default.Check,
                                    null,
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                            }
                            Text(label, color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }

            SectionTitle("Homepage")
            SettingsCard(backdrop, card) {
                OutlinedTextField(
                    value = homepage,
                    onValueChange = { homepage = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Homepage URL", color = Color.White.copy(alpha = 0.6f)) },
                    placeholder = { Text("apex://newtab", color = Color.White.copy(alpha = 0.4f)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = { viewModel.setHomepage(homepage.trim().ifBlank { "apex://newtab" }) }
                    ),
                    colors = TextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = ApexSemanticColors.privateAccent,
                        unfocusedIndicatorColor = Color.White.copy(alpha = 0.2f)
                    )
                )
                Spacer(Modifier.height(10.dp))
                GradientButton("Save homepage") {
                    viewModel.setHomepage(homepage.trim().ifBlank { "apex://newtab" })
                }
            }

            SectionTitle("Search")
            SettingsCard(backdrop, card) {
                SettingLinkRow(
                    icon = Icons.Default.Search,
                    title = "Default search engine",
                    subtitle = engines.firstOrNull { it.id == settings.defaultSearchEngineId }?.name
                        ?: "DuckDuckGo",
                    backdrop = backdrop
                ) { onOpenSearchEngines() }
                SettingToggleRow(
                    title = "Search suggestions",
                    subtitle = "Show bookmarks and history matches",
                    checked = settings.searchSuggestions,
                    onCheckedChange = { viewModel.setSearchSuggestions(it) }
                )
            }

            SectionTitle("Privacy & security")
            SettingsCard(backdrop, card) {
                SettingLinkRow(
                    icon = Icons.Default.Lock,
                    title = "Shields dashboard",
                    subtitle = "Trackers, ads, cookies and HTTPS",
                    backdrop = backdrop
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
            }

            SectionTitle("Performance")
            SettingsCard(backdrop, card) {
                InfoRow("Rendering", "WebRender + GPU compositing")
                InfoRow("Video", "Hardware decoding preferred")
                InfoRow("Engine", "GeckoView ${BuildConfig.VERSION_NAME}")
                Text(
                    "Some engine options apply after restarting Apex.",
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            SectionTitle("Data")
            SettingsCard(backdrop, card) {
                OutlinedButton(
                    onClick = { viewModel.clearHistory() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) { Text("Clear browsing history") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { viewModel.clearBrowsingData() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) { Text("Clear cookies, cache and site data") }
            }

            SectionTitle("About")
            SettingsCard(backdrop, card) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Settings, null, tint = ApexSemanticColors.privateAccent)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Apex ${BuildConfig.VERSION_NAME}",
                        color = Color.White,
                        fontSize = 15.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "A private, fast browser built with GeckoView. No analytics, no telemetry, no accounts.",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "MIT License",
                    color = ApexSemanticColors.privateAccent,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun SettingsCard(
    backdrop: com.kyant.backdrop.Backdrop,
    tint: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .apexGlass(backdrop, RoundedCornerShape(22.dp), tint)
            .padding(16.dp)
    ) {
        content()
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
            Text(title, color = Color.White, fontSize = 14.sp)
            if (subtitle != null) {
                Text(subtitle, color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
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
    backdrop: com.kyant.backdrop.Backdrop,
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
            Text(title, color = Color.White, fontSize = 14.sp)
            Text(subtitle, color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
        }
        Text("›", color = Color.White.copy(alpha = 0.6f), fontSize = 22.sp)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
        Spacer(Modifier.weight(1f))
        Text(value, color = Color.White, fontSize = 12.sp)
    }
}

@Composable
private fun GradientButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clickable(onClick = onClick)
            .background(
                androidx.compose.ui.graphics.Brush.horizontalGradient(
                    listOf(ApexSemanticColors.privateAccent, Color(0xFF2563EB)),
                ),
                RoundedCornerShape(16.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
    }
}
