package com.apex.browser.ui.panels

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.EmptyState
import com.apex.browser.ui.components.PanelScaffold
import com.apex.browser.ui.components.SectionTitle
import org.mozilla.geckoview.WebExtension

@Composable
fun ExtensionsPanel(viewModel: MainViewModel, onClose: () -> Unit) {
    var url by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var installing by remember { mutableStateOf(false) }
    var pendingUninstall by remember { mutableStateOf<WebExtension?>(null) }

    LaunchedEffect(Unit) { viewModel.refreshExtensions() }

    PanelScaffold(
        title = "Extensions",
        onClose = onClose,
        actions = {
            IconButton(
                onClick = { viewModel.refreshExtensions() },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Default.Refresh, "Refresh extensions", tint = MaterialTheme.colorScheme.onSurface)
            }
        }
    ) {
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                "Install add-ons from an XPI URL. Apex Shield is bundled and cannot be removed.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(12.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    // Mirror MainViewModel.installExtension's policy exactly:
                    // https anywhere, or http only to a local dev host. The old
                    // startsWith("https://") check also accepted "https://" alone.
                    val isInstallableUrl = isInstallableExtensionUrl(url)
                    OutlinedTextField(
                        value = url,
                        onValueChange = {
                            url = it
                            status = ""
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Add-on URL") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            // One install at a time: a second submit while the
                            // first is in flight raced its callback and could
                            // overwrite "Installed" with a spurious failure
                            // (or install the same add-on twice).
                            if (isInstallableUrl && !installing) {
                                installing = true
                                viewModel.installExtension(url.trim()) { ok ->
                                    installing = false
                                    status = if (ok) "Installed" else "Installation failed. Check the URL and try again."
                                }
                            }
                        })
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            if (isInstallableUrl && !installing) {
                                installing = true
                                viewModel.installExtension(url.trim()) { ok ->
                                    installing = false
                                    status = if (ok) "Installed" else "Installation failed. Check the URL and try again."
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        enabled = isInstallableUrl && !installing
                    ) {
                        Icon(Icons.Default.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (installing) "Installing…" else "Install")
                    }
                    if (url.isNotBlank() && !isInstallableUrl) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Enter an https:// add-on URL (http://localhost is allowed for development).",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    if (status.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                }
            }

            SectionTitle("INSTALLED")
            if (viewModel.extensionList.isEmpty()) {
                EmptyState("No extensions yet. Install one above, or tap Refresh.")
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(viewModel.extensionList, key = { it.id.orEmpty().ifBlank { it.hashCode().toString() } }) { extension ->
                        val meta = extension.metaData
                        val displayName = listOfNotNull(
                            meta.name.orEmpty().takeIf { it.isNotBlank() },
                            extension.id.orEmpty().takeIf { it.isNotBlank() }
                        ).firstOrNull() ?: "Extension"
                        val subtitle = buildList {
                            if (extension.isBuiltIn) add("Built-in — cannot be removed")
                            // The bundled Shield's tracking protection is also
                            // governed by the Shields master switch/settings,
                            // so this switch alone does not tell the whole
                            // story for that one extension.
                            if (extension.id == "shield@apex.browser") {
                                add("Also governed by Shields settings")
                            }
                            meta.version.ifBlank { null }?.let { add("v$it") }
                            meta.description?.ifBlank { null }?.let { add(it) }
                        }.joinToString(" · ")
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                // Tapping the row toggles too; the Switch and the
                                // delete button consume their own taps first.
                                modifier = Modifier
                                    .clickable {
                                        viewModel.toggleExtension(extension, !meta.enabled)
                                    }
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        displayName,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 2
                                    )
                                    if (subtitle.isNotBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            subtitle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 11.sp,
                                            maxLines = 2
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(
                                    checked = meta.enabled,
                                    onCheckedChange = { viewModel.toggleExtension(extension, it) }
                                )
                                if (!extension.isBuiltIn) {
                                    IconButton(
                                        onClick = { pendingUninstall = extension },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            "Uninstall $displayName",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    pendingUninstall?.let { extension ->
        val displayName = listOfNotNull(
            extension.metaData.name.orEmpty().takeIf { it.isNotBlank() },
            extension.id.orEmpty().takeIf { it.isNotBlank() }
        ).firstOrNull() ?: "Extension"
        AlertDialog(
            onDismissRequest = { pendingUninstall = null },
            title = { Text("Uninstall $displayName?") },
            text = { Text("This extension will be removed from Apex. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.uninstallExtension(extension)
                    pendingUninstall = null
                }) { Text("Uninstall") }
            },
            dismissButton = {
                TextButton(onClick = { pendingUninstall = null }) { Text("Cancel") }
            }
        )
    }
}

private fun isInstallableExtensionUrl(rawUrl: String): Boolean {
    val parsed = runCatching { android.net.Uri.parse(rawUrl.trim()) }.getOrNull() ?: return false
    val scheme = parsed.scheme?.lowercase().orEmpty()
    val host = parsed.host?.lowercase().orEmpty()
    if (host.isBlank()) return false
    val isLocalhost = host == "localhost" || host == "127.0.0.1" || host == "::1"
    return scheme == "https" || (scheme == "http" && isLocalhost)
}
