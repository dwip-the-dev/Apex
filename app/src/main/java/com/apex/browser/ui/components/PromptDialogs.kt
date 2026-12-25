package com.apex.browser.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.apex.browser.engine.PromptRequest
import com.apex.browser.ui.MainViewModel
import org.mozilla.geckoview.GeckoSession

@Composable
@Suppress("DEPRECATION") // PasswordVisualTransformation() flavor: still the M3 TextField standard here; BasicSecureTextField migration is a separate UI change.
fun PromptDialogHost(viewModel: MainViewModel) {
    val context = LocalContext.current
    val request = viewModel.prompt
    // Label the prompt with the host captured when the raising tab asked,
    // not whatever tab happens to be active when the dialog renders.
    val activeHost = viewModel.promptOriginHost.orEmpty()

    fun handleSingleResult(uri: Uri?) {
        val current = viewModel.prompt
        if (current is PromptRequest.File) {
            if (uri == null) current.dismiss() else current.confirm(context, listOf(uri))
        }
        viewModel.completePrompt()
    }

    fun handleMultipleResult(uris: List<Uri>) {
        val current = viewModel.prompt
        if (current is PromptRequest.File) {
            if (uris.isEmpty()) current.dismiss() else current.confirm(context, uris)
        }
        viewModel.completePrompt()
    }

    val singleContract = remember { MimeGetContent() }
    val multipleContract = remember { MimeGetMultipleContents() }
    val singleLauncher = rememberLauncherForActivityResult(singleContract) { uri ->
        handleSingleResult(uri)
    }
    val multipleLauncher = rememberLauncherForActivityResult(multipleContract) { uris ->
        handleMultipleResult(uris)
    }

    LaunchedEffect(request) {
        if (request is PromptRequest.File) {
            val distinctMimeTypes = request.mimeTypes
                .map { it.trim().lowercase() }
                .filter { it.isNotBlank() }
                .distinct()
            val topLevels = distinctMimeTypes.map { it.substringBefore('/') }.distinct()
            val launchMime = when {
                distinctMimeTypes.isEmpty() -> "*/*"
                distinctMimeTypes.size == 1 -> distinctMimeTypes.first()
                topLevels.size > 1 -> "*/*"
                else -> "${topLevels.first()}/*"
            }
            val extraMimeTypes = distinctMimeTypes.toTypedArray()
            runCatching {
                if (request.isMultiple) {
                    multipleContract.mimeTypesExtra = extraMimeTypes
                    multipleLauncher.launch(launchMime)
                } else {
                    singleContract.mimeTypesExtra = extraMimeTypes
                    singleLauncher.launch(launchMime)
                }
            }.onFailure {
                viewModel.dismissPrompt()
                viewModel.toast("Could not open the file picker")
            }
        }
    }

    fun close() = viewModel.dismissPrompt()

    when (request) {
        null -> Unit

        is PromptRequest.Alert -> AlertDialog(
            onDismissRequest = { close() },
            title = { Text(request.title?.takeIf { it.isNotBlank() } ?: "Message") },
            text = {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .heightIn(max = 420.dp)
                ) {
                    Text(request.message.orEmpty())
                }
            },
            confirmButton = {
                TextButton(onClick = { close() }) { Text("OK") }
            }
        )

        is PromptRequest.Confirm -> AlertDialog(
            onDismissRequest = { close() },
            title = { Text(request.title?.takeIf { it.isNotBlank() } ?: "Confirm") },
            text = {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .heightIn(max = 420.dp)
                ) {
                    Text(request.message.orEmpty())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    request.confirm(true)
                    viewModel.completePrompt()
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = {
                    request.confirm(false)
                    viewModel.completePrompt()
                }) { Text("Cancel") }
            }
        )

        is PromptRequest.Text -> {
            var value by remember(request) { mutableStateOf(request.defaultValue.orEmpty()) }
            AlertDialog(
                onDismissRequest = { close() },
                title = { Text(request.title?.takeIf { it.isNotBlank() } ?: "Enter text") },
                text = {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .heightIn(max = 420.dp)
                    ) {
                        TrustedOriginLine(activeHost)
                        if (!request.message.isNullOrBlank()) {
                            Text(request.message!!)
                            Spacer(Modifier.height(12.dp))
                        }
                        OutlinedTextField(
                            value = value,
                            onValueChange = { value = it },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        request.confirm(value)
                        viewModel.completePrompt()
                    }) { Text("OK") }
                },
                dismissButton = {
                    TextButton(onClick = { close() }) { Text("Cancel") }
                }
            )
        }

        is PromptRequest.Auth -> {
            var username by remember(request) { mutableStateOf("") }
            var password by remember(request) { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { close() },
                title = { Text(request.title?.takeIf { it.isNotBlank() } ?: "Sign in") },
                text = {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .heightIn(max = 420.dp)
                    ) {
                        TrustedOriginLine(activeHost)
                        if (!request.message.isNullOrBlank()) {
                            Text(request.message!!)
                            Spacer(Modifier.height(12.dp))
                        }
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("Username") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = username.isNotBlank() && password.isNotBlank(),
                        onClick = {
                            request.confirm(username, password)
                            viewModel.completePrompt()
                        }
                    ) { Text("Sign in") }
                },
                dismissButton = {
                    TextButton(onClick = { close() }) { Text("Cancel") }
                }
            )
        }

        is PromptRequest.Choice -> {
            val selected = remember(request) {
                mutableStateListOf<GeckoSession.PromptDelegate.ChoicePrompt.Choice>()
                    .also { list -> list.addAll(request.choices.filter { it.selected }) }
            }
            AlertDialog(
                onDismissRequest = { close() },
                title = { Text(request.title?.takeIf { it.isNotBlank() } ?: "Choose an option") },
                text = {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .heightIn(max = 420.dp)
                    ) {
                        if (!request.message.isNullOrBlank()) {
                            Text(request.message!!)
                            Spacer(Modifier.height(8.dp))
                        }
                        request.choices.forEach { choice ->
                            if (choice.separator) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                                return@forEach
                            }
                            val label = choice.label.takeIf { it.isNotBlank() }
                            fun toggleChoice() {
                                if (selected.contains(choice)) selected.remove(choice)
                                else selected.add(choice)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = label != null) {
                                        if (request.isMultiple) {
                                            toggleChoice()
                                        } else {
                                            request.confirm(choice)
                                            viewModel.completePrompt()
                                        }
                                    }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (request.isMultiple) {
                                    Checkbox(
                                        checked = selected.contains(choice),
                                        onCheckedChange = { toggleChoice() },
                                        enabled = label != null
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(
                                    label ?: "(No label)",
                                    color = if (label == null) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    if (request.isMultiple) {
                        TextButton(onClick = {
                            request.confirm(selected.toList())
                            viewModel.completePrompt()
                        }) { Text("OK") }
                    } else {
                        TextButton(onClick = { close() }) { Text("Cancel") }
                    }
                }
            )
        }

        is PromptRequest.Popup -> AlertDialog(
            onDismissRequest = { close() },
            title = { Text("Popup blocked") },
            text = { Text("Allow this site to open popups?\n${request.targetUri.orEmpty()}") },
            confirmButton = {
                TextButton(onClick = {
                    request.confirm(true)
                    viewModel.completePrompt()
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = {
                    request.confirm(false)
                    viewModel.completePrompt()
                }) { Text("Block") }
            }
        )

        is PromptRequest.BeforeUnload -> AlertDialog(
            onDismissRequest = { close() },
            title = { Text("Leave this page?") },
            text = { Text("Changes you made may not be saved.") },
            confirmButton = {
                TextButton(onClick = {
                    request.confirm(true)
                    viewModel.completePrompt()
                }) { Text("Leave") }
            },
            dismissButton = {
                TextButton(onClick = {
                    request.confirm(false)
                    viewModel.completePrompt()
                }) { Text("Stay") }
            }
        )

        is PromptRequest.Repost -> AlertDialog(
            onDismissRequest = { close() },
            title = { Text("Resend form data?") },
            text = { Text("This will resend the information you previously submitted.") },
            confirmButton = {
                TextButton(onClick = {
                    request.confirm(true)
                    viewModel.completePrompt()
                }) { Text("Resend") }
            },
            dismissButton = {
                TextButton(onClick = {
                    request.confirm(false)
                    viewModel.completePrompt()
                }) { Text("Cancel") }
            }
        )

        is PromptRequest.File -> Unit
    }
}

@Composable
fun ContextLinkDialog(viewModel: MainViewModel) {
    val context = LocalContext.current
    val link = viewModel.contextLink ?: return

    AlertDialog(
        onDismissRequest = { viewModel.contextLink = null },
        title = { Text("Link options") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .heightIn(max = 420.dp)
            ) {
                if (!link.title.isNullOrBlank()) {
                    Text(link.title)
                    Spacer(Modifier.height(4.dp))
                }
                Text(link.uri, maxLines = 3)
                Spacer(Modifier.height(12.dp))
                TextButton(
                    onClick = { viewModel.openContextLinkInNewTab() },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                ) { Text("Open in new tab") }
                TextButton(
                    onClick = { viewModel.openContextLinkInPrivateTab() },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                ) { Text("Open in private tab") }
                TextButton(
                    onClick = {
                        viewModel.copyLink(context, link.uri)
                        viewModel.contextLink = null
                    },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                ) { Text("Copy link") }
                TextButton(
                    onClick = {
                        viewModel.copyCleanLink(context, link.uri)
                        viewModel.contextLink = null
                    },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                ) { Text("Copy clean link") }
                if (link.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE) {
                    TextButton(
                        onClick = { viewModel.openMediaViewer(link.mediaUri) },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                    ) { Text("View image") }
                }
                if (link.type == GeckoSession.ContentDelegate.ContextElement.TYPE_VIDEO ||
                    link.type == GeckoSession.ContentDelegate.ContextElement.TYPE_AUDIO
                ) {
                    TextButton(
                        onClick = { viewModel.openMediaViewer(link.mediaUri) },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                    ) { Text("Open media in tab") }
                }
                TextButton(
                    onClick = { viewModel.downloadContextLink(context) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                ) { Text("Download link") }
            }
        },
        confirmButton = {
            TextButton(onClick = { viewModel.contextLink = null }) { Text("Close") }
        }
    )
}

@Composable
private fun TrustedOriginLine(host: String) {
    if (host.isNotBlank()) {
        Text(
            host,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
    }
}

/** GetContent contract that also passes every requested MIME type via EXTRA_MIME_TYPES. */
private class MimeGetContent : ActivityResultContracts.GetContent() {
    var mimeTypesExtra: Array<String>? = null

    override fun createIntent(context: Context, input: String): Intent =
        super.createIntent(context, input).apply {
            mimeTypesExtra?.let { putExtra(Intent.EXTRA_MIME_TYPES, it) }
        }
}

/** GetMultipleContents contract that also passes every requested MIME type via EXTRA_MIME_TYPES. */
private class MimeGetMultipleContents : ActivityResultContracts.GetMultipleContents() {
    var mimeTypesExtra: Array<String>? = null

    override fun createIntent(context: Context, input: String): Intent =
        super.createIntent(context, input).apply {
            mimeTypesExtra?.let { putExtra(Intent.EXTRA_MIME_TYPES, it) }
        }
}
