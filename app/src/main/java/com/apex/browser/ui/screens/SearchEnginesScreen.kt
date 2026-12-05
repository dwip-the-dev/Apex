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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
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
import com.apex.browser.data.local.SearchEngineEntity
import com.apex.browser.ui.theme.ApexTheme

@Composable
fun SearchEnginesScreen(
    onBack: () -> Unit,
    searchEngines: List<SearchEngineEntity> = emptyList(),
    onEngineClick: (SearchEngineEntity) -> Unit = {},
    onSetDefault: (SearchEngineEntity) -> Unit = {},
    onAddEngine: () -> Unit = {},
    onEditEngine: (SearchEngineEntity) -> Unit = {},
    onDeleteEngine: (SearchEngineEntity) -> Unit = {}
) {
    val context = LocalContext.current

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
                Text(text = "Search engines", style = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth())
                IconButton(onClick = onAddEngine) {
                    Icon(Icons.Default.Add, contentDescription = "Add search engine")
                }
            }

            // Search engines list
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 100.dp)
            ) {
                if (searchEngines.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.Search, contentDescription = "", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(48.dp))
                                androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))
                                Text(text = "No search engines", style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                            }
                        }
                    }
                }

                items(searchEngines) { engine ->
                    item {
                        SearchEngineItem(
                            engine = engine,
                            onClick = { onEngineClick(engine) },
                            onSetDefault = { onSetDefault(engine) },
                            onEdit = { onEditEngine(engine) },
                            onDelete = { onDeleteEngine(engine) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SearchEngineItem(
    engine: SearchEngineEntity,
    onClick: () -> Unit,
    onSetDefault: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(64.dp)
            .clickable(onClick = onClick),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Default indicator
            if (engine.isDefault) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Default",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp).padding(end = 8.dp)
                )
            } else {
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(32.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(text = engine.name, style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = "Keyword: ${engine.keyword} • ${engine.searchUrl}",
                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.TextOverflow.Ellipsis
                )
            }

            // Actions
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!engine.isDefault) {
                    IconButton(onClick = onSetDefault) {
                        Icon(Icons.Default.Check, contentDescription = "Set as default", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                if (!engine.isBuiltIn) {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                    }
                } else {
                    IconButton(onClick = { /* Built-in, can't delete */ }) {
                        Icon(Icons.Default.Lock, contentDescription = "Built-in", tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                    }
                }
            }
        }
    }
}