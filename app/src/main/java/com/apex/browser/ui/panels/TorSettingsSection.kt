package com.apex.browser.ui.panels

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apex.browser.tor.TorConfig
import com.apex.browser.tor.engine.TorEnginePhase
import com.apex.browser.tor.engine.TorEngineSource
import com.apex.browser.ui.MainViewModel
import kotlinx.coroutines.launch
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
    val clipboardManager = LocalClipboard.current
    val clipboardScope = rememberCoroutineScope()
    var torHost by remember(settings.torSocksHost) { mutableStateOf(settings.torSocksHost) }
    var torPort by remember(settings.torSocksPort) { mutableStateOf(settings.torSocksPort.toString()) }
    var bridgeText by remember(settings.torBridgeLines) { mutableStateOf(settings.torBridgeLines) }
    var showTorrc by remember { mutableStateOf(false) }
    var showDeleteBuiltinTor by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        tor.refreshOrbot(context)
        if (settings.torEngineSource == TorEngineSource.BUILTIN) {
            tor.refreshBuiltin(context)
        }
    }

    // Re-check the exit automatically whenever Tor routing becomes live
    // (toggled on, or applied after a restart). Keyed on the routing
    // state itself, not on whether a status message happens to be set.
    LaunchedEffect(settings.torEnabled, tor.routingApplied()) {
        if (settings.torEnabled && tor.routingApplied()) {
            tor.testConnection()
        }
    }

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
                    if (settings.torEngineSource == TorEngineSource.BUILTIN) {
                        "Tor routing active via ${settings.torSocksHost}:${settings.torSocksPort}. Keep built-in tor running."
                    } else {
                        "Tor routing active via ${settings.torSocksHost}:${settings.torSocksPort}. Keep Orbot connected."
                    }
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
                "Tor daemon",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("Built-in" to TorEngineSource.BUILTIN, "Orbot" to TorEngineSource.ORBOT)
                    .forEach { (label, source) ->
                        val selected = settings.torEngineSource == source
                        Surface(
                            onClick = { tor.setEngineSource(source, context) },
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
            if (settings.torEngineSource == TorEngineSource.BUILTIN) {
                val builtin = tor.builtinState()
                val phase = builtin?.phase
                val installing = tor.installing
                val installPercent = tor.installPercent
                val installTotal = tor.installBytesTotal
                val installCopied = tor.installBytesCopied
                val bootstrapPercent = builtin?.bootstrapPercent ?: 0
                val live = phase == TorEnginePhase.RUNNING ||
                    phase == TorEnginePhase.BOOTSTRAPPING ||
                    phase == TorEnginePhase.STARTING
                val statusText = when {
                    builtin == null -> "Built-in engine unavailable in this build."
                    installing -> tor.installMessage ?: "Installing built-in tor…"
                    phase == TorEnginePhase.NOT_INSTALLED ->
                        "Built-in tor is not installed."
                    phase == TorEnginePhase.STOPPED ->
                        "Built-in tor installed — stopped."
                    phase == TorEnginePhase.STARTING -> "Starting built-in tor…"
                    phase == TorEnginePhase.BOOTSTRAPPING ->
                        "Bootstrapping Tor… ${bootstrapPercent}%"
                    phase == TorEnginePhase.RUNNING ->
                        builtin.socksEndpoint?.let { "Built-in tor connected · $it" }
                            ?: "Built-in tor connected"
                    phase == TorEnginePhase.FAILED ->
                        (builtin.message ?: "").ifBlank { "Built-in tor failed to start." }
                    else -> (builtin.message ?: "").ifBlank {
                        "Built-in tor: ${phase?.name?.lowercase() ?: "unavailable"}"
                    }
                }
                val helperText = when {
                    installing ->
                        "The tor binary is bundled in this APK — nothing is " +
                            "downloaded; this prepares it in app storage."
                    phase == TorEnginePhase.NOT_INSTALLED ->
                        "Bundled in this APK — no separate download. Install " +
                            "prepares it locally, then you can start it."
                    phase == TorEnginePhase.STOPPED || phase == TorEnginePhase.FAILED ->
                        "Delete removes the extracted copy, transports, and " +
                            "built-in tor's data/logs. The copy bundled in the " +
                            "APK remains — Install can be used again."
                    live ->
                        "Built-in tor and Orbot both use port 9050 — run one at a time."
                    else -> null
                }
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            statusText,
                            color = if (phase == TorEnginePhase.FAILED && !installing) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            fontSize = 12.sp
                        )
                        helperText?.let { helper ->
                            Spacer(Modifier.height(4.dp))
                            Text(
                                helper,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                        }
                        if (installing) {
                            Spacer(Modifier.height(8.dp))
                            if (installPercent != null) {
                                LinearProgressIndicator(
                                    progress = { installPercent / 100f },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .semantics {
                                            contentDescription =
                                                "Installing built-in tor, $installPercent percent"
                                        }
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Installing… ${formatTorBytes(installCopied)} / " +
                                        "${formatTorBytes(installTotal)} ($installPercent%)",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .semantics {
                                            contentDescription = "Installing built-in tor"
                                        }
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Installing… ${formatTorBytes(installCopied)} copied",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp
                                )
                            }
                        } else if (phase == TorEnginePhase.BOOTSTRAPPING) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { bootstrapPercent / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .semantics {
                                        contentDescription =
                                            "Tor bootstrap, ${bootstrapPercent} percent"
                                    }
                            )
                        } else if (phase == TorEnginePhase.STARTING) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .semantics {
                                        contentDescription = "Starting built-in tor"
                                    }
                            )
                        }
                        if (!installing) {
                            tor.installMessage?.let { message ->
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    message,
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                when {
                    installing -> Button(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Installing built-in tor…")
                    }
                    builtin == null -> {
                        // Status card above already explains; no action fits.
                    }
                    phase == TorEnginePhase.NOT_INSTALLED -> Button(
                        onClick = { tor.installBuiltinTor(context) },
                        enabled = !tor.deleting,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Install built-in tor") }
                    live -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {},
                            enabled = false,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                when (phase) {
                                    TorEnginePhase.STARTING -> "Starting…"
                                    TorEnginePhase.BOOTSTRAPPING ->
                                        "Bootstrapping… ${bootstrapPercent}%"
                                    else -> "Connected"
                                }
                            )
                        }
                        OutlinedButton(
                            onClick = { tor.stopBuiltinTor() },
                            modifier = Modifier.weight(1f)
                        ) { Text("Stop built-in tor") }
                    }
                    else -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Installed and stopped (or failed): Start is the
                        // one primary action; Delete is the red destructive.
                        Button(
                            onClick = { tor.startBuiltinTor(context) },
                            enabled = !tor.deleting,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                if (phase == TorEnginePhase.FAILED) {
                                    "Try starting again"
                                } else {
                                    "Start built-in tor"
                                }
                            )
                        }
                        TextButton(
                            onClick = { showDeleteBuiltinTor = true },
                            enabled = !tor.deleting,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                if (tor.deleting) "Deleting…" else "Delete built-in tor",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Built-in is the default daemon (tor 0.4.8 ships in the APK) — " +
                        "no Orbot needed. Orbot remains available as an " +
                        "alternative. Built-in tor and Orbot both use port 9050 — " +
                        "run one at a time.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp
                )
            }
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
            Spacer(Modifier.height(16.dp))
            Text(
                "Tor bridges (optional)",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Only needed when Tor is blocked on your network. Get lines from " +
                    "bridges.torproject.org, paste them here, then copy them into " +
                    "Orbot → Settings → Bridges (or use the torrc snippet below).",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = bridgeText,
                onValueChange = { bridgeText = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 5,
                label = { Text("Bridge lines") },
                placeholder = { Text("obfs4 1.2.3.4:443 <fingerprint> cert=…") }
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { tor.saveBridgeLines(bridgeText) },
                    modifier = Modifier.weight(1f)
                ) { Text("Save bridges") }
                OutlinedButton(
                    onClick = { tor.copyBridgeLines(context, bridgeText) },
                    modifier = Modifier.weight(1f)
                ) { Text("Copy for Orbot") }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { showTorrc = true },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Show torrc snippet") }
            Spacer(Modifier.height(14.dp))
            tor.statusMessage?.let { message ->
                Text(
                    message,
                    color = if (tor.confirmed) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(4.dp))
            }
            if (settings.torEngineSource == TorEngineSource.ORBOT) {
                Text(
                    if (tor.orbotInstalled) "Orbot: installed" else "Orbot: not installed",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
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
            }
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
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Per-site circuit isolation",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp
                    )
                    Text(
                        "Separate Tor circuit per site (experimental; the per-site " +
                            "identity applies immediately, but built-in tor needs a " +
                            "restart to enable IsolateSOCKSAuth)",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = settings.torIsolatePerSite,
                    onCheckedChange = { tor.setIsolatePerSite(it) }
                )
            }
            if (tor.restartPending()) {
                Spacer(Modifier.height(8.dp))
                if (!tor.exactAlarmsAllowed(context)) {
                    // Exact alarms are denied by default on Android 13+;
                    // without this grant the relaunch alarm only fires
                    // when the system batches it (minutes). One tap in
                    // system Settings makes restart-to-apply instant.
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                        .setData(Uri.parse("package:" + context.packageName))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) { Text("Allow exact alarms (for auto-restart)") }
                    Spacer(Modifier.height(8.dp))
                }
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
                    viewModel.addBookmark(
                        "DuckDuckGo Onion",
                        "http://${TorConfig.DUCKDUCKGO_ONION}"
                    )
                    onClosePanel()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Bookmark DuckDuckGo onion") }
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

    if (showTorrc) {
        // The snippet is built from the unsaved draft, so validate it
        // the same way Save bridges does: lines that are not plausible
        // bridges are omitted (with a warning below) rather than being
        // handed to a custom torrc unchecked.
        val normalizedBridges = TorConfig.normalizeBridgeLines(bridgeText)
        val torrcText = TorConfig.torrcSnippet(
            normalizedBridges ?: "",
            TorConfig.normalizePort(torPort) ?: TorConfig.DEFAULT_PORT,
            settings.torIsolatePerSite
        )
        AlertDialog(
            onDismissRequest = { showTorrc = false },
            title = { Text("torrc for a custom Tor daemon") },
            text = {
                Column {
                    Text(
                        "Paste into torrc (or hand to your own tor with these bridges):",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                    if (normalizedBridges == null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Some bridge lines don't look valid — they're omitted " +
                                "below. Fix them above or tap Save bridges.",
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            torrcText,
                            Modifier
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                            fontSize = 11.sp
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "With Orbot you don't need this file — use “Copy for Orbot” " +
                            "and paste the bridge lines in Orbot → Settings → Bridges.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    clipboardScope.launch {
                        clipboardManager.setClipEntry(ClipEntry(AnnotatedString(torrcText)))
                    }
                }) { Text("Copy") }
            },
            confirmButton = {
                TextButton(onClick = { showTorrc = false }) { Text("Close") }
            }
        )
    }

    if (showDeleteBuiltinTor) {
        AlertDialog(
            onDismissRequest = { showDeleteBuiltinTor = false },
            title = { Text("Delete built-in tor?") },
            text = {
                Text(
                    "This removes the extracted built-in tor binary, its " +
                        "pluggable transports, and built-in tor's data and " +
                        "logs from app storage, and stops the daemon first " +
                        "if it is running.\n\n" +
                        "The copy bundled in the APK stays on disk (Android " +
                        "owns that file) — tap Install built-in tor any time " +
                        "to use it again. Nothing is downloaded.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
            },
            dismissButton = {
                TextButton(onClick = { showDeleteBuiltinTor = false }) { Text("Cancel") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteBuiltinTor = false
                        tor.deleteBuiltInTor(context)
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }
}

/**
 * Compact Tor status card reused on apex://tools: routing state, Orbot
 * presence, last test result/exit IP, and the main Tor actions.
 */
@Composable
fun TorDiagnosticsCard(viewModel: MainViewModel) {
    val tor = viewModel.tor
    val settings by viewModel.settings.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(Unit) { tor.refreshOrbot(context) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "Tor diagnostics",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(6.dp))
            Text(
                when {
                    tor.restartPending() -> "Engine change pending — restart Apex to apply."
                    settings.torEnabled && tor.routingApplied() ->
                        "Tor routing active via ${settings.torSocksHost}:${settings.torSocksPort}."
                    settings.torEnabled -> "Tor selected, not active yet (restart required)."
                    else -> "Tor is off — enable it in Settings → Network engine."
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(4.dp))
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
                    onClick = { tor.testConnection() },
                    enabled = !tor.testing,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (tor.testing) "Testing…" else "Test Tor")
                }
                OutlinedButton(
                    onClick = { tor.newCircuit(context) },
                    modifier = Modifier.weight(1f)
                ) { Text("New circuit") }
            }
            Spacer(Modifier.height(8.dp))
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
        }
    }
}

/** Short byte size for install progress text (e.g. "1.2 MB"). */
private fun formatTorBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "%.1f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
}
