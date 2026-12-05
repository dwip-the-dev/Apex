package com.apex.browser.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apex.browser.data.local.DownloadEntity
import com.apex.browser.data.local.DownloadStatus
import com.apex.browser.ui.theme.ApexSemanticColors
import com.apex.browser.ui.theme.ApexTheme
import java.text.DecimalFormat

@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    downloads: List<DownloadEntity> = emptyList(),
    onDownloadClick: (DownloadEntity) -> Unit = {},
    onPauseResume: (DownloadEntity) -> Unit = {},
    onCancel: (DownloadEntity) -> Unit = {},
    onRetry: (DownloadEntity) -> Unit = {},
    onDelete: (DownloadEntity) -> Unit = {},
    onOpenFile: (DownloadEntity) -> Unit = {},
    onClearCompleted: () -> Unit = {}
) {
    val context = LocalContext.current
    var showClearDialog by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(DownloadFilter.ALL) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.material3.IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                }
                Text(text = "Downloads", style = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth())
                IconButton(onClick = { /* Show filter menu */ }) {
                    Icon(Icons.Default.FilterList, contentDescription = "Filter")
                }
                IconButton(onClick = { showClearDialog = true }) {
                    Icon(Icons.Default.Delete, contentDescription = "Clear completed")
                }
            }

            // Filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DownloadFilter.values().forEach { f ->
                    val isSelected = filter == f
                    androidx.compose.material3.FilterChip(
                        selected = isSelected,
                        onClick = { filter = f },
                        label = { Text(text = f.label) },
                        colors = androidx.compose.material3.FilterChipDefaults.colors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            unselectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            unselectedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }

            // Downloads list
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 100.dp)
            ) {
                val filteredDownloads = downloads.filter { d ->
                    when (filter) {
                        DownloadFilter.ALL -> true
                        DownloadFilter.ACTIVE -> d.isActive()
                        DownloadFilter.COMPLETED -> d.isComplete()
                        DownloadFilter.FAILED -> d.hasError()
                    }
                }.sortedByDescending { it.startTime }

                if (filteredDownloads.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.FileDownload, contentDescription = "", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(48.dp))
                                androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))
                                Text(text = "No downloads", style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                            }
                        }
                    }
                }

                items(filteredDownloads) { download ->
                    item {
                        DownloadItem(
                            download = download,
                            onClick = { onDownloadClick(download) },
                            onPauseResume = { onPauseResume(download) },
                            onCancel = { onCancel(download) },
                            onRetry = { onRetry(download) },
                            onDelete = { onDelete(download) },
                            onOpenFile = { onOpenFile(download) }
                        )
                    }
                }
            }
        }
    }

    // Clear completed dialog
    if (showClearDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(text = "Clear completed downloads") },
            text = { Text(text = "Remove all completed and failed downloads from the list? Files will not be deleted.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { onClearCompleted(); showClearDialog = false }) {
                    Text(text = "Clear")
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showClearDialog = false }) {
                    Text(text = "Cancel")
                }
            }
        )
    }
}

@Composable
fun DownloadItem(
    download: DownloadEntity,
    onClick: () -> Unit,
    onPauseResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    onOpenFile: () -> Unit
) {
    val status = download.status
    val progress = download.getProgress()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(40.dp)
                            .background(
                                when (status) {
                                    DownloadStatus.DOWNLOADING -> ApexSemanticColors.downloadProgress.copy(alpha = 0.15f)
                                    DownloadStatus.COMPLETED -> ApexSemanticColors.success.copy(alpha = 0.15f)
                                    DownloadStatus.FAILED -> ApexSemanticColors.error.copy(alpha = 0.15f)
                                    DownloadStatus.PAUSED -> ApexSemanticColors.warning.copy(alpha = 0.15f)
                                    else -> MaterialTheme.colorScheme.surfaceContainer
                                },
                                androidx.compose.foundation.shape.RoundedCornerShape(10.dp)
                            )
                    ) {
                        Icon(
                            imageVector = when (status) {
                                DownloadStatus.DOWNLOADING -> Icons.Default.FileDownload
                                DownloadStatus.COMPLETED -> Icons.Default.CheckCircle
                                DownloadStatus.FAILED -> Icons.Default.Error
                                DownloadStatus.PAUSED -> Icons.Default.Pause
                                else -> Icons.Default.FileDownload
                            },
                            contentDescription = "",
                            tint = when (status) {
                                DownloadStatus.DOWNLOADING -> ApexSemanticColors.downloadProgress
                                DownloadStatus.COMPLETED -> ApexSemanticColors.success
                                DownloadStatus.FAILED -> ApexSemanticColors.error
                                DownloadStatus.PAUSED -> ApexSemanticColors.warning
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.fillMaxSize().padding(8.dp)
                        )
                    }
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = download.suggestedFilename, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.TextOverflow.Ellipsis)
                        Text(text = download.url, style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant), maxLines = 1, overflow = androidx.compose.ui.text.TextOverflow.Ellipsis)
                    }
                }

                // Status text
                Text(
                    text = when (status) {
                        DownloadStatus.DOWNLOADING -> "${formatPercent(progress)} • ${formatBytes(download.currentBytes)} / ${formatBytes(download.totalBytes)}"
                        DownloadStatus.COMPLETED -> "Completed • ${formatBytes(download.totalBytes)}"
                        DownloadStatus.FAILED -> "Failed"
                        DownloadStatus.PAUSED -> "Paused • ${formatPercent(progress)}"
                        DownloadStatus.CANCELLED -> "Cancelled"
                        else -> "Pending"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }

            // Progress bar
            if (status == DownloadStatus.DOWNLOADING || status == DownloadStatus.PAUSED) {
                LinearProgressIndicator(
                    progress = progress,
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = ApexSemanticColors.downloadProgress,
                    trackColor = ApexSemanticColors.downloadProgress.copy(alpha = 0.2f)
                )
            }

            // Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (status) {
                    DownloadStatus.DOWNLOADING -> {
                        IconButton(onClick = onPauseResume) {
                            Icon(Icons.Default.Pause, contentDescription = "Pause", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    DownloadStatus.PAUSED -> {
                        IconButton(onClick = onPauseResume) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Resume", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    DownloadStatus.FAILED -> {
                        IconButton(onClick = onRetry) {
                            Icon(Icons.Default.Refresh, contentDescription = "Retry", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        IconButton(onClick = onOpenFile) {
                            Icon(Icons.Default.OpenInNew, contentDescription = "Open file", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove from list", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    else -> {
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

enum class DownloadFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    COMPLETED("Completed"),
    FAILED("Failed")
}

private fun formatPercent(value: Float): String {
    return "${(value * 100).toInt()}%"
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes < 0 -> "Unknown"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
        bytes < 1024 * 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format("%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }
}