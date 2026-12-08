package com.apex.browser.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import com.apex.browser.tor.TorConfig
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.SectionTitle
import androidx.compose.foundation.shape.RoundedCornerShape

/**
 * Settings → Network engine: Direct/Tor selector, SOCKS endpoint,
 * Orbot controls, live Tor test, circuit rotation, and onion shortcuts.
 * All Tor state/actions live in tor/TorController; this card is UI only.
 */
@Composable
fun TorSettingsCard(viewModel: MainViewModel, onClosePanel: () -> Unit) {
    val settings by viewModel.settings.collectAsState()
    val tor = viewModel.tor
    val context = LocalContext.current
    var torHost by remember(settings.torSocksHost) { mutableStateOf(settings.torSocksHost) }
    var torPort by remember(settings.torSocksPort) { mutableStateOf(settings.torSocksPort.toString()) }

    LaunchedEffect(Unit) { tor.refreshOrbot(context) }

    SectionTitle("Network engine")
    SettingsCard {
        Text("Connection", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("Direct" to false, "Tor" to true).forEach { (label, torOn) ->
                val selected = settings.torEnabled == torOn
                Surface(
                    onClick = { tor.setEnabled(torOn, context) },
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
                tor.restartPending() ->
                    "Restart required to apply the network engine change."
                settings.torEnabled && tor.routingApplied() ->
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
                        onDone = { tor.setSocks(torHost, torPort) }
                    )
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { tor.setSocks(torHost, torPort) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save Tor proxy") }
            Spacer(Modifier.height(14.dp))
            Text(
                if (tor.orbotInstalled) "Orbot: installed" else "Orbot: not installed",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
            tor.statusMessage?.let { message ->
                Spacer(Modifier.height(4.dp))
                Text(
                    message,
                    color = if (tor.confirmed) {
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
                    onClick = { tor.startOrbot(context) },
                    modifier = Modifier.weight(1f)
                ) { Text("Start Orbot") }
                OutlinedButton(
                    onClick = { tor.openOrbot(context) },
                    modifier = Modifier.weight(1f)
                ) { Text("Open Orbot") }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { tor.testConnection() },
                    enabled = !tor.testing,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (tor.testing) "Testing…" else "Test Tor connection")
                }
                OutlinedButton(
                    onClick = { tor.newCircuit(context) },
                    modifier = Modifier.weight(1f)
                ) { Text("New Tor circuit") }
            }
            if (tor.restartPending()) {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { viewModel.restartApp(context) },
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) { Text("Restart Apex to apply Tor") }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "Onion shortcuts",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        viewModel.loadAddress("http://${TorConfig.DUCKDUCKGO_ONION}")
                        onClosePanel()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("DuckDuckGo onion") }
                OutlinedButton(
                    onClick = {
                        viewModel.newTab(
                            isPrivate = true,
                            url = "http://${TorConfig.DUCKDUCKGO_ONION}"
                        )
                        onClosePanel()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Private onion tab") }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    viewModel.loadAddress(TorConfig.TOR_CHECK_URL)
                    onClosePanel()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Open Tor check page") }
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
                    ".onion: paste a .onion address in the address bar, or use " +
                    "the shortcuts above. Private tabs are recommended.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp
            )
        }
    }
}
