package com.apex.browser.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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

@Composable
fun ExtensionsPanel(viewModel: MainViewModel, onClose: () -> Unit) {
    var url by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { viewModel.refreshExtensions() }

    PanelScaffold(
        title = "Extensions",
        onClose = onClose,
        actions = {
            IconButton(onClick = { viewModel.refreshExtensions() }) {
                Icon(Icons.Default.Refresh, "Refresh", tint = MaterialTheme.colorScheme.onSurface)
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
                    val isHttpsUrl = url.trim().startsWith("https://", ignoreCase = true)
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
                            if (isHttpsUrl) {
                                viewModel.installExtension(url.trim()) { ok ->
                                    status = if (ok) "Installed" else "Installation failed"
                                }
                            }
                        })
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            if (isHttpsUrl) {
                                viewModel.installExtension(url.trim()) { ok ->
                                    status = if (ok) "Installed" else "Installation failed"
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = isHttpsUrl
                    ) {
                        Icon(Icons.Default.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Install")
                    }
                    if (url.isNotBlank() && !isHttpsUrl) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Only https:// add-on URLs can be installed.",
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
                EmptyState("No extensions installed")
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(viewModel.extensionList, key = { it.id ?: it.hashCode() }) { extension ->
                        val meta = extension.metaData
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        meta?.name ?: extension.id ?: "Extension",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        "v${meta?.version ?: "?"} · ${meta?.description.orEmpty()}",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 11.sp,
                                        maxLines = 2
                                    )
                                }
                                Switch(
                                    checked = meta?.enabled == true,
                                    onCheckedChange = { viewModel.toggleExtension(extension, it) }
                                )
                                if (!extension.isBuiltIn) {
                                    IconButton(onClick = { viewModel.uninstallExtension(extension) }) {
                                        Icon(Icons.Default.Delete, "Uninstall", tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
}
