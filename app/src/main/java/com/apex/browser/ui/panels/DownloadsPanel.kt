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
    val activeCount = downloads.count { entry ->
        entry.status == ApexDownloadManager.STATUS_QUEUED ||
            entry.status == ApexDownloadManager.STATUS_DOWNLOADING
    }
    val pausedCount = downloads.count { entry ->
        entry.status == ApexDownloadManager.STATUS_PAUSED
    }

    PanelScaffold(title = "Downloads", onClose = onClose) {
        if (downloads.isEmpty()) {
            EmptyState("No downloads yet")
        } else {
            if (activeCount > 0) {
                Text(
                    if (activeCount == 1) "1 download in progress" else "$activeCount downloads in progress",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            if (pausedCount > 0) {
                Text(
                    if (pausedCount == 1) "1 paused download" else "$pausedCount paused downloads",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
            }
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
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onEditPdf: () -> Unit = {}
) {
    val status = entry.status
    val isActive = status == ApexDownloadManager.STATUS_QUEUED ||
        status == ApexDownloadManager.STATUS_DOWNLOADING ||
        status == ApexDownloadManager.STATUS_PAUSED
    val percent = ApexDownloadManager.percentOf(entry.downloadedBytes, entry.totalBytes)
    val host = runCatching { android.net.Uri.parse(entry.url).host.orEmpty() }.getOrNull().orEmpty()

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        entry.fileName,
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
                IconButton(onClick = onRemove, modifier = Modifier.size(44.dp)) {
                    Icon(
                        Icons.Default.Delete,
                        "Delete file",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            if (isActive) {
                val progressModifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                if (percent >= 0) {
                    LinearProgressIndicator(
                        progress = { percent / 100f },
                        modifier = progressModifier
                    )
                } else {
                    LinearProgressIndicator(modifier = progressModifier)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    ApexDownloadManager.progressText(entry),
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (status) {
                    ApexDownloadManager.STATUS_COMPLETED -> {
                        TextButton(onClick = onOpen) {
                            Text("Open")
                        }
                        if (entry.mimeType?.contains("pdf", ignoreCase = true) == true ||
                            entry.fileName.endsWith(".pdf", ignoreCase = true)
                        ) {
                            TextButton(onClick = onEditPdf) {
                                Text("Edit")
                            }
                        }
                    }
                    ApexDownloadManager.STATUS_FAILED,
                    ApexDownloadManager.STATUS_CANCELLED -> TextButton(onClick = onRetry) {
                        Text("Retry")
                    }
                    ApexDownloadManager.STATUS_QUEUED,
                    ApexDownloadManager.STATUS_DOWNLOADING,
                    ApexDownloadManager.STATUS_PAUSED -> TextButton(onClick = onCancel) {
                        Text("Cancel")
                    }
                }
                Spacer(Modifier.weight(1f))
                if (isActive && percent >= 0) {
                    Text(
                        "$percent%",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else if (status == ApexDownloadManager.STATUS_COMPLETED && entry.totalBytes > 0) {
                    Text(
                        ApexDownloadManager.formatBytes(entry.downloadedBytes),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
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
