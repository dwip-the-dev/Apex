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
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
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
    var b64Input by remember { mutableStateOf("") }
    var b64Output by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current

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
            .verticalScroll(rememberScrollState())
    ) {
        InternalHeader("Tools", "apex://tools · small utilities that run entirely on your device")
        torCard()
        ToolCard("PDF editor") {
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
                placeholder = { Text("https://example.com/file.pdf") },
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
        ToolCard("JSON formatter") {
            OutlinedTextField(
                value = jsonInput,
                onValueChange = { jsonInput = it },
                modifier = Modifier.fillMaxWidth().height(110.dp),
                label = { Text("JSON") }
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        jsonOutput = runCatching {
                            JsonTools.format(jsonInput)
                        }.getOrElse { "Invalid JSON: ${it.message}" }
                    },
                    enabled = jsonInput.isNotBlank()
                ) {
                    Text("Format")
                }
                OutlinedButton(
                    onClick = {
                        jsonOutput = runCatching {
                            JsonTools.minify(jsonInput)
                        }.getOrElse { "Invalid JSON: ${it.message}" }
                    },
                    enabled = jsonInput.isNotBlank()
                ) {
                    Text("Minify")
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
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        ToolCard("Base64") {
            OutlinedTextField(
                value = b64Input,
                onValueChange = { b64Input = it },
                modifier = Modifier.fillMaxWidth().height(90.dp),
                label = { Text("Text") }
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        b64Output = Base64.encodeToString(
                            b64Input.toByteArray(Charsets.UTF_8),
                            Base64.NO_WRAP
                        )
                    },
                    enabled = b64Input.isNotEmpty()
                ) {
                    Text("Encode")
                }
                OutlinedButton(
                    onClick = {
                        b64Output = runCatching {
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
                        }.getOrElse { "Invalid Base64: ${it.message}" }
                    },
                    enabled = b64Input.isNotEmpty()
                ) {
                    Text("Decode")
                }
                OutlinedButton(
                    onClick = { clipboard.setText(AnnotatedString(b64Output)) },
                    enabled = b64Output.isNotEmpty()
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
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        ToolCard("UUID generator") {
            var uuid by remember { mutableStateOf(UUID.randomUUID().toString()) }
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
                    onClick = { clipboard.setText(AnnotatedString(uuid)) },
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
    val keys = listOf(
        listOf("C", "(", ")", "/"),
        listOf("7", "8", "9", "*"),
        listOf("4", "5", "6", "-"),
        listOf("1", "2", "3", "+"),
        listOf("0", ".", "%", "=")
    )
    ToolCard("Calculator") {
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
                    Spacer(Modifier.height(4.dp))
                    Text(
                        resultText,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        keys.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                row.forEach { key ->
                    Surface(
                        onClick = {
                            when (key) {
                                "C" -> {
                                    expression = ""
                                    resultText = ""
                                }
                                "=" -> {
                                    resultText = runCatching {
                                        val value = CalculatorEngine.evaluate(expression)
                                        if (value == value.toLong().toDouble()) {
                                            value.toLong().toString()
                                        } else {
                                            value.toString()
                                        }
                                    }.getOrElse { "Error: ${it.message}" }
                                }
                                else -> {
                                    resultText = ""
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

