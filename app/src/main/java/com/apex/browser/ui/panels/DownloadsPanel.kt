package com.apex.browser.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.apex.browser.data.DownloadEntry
import com.apex.browser.download.ApexDownloadManager
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.EmptyState
import com.apex.browser.ui.components.PanelScaffold

@Composable
fun DownloadsPanel(viewModel: MainViewModel, onClose: () -> Unit) {
    val downloads by viewModel.downloadsList.collectAsState()
    val downloadingCount = downloads.count { entry ->
        entry.status == ApexDownloadManager.STATUS_DOWNLOADING
    }
    val queuedCount = downloads.count { entry ->
        entry.status == ApexDownloadManager.STATUS_QUEUED
    }
    val pausedCount = downloads.count { entry ->
        entry.status == ApexDownloadManager.STATUS_PAUSED
    }
    val completedCount = downloads.count { entry ->
        entry.status == ApexDownloadManager.STATUS_COMPLETED
    }
    val summaryParts = buildList {
        if (downloadingCount > 0) {
            add(if (downloadingCount == 1) "1 downloading" else "$downloadingCount downloading")
        }
        if (queuedCount > 0) {
            add(if (queuedCount == 1) "1 queued" else "$queuedCount queued")
        }
        if (pausedCount > 0) {
            add(if (pausedCount == 1) "1 paused" else "$pausedCount paused")
        }
        if (completedCount > 0) {
            add(if (completedCount == 1) "1 completed" else "$completedCount completed")
        }
    }

    PanelScaffold(title = "Downloads", onClose = onClose) {
        if (downloads.isEmpty()) {
            EmptyState("No downloads yet. Files you download will appear here.")
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (summaryParts.isNotEmpty()) {
                    Text(
                        summaryParts.joinToString(" · "),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f).padding(bottom = 4.dp)
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (completedCount > 0) {
                    TextButton(onClick = { viewModel.clearCompletedDownloads() }) {
                        Text("Clear completed")
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(downloads, key = { it.id }) { entry ->
                    DownloadRow(
                        entry = entry,
                        onOpen = { viewModel.openDownload(entry) },
                        onCancel = { viewModel.cancelDownload(entry) },
                        onRetry = { viewModel.retryDownload(entry) },
                        onRemove = { viewModel.removeDownload(entry) },
                        onEditPdf = { viewModel.openPdfEditorForDownload(entry) }
                    )
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}

@Composable
private fun DownloadRow(
    entry: DownloadEntry,
    onOpen: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Boolean,
    onRemove: () -> Unit,
    onEditPdf: () -> Unit = {}
) {
    val status = entry.status
    val isActive = status == ApexDownloadManager.STATUS_QUEUED ||
        status == ApexDownloadManager.STATUS_DOWNLOADING ||
        status == ApexDownloadManager.STATUS_PAUSED
    // Determinate only for a known total that has not been over-reported.
    // Unknown-size downloads are indeterminate, and a paused download with
    // an unknown size shows no moving bar (it is not progressing).
    val hasKnownTotal = entry.totalBytes > 0L
    val hasUsableProgress = entry.downloadedBytes >= 0L &&
        (!hasKnownTotal || entry.downloadedBytes <= entry.totalBytes)
    val determinate = hasKnownTotal && hasUsableProgress
    val percent = if (determinate) {
        ApexDownloadManager.percentOf(entry.downloadedBytes, entry.totalBytes).coerceIn(0, 100)
    } else {
        -1
    }
    val showProgressBar = determinate ||
        (status != ApexDownloadManager.STATUS_PAUSED && isActive)
    val host = runCatching { android.net.Uri.parse(entry.url).host.orEmpty() }.getOrNull().orEmpty()
    val displayName = entry.fileName.ifBlank { host.ifBlank { "Download" } }
    val isCompleted = status == ApexDownloadManager.STATUS_COMPLETED
    var showDeleteConfirm by remember { mutableStateOf(false) }
    // One retry tap per row: retry enqueues a new download asynchronously and
    // this failed/cancelled row stays on screen until the flows update, so
    // rapid repeat taps used to stack duplicate downloads of the same file.
    // Keyed by entry id so a reused row composition starts enabled.
    var retryStarted by remember(entry.id) { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        displayName,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        host.ifBlank { entry.url },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                // ApexDownloadManager.remove() deletes the local/system file
                // (deleteLocal + manager.remove), so completed downloads really
                // delete the file; other statuses remove the entry/partial file.
                IconButton(
                    onClick = {
                        if (isCompleted) {
                            showDeleteConfirm = true
                        } else {
                            onRemove()
                        }
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        Icons.Default.Delete,
                        if (isCompleted) "Delete file" else "Remove download",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            if (isActive) {
                if (showProgressBar) {
                    val progressModifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                    if (determinate) {
                        LinearProgressIndicator(
                            progress = { percent.coerceIn(0, 100) / 100f },
                            modifier = progressModifier
                        )
                    } else {
                        LinearProgressIndicator(modifier = progressModifier)
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    activeProgressText(entry, percent, determinate),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                Text(
                    statusText(entry),
                    color = if (status == ApexDownloadManager.STATUS_FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (status) {
                    ApexDownloadManager.STATUS_COMPLETED -> {
                        TextButton(onClick = onOpen, modifier = Modifier.height(48.dp)) {
                            Text("Open")
                        }
                        if (entry.mimeType?.contains("pdf", ignoreCase = true) == true ||
                            displayName.endsWith(".pdf", ignoreCase = true)
                        ) {
                            TextButton(onClick = onEditPdf, modifier = Modifier.height(48.dp)) {
                                Text("Edit")
                            }
                        }
                    }
                    ApexDownloadManager.STATUS_FAILED,
                    ApexDownloadManager.STATUS_CANCELLED -> TextButton(
                        onClick = {
                            // Only lock the button when the retry actually
                            // enqueued: a blocked retry (Tor on) keeps the
                            // row, so the button must stay usable.
                            retryStarted = onRetry()
                        },
                        enabled = !retryStarted,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Retry")
                    }
                    ApexDownloadManager.STATUS_QUEUED,
                    ApexDownloadManager.STATUS_DOWNLOADING,
                    ApexDownloadManager.STATUS_PAUSED -> TextButton(
                        onClick = onCancel,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Cancel")
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete this file?") },
            text = {
                Text(
                    "“$displayName” will be permanently deleted from this device. " +
                        "This cannot be undone."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onRemove()
                }) { Text("Delete file") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

private fun activeProgressText(entry: DownloadEntry, percent: Int, determinate: Boolean): String {
    return when (entry.status) {
        ApexDownloadManager.STATUS_QUEUED -> "Queued · Waiting to start"
        ApexDownloadManager.STATUS_PAUSED -> {
            val parts = mutableListOf("Paused")
            if (determinate) {
                parts += "$percent%"
                parts += "${ApexDownloadManager.formatBytes(entry.downloadedBytes)} of " +
                    ApexDownloadManager.formatBytes(entry.totalBytes)
            } else if (entry.downloadedBytes > 0L) {
                parts += ApexDownloadManager.formatBytes(entry.downloadedBytes)
            }
            parts.joinToString(" · ")
        }
        else -> {
            // Downloading: reuse the manager's speed/ETA formatting, but only
            // claim a percent/size pair when the total is usable (see above).
            val parts = mutableListOf("Downloading")
            if (determinate) {
                parts += "$percent%"
                parts += "${ApexDownloadManager.formatBytes(entry.downloadedBytes)} of " +
                    ApexDownloadManager.formatBytes(entry.totalBytes)
            } else if (entry.downloadedBytes > 0L) {
                parts += ApexDownloadManager.formatBytes(entry.downloadedBytes)
            }
            if (entry.speedBytesPerSec > 0L) {
                parts += "${ApexDownloadManager.formatBytes(entry.speedBytesPerSec)}/s"
            }
            if (entry.etaSeconds >= 0L && determinate) {
                val eta = ApexDownloadManager.formatEta(entry.etaSeconds)
                if (eta.isNotBlank()) parts += "$eta left"
            }
            parts.joinToString(" · ")
        }
    }
}

private fun statusText(entry: DownloadEntry): String {
    return when (entry.status) {
        ApexDownloadManager.STATUS_COMPLETED -> {
            val percent = ApexDownloadManager.percentOf(entry.downloadedBytes, entry.totalBytes)
            if (percent >= 0) {
                "Completed · $percent% · ${ApexDownloadManager.formatBytes(entry.downloadedBytes)}"
            } else {
                "Completed · ${ApexDownloadManager.formatBytes(entry.downloadedBytes)}"
            }
        }
        ApexDownloadManager.STATUS_FAILED -> "Download failed"
        ApexDownloadManager.STATUS_CANCELLED -> "Cancelled"
        else -> ApexDownloadManager.progressText(entry)
    }
}
