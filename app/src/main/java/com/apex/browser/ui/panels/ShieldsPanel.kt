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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.PanelScaffold
import com.apex.browser.ui.components.SettingSwitchRow
import com.apex.browser.ui.components.SectionTitle

@Composable
fun ShieldsPanel(viewModel: MainViewModel, onClose: () -> Unit) {
    val settings by viewModel.settings.collectAsState()
    val stats by viewModel.shieldsStats

    PanelScaffold(title = "Shields", onClose = onClose) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatCard("Trackers \u00b7 All time", stats.trackersBlocked.toString(), Modifier.weight(1f))
                StatCard("Ads \u00b7 All time", stats.adsBlocked.toString(), Modifier.weight(1f))
                StatCard("HTTPS upgrades \u00b7 All time", stats.httpsUpgrades.toString(), Modifier.weight(1f))
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = "Counts come from GeckoView content-blocking events and are stored " +
                    "on this device. Tracking protection, cookie isolation, query stripping, " +
                    "Global Privacy Control and Do Not Track are applied by the browser engine.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            SectionTitle("Protection")
            SettingSwitchRow(
                title = "Shields",
                subtitle = "Master switch for privacy protections",
                checked = settings.shieldsEnabled,
                onCheckedChange = { viewModel.setShieldsEnabled(it) }
            )
            SettingSwitchRow(
                title = "Block trackers",
                subtitle = "Stop cross-site tracking scripts",
                checked = settings.blockTrackers,
                onCheckedChange = { viewModel.setBlockTrackers(it) }
            )
            SettingSwitchRow(
                title = "Block cookies",
                subtitle = "Restrict third-party cookies",
                checked = settings.blockCookies,
                onCheckedChange = { viewModel.setBlockCookies(it) }
            )
            SettingSwitchRow(
                title = "Block fingerprinting",
                subtitle = "Make your browser harder to identify",
                checked = settings.blockFingerprinting,
                onCheckedChange = { viewModel.setBlockFingerprinting(it) }
            )
            SettingSwitchRow(
                title = "HTTPS only",
                subtitle = "Prefer secure connections when available",
                checked = settings.httpsOnly,
                onCheckedChange = { viewModel.setHttpsOnly(it) }
            )

            HorizontalDivider()
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { viewModel.resetShieldsStatistics() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Reset statistics")
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Cookie behavior, anti-tracking categories, query stripping and web fonts " +
                    "are configured when Apex starts. Restart Apex after changing these settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
