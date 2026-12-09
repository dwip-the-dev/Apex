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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
    var showResetConfirm by remember { mutableStateOf(false) }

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
                // Counters in ShieldsStats are cumulative until reset() zeroes
                // them (the 6-hour rolling window only ages the chart series),
                // so "since reset" — not "all time" — is the accurate scope.
                StatCard("Trackers \u00b7 Since reset", stats.trackersBlocked.toString(), Modifier.weight(1f))
                StatCard("Ads \u00b7 Since reset", stats.adsBlocked.toString(), Modifier.weight(1f))
                StatCard("HTTPS upgrades \u00b7 Since reset", stats.httpsUpgrades.toString(), Modifier.weight(1f))
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = "Counts come from GeckoView content-blocking events, are stored " +
                    "on this device, and add up since you last reset statistics. Tracking " +
                    "protection, cookie isolation, query stripping, Global Privacy Control " +
                    "and Do Not Track are applied by the browser engine.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            SectionTitle("Protection")
            // The engine applies tracker blocking (incl. the Shield extension)
            // only when shieldsEnabled && blockTrackers, so say so instead of
            // letting the toggles below look effective while they are gated off.
            if (!settings.shieldsEnabled) {
                Text(
                    // Only tracker blocking and fingerprinting are gated by
                    // the master switch in the engine; cookie behavior and
                    // HTTPS-only below apply regardless of it. Saying
                    // every option is inert while Shields is off misstates
                    // the protection the user actually has.
                    text = "Shields is off \u2014 tracker blocking and fingerprinting " +
                        "protection below are saved but won't apply until you turn " +
                        "Shields on. Cookie and HTTPS settings still apply.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            } else if (!settings.blockTrackers) {
                Text(
                    text = "Shields is on, but \u201cBlock trackers\u201d is off below, so " +
                        "tracker blocking, the Shield extension and fingerprinting " +
                        "protection are paused.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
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
                enabled = settings.shieldsEnabled,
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
                enabled = settings.shieldsEnabled && settings.blockTrackers,
                onCheckedChange = { viewModel.setBlockFingerprinting(it) }
            )
            SettingSwitchRow(
                title = "HTTPS only",
                subtitle = "Prefer secure connections when available",
                checked = settings.httpsOnly,
                onCheckedChange = { viewModel.setHttpsOnly(it) }
            )

            HorizontalDivider()
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { showResetConfirm = true },
                modifier = Modifier.fillMaxWidth().height(48.dp)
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

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset statistics?") },
            text = {
                Text(
                    "Tracker, ad and HTTPS-upgrade counts will go back to zero. " +
                        "Your protection settings won't change."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.resetShieldsStatistics()
                    showResetConfirm = false
                }) { Text("Reset statistics") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            }
        )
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
