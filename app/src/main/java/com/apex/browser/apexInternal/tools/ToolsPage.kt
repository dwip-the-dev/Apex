package com.apex.browser.apexInternal.tools

import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.apex.browser.apexInternal.InternalHeader
import com.apex.browser.apexInternal.ToolCard
import java.util.UUID

@Composable
fun ApexToolsPage(
    onOpenPdfUrl: (String) -> Unit,
    onNavigate: (String) -> Unit,
    torCard: @Composable () -> Unit = {}
) {
    var pdfUrl by remember { mutableStateOf("") }
    var jsonInput by remember { mutableStateOf("") }
    var jsonOutput by remember { mutableStateOf("") }
    var jsonError by remember { mutableStateOf(false) }
    var b64Input by remember { mutableStateOf("") }
    var b64Output by remember { mutableStateOf("") }
    var b64Error by remember { mutableStateOf(false) }
    var hashInput by remember { mutableStateOf("") }
    var urlCodecInput by remember { mutableStateOf("") }
    var password by remember { mutableStateOf(pw16()) }
    val urlEncoded = remember(urlCodecInput) {
        runCatching {
            java.net.URLEncoder.encode(urlCodecInput, "UTF-8").replace("+", "%20")
        }.getOrDefault("")
    }
    val urlDecodeResult = remember(urlCodecInput) {
        runCatching { java.net.URLDecoder.decode(urlCodecInput, "UTF-8") }
    }
    val urlDecoded = urlDecodeResult.getOrDefault("")
    val hashOutput = remember(hashInput) {
        if (hashInput.isEmpty()) {
            ""
        } else {
            runCatching {
                java.security.MessageDigest.getInstance("SHA-256")
                    .digest(hashInput.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
            }.getOrDefault("")
        }
    }
    // Hoisted beside the other tool state: folding the UUID card must not
    // regenerate the UUID the user was about to copy.
    var uuid by remember { mutableStateOf(UUID.randomUUID().toString()) }
    val clipboard = LocalContext.current
        .getSystemService(android.content.ClipboardManager::class.java)

    // PDF URL: only enable opening once it is a well-formed http(s) URL.
    val trimmedPdfUrl = pdfUrl.trim()
    val pdfUri = remember(trimmedPdfUrl) {
        runCatching { Uri.parse(trimmedPdfUrl) }.getOrNull()
    }
    val pdfUrlValid = pdfUri != null &&
        (pdfUri.scheme?.equals("http", ignoreCase = true) == true ||
            pdfUri.scheme?.equals("https", ignoreCase = true) == true) &&
        !pdfUri.host.isNullOrBlank()
    val pdfUrlError = if (trimmedPdfUrl.isNotEmpty() && !pdfUrlValid) {
        "Enter a valid http:// or https:// URL"
    } else {
        null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
    ) {
        InternalHeader("Tools", "apex://tools · small utilities that run entirely on your device")
        torCard()
        ToolCard("PDF editor", initiallyExpanded = true) {
            Text(
                "Open a PDF from a URL to draw, add text and signatures. Saved copies go to Downloads.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = pdfUrl,
                onValueChange = { pdfUrl = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("PDF URL") },
                placeholder = { Text("Paste a PDF link") },
                isError = pdfUrlError != null,
                supportingText = {
                    if (pdfUrlError != null) {
                        Text(pdfUrlError, color = MaterialTheme.colorScheme.error)
                    }
                }
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { onOpenPdfUrl(trimmedPdfUrl) },
                enabled = pdfUrlValid,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Open in PDF editor")
            }
        }
        Spacer(Modifier.height(14.dp))
        CalculatorTool()
        Spacer(Modifier.height(14.dp))
        ToolCard("JSON formatter", initiallyExpanded = false) {
            OutlinedTextField(
                value = jsonInput,
                onValueChange = { jsonInput = it },
                modifier = Modifier.fillMaxWidth().height(110.dp),
                label = { Text("JSON") },
                placeholder = { Text("Paste JSON") }
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        runCatching { JsonTools.format(jsonInput) }
                            .onSuccess { jsonOutput = it; jsonError = false }
                            .onFailure {
                                jsonOutput = "Invalid JSON: ${it.message}"
                                jsonError = true
                            }
                    },
                    enabled = jsonInput.isNotBlank()
                ) {
                    Text("Format")
                }
                OutlinedButton(
                    onClick = {
                        runCatching { JsonTools.minify(jsonInput) }
                            .onSuccess { jsonOutput = it; jsonError = false }
                            .onFailure {
                                jsonOutput = "Invalid JSON: ${it.message}"
                                jsonError = true
                            }
                    },
                    enabled = jsonInput.isNotBlank()
                ) {
                    Text("Minify")
                }
                OutlinedButton(
                    onClick = {
                        clipboard?.setPrimaryClip(
                            android.content.ClipData.newPlainText("Apex", jsonOutput)
                        )
                    },
                    enabled = jsonOutput.isNotEmpty() && !jsonError
                ) {
                    Text("Copy")
                }
            }
            if (jsonOutput.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SelectionContainer {
                        Text(
                            jsonOutput,
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (jsonError) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        ToolCard("Base64", initiallyExpanded = false) {
            OutlinedTextField(
                value = b64Input,
                onValueChange = { b64Input = it },
                modifier = Modifier.fillMaxWidth().height(90.dp),
                label = { Text("Text") },
                placeholder = { Text("Text to encode or decode") }
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        b64Output = Base64.encodeToString(
                            b64Input.toByteArray(Charsets.UTF_8),
                            Base64.NO_WRAP
                        )
                        b64Error = false
                    },
                    enabled = b64Input.isNotEmpty()
                ) {
                    Text("Encode")
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            // Whitespace (e.g. wrapped/pasted lines) and
                            // URL-safe alphabets are both accepted on decode.
                            val stripped = b64Input.filterNot { it.isWhitespace() }
                            val decoded = runCatching {
                                Base64.decode(stripped, Base64.NO_WRAP)
                            }.recoverCatching {
                                Base64.decode(
                                    stripped,
                                    Base64.NO_WRAP or Base64.URL_SAFE
                                )
                            }.getOrThrow()
                            String(decoded, Charsets.UTF_8)
                        }.onSuccess { b64Output = it; b64Error = false }
                            .onFailure {
                                b64Output = "Invalid Base64: ${it.message}"
                                b64Error = true
                            }
                    },
                    enabled = b64Input.isNotEmpty()
                ) {
                    Text("Decode")
                }
                OutlinedButton(
                    onClick = {
                        clipboard?.setPrimaryClip(
                            android.content.ClipData.newPlainText("Apex", b64Output)
                        )
                    },
                    enabled = b64Output.isNotEmpty() && !b64Error
                ) {
                    Text("Copy")
                }
            }
            if (b64Output.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SelectionContainer {
                        Text(
                            b64Output,
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (b64Error) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        ToolCard("SHA-256 hash", initiallyExpanded = false) {
            Text(
                "Hashes text locally. Nothing leaves your device.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = hashInput,
                onValueChange = { hashInput = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Text to hash") },
                placeholder = { Text("Type or paste text") }
            )
            if (hashOutput.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SelectionContainer {
                        Text(
                            hashOutput,
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        clipboard?.setPrimaryClip(
                            android.content.ClipData.newPlainText("Apex", hashOutput)
                        )
                    }
                ) {
                    Text("Copy hash")
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        ToolCard("URL encode / decode", initiallyExpanded = false) {
            OutlinedTextField(
                value = urlCodecInput,
                onValueChange = { urlCodecInput = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Text or URL") },
                placeholder = { Text("Type or paste text") }
            )
            if (urlCodecInput.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                CodeResult(label = "Encoded", value = urlEncoded, clipboard = clipboard)
                Spacer(Modifier.height(8.dp))
                if (urlDecodeResult.isFailure) {
                    Text(
                        "Decoded: invalid percent-encoding",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    CodeResult(label = "Decoded", value = urlDecoded, clipboard = clipboard)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        ToolCard("Password generator", initiallyExpanded = false) {
            Text(
                "Random, generated on-device with SecureRandom. Nothing is stored or sent anywhere.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                SelectionContainer {
                    Text(
                        password,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { password = pw16() }) { Text("Generate new") }
                OutlinedButton(
                    onClick = {
                        clipboard?.setPrimaryClip(
                            android.content.ClipData.newPlainText("Apex", password)
                        )
                    }
                ) {
                    Text("Copy")
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        ToolCard("UUID generator", initiallyExpanded = false) {
            SelectionContainer {
                Text(
                    uuid,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { uuid = UUID.randomUUID().toString() }) {
                    Text("Generate new")
                }
                OutlinedButton(
                    onClick = {
                        clipboard?.setPrimaryClip(
                            android.content.ClipData.newPlainText("Apex", uuid)
                        )
                    },
                    enabled = uuid.isNotEmpty()
                ) {
                    Text("Copy")
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun CalculatorTool() {
    var expression by remember { mutableStateOf("") }
    var resultText by remember { mutableStateOf("") }
    var resultError by remember { mutableStateOf(false) }
    val keys = listOf(
        listOf("C", "(", ")", "/"),
        listOf("7", "8", "9", "*"),
        listOf("4", "5", "6", "-"),
        listOf("1", "2", "3", "+"),
        listOf("0", ".", "%", "=")
    )
    ToolCard("Calculator", initiallyExpanded = false) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(14.dp)) {
                Text(
                    expression.ifBlank { "0" },
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2
                )
                if (resultText.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        resultText,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (resultError) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        keys.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { key ->
                    Surface(
                        onClick = {
                            when (key) {
                                "C" -> {
                                    expression = ""
                                    resultText = ""
                                    resultError = false
                                }
                                "=" -> {
                                    runCatching {
                                        val value = CalculatorEngine.evaluate(expression)
                                        if (value == value.toLong().toDouble()) {
                                            value.toLong().toString()
                                        } else {
                                            value.toString()
                                        }
                                    }.onSuccess {
                                        resultText = it
                                        resultError = false
                                    }.onFailure {
                                        resultText = "Error: ${it.message}"
                                        resultError = true
                                    }
                                }
                                else -> {
                                    resultText = ""
                                    resultError = false
                                    expression += key
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = if (key == "=") {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                key,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeResult(
    label: String,
    value: String,
    clipboard: android.content.ClipboardManager?
) {
    Column {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall
        )
        Spacer(Modifier.height(4.dp))
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            SelectionContainer {
                Text(
                    value,
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(
            onClick = {
                clipboard?.setPrimaryClip(
                    android.content.ClipData.newPlainText("Apex", value)
                )
            }
        ) {
            Text("Copy $label")
        }
    }
}

/** 16-character random password from SecureRandom (on-device only). */
private fun pw16(): String {
    val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#%^&*-_=+"
    val random = java.security.SecureRandom()
    return buildString(16) {
        repeat(16) { append(alphabet[random.nextInt(alphabet.length)]) }
    }
}

