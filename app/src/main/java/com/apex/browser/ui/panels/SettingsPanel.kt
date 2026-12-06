package com.apex.browser.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.apex.browser.BuildConfig
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.PanelScaffold
import com.apex.browser.ui.components.SectionTitle
import com.apex.browser.ui.components.SettingClickRow
import com.apex.browser.ui.components.SettingSwitchRow

@Composable
fun SettingsPanel(
    viewModel: MainViewModel,
    onClose: () -> Unit,
    onOpenSearchEngines: () -> Unit,
    onOpenShields: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val engines by viewModel.searchEngines.collectAsState()
    var homepage by remember(settings.homepage) { mutableStateOf(settings.homepage) }

    PanelScaffold(title = "Settings", onClose = onClose) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            SectionTitle("Appearance")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = settings.themeMode == 0,
                    onClick = { viewModel.setThemeMode(0) },
                    label = { Text("System") }
                )
                FilterChip(
                    selected = settings.themeMode == 1,
                    onClick = { viewModel.setThemeMode(1) },
                    label = { Text("Light") }
                )
                FilterChip(
                    selected = settings.themeMode == 2,
                    onClick = { viewModel.setThemeMode(2) },
                    label = { Text("Dark") }
                )
            }

            SectionTitle("Homepage")
            OutlinedTextField(
                value = homepage,
                onValueChange = { homepage = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Homepage URL") },
                placeholder = { Text("apex://newtab") }
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { viewModel.setHomepage(homepage.trim().ifBlank { "apex://newtab" }) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save homepage")
            }

            SectionTitle("Search")
            SettingClickRow(
                title = "Default search engine",
                subtitle = engines.firstOrNull { it.id == settings.defaultSearchEngineId }?.name
                    ?: "DuckDuckGo",
                onClick = onOpenSearchEngines
            )
            SettingSwitchRow(
                title = "Search suggestions",
                subtitle = "Show suggestions while typing",
                checked = settings.searchSuggestions,
                onCheckedChange = { viewModel.setSearchSuggestions(it) }
            )

            SectionTitle("Privacy")
            SettingClickRow(
                title = "Shields",
                subtitle = "Trackers, cookies, fingerprinting and HTTPS",
                onClick = onOpenShields
            )
            SettingSwitchRow(
                title = "Shields enabled",
                checked = settings.shieldsEnabled,
                onCheckedChange = { viewModel.setShieldsEnabled(it) }
            )

            SectionTitle("Data")
            OutlinedButton(
                onClick = { viewModel.clearHistory() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Clear browsing history")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { viewModel.clearBrowsingData() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Clear cookies, cache and site data")
            }

            SectionTitle("About")
            Text(
                text = "Apex ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = "A privacy-first browser powered by GeckoView. " +
                    "No analytics, no telemetry, no accounts.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
            )
            Text(
                text = "Licensed under the MIT License.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider(modifier = Modifier.padding(top = 16.dp))
            Spacer(Modifier.height(24.dp))
        }
    }
}
