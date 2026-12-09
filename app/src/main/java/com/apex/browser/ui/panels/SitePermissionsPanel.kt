package com.apex.browser.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.EmptyState
import com.apex.browser.ui.components.PanelScaffold
import com.apex.browser.ui.theme.ApexSemanticColors
import org.mozilla.geckoview.GeckoSession
import java.net.URI

@Composable
fun SitePermissionsPanel(viewModel: MainViewModel, onClose: () -> Unit) {
    LaunchedEffect(Unit) { viewModel.refreshSitePermissions() }

    PanelScaffold(
        title = "Site permissions",
        onClose = onClose,
        actions = {
            IconButton(
                onClick = { viewModel.refreshSitePermissions() },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Default.Refresh, "Refresh site permissions", tint = MaterialTheme.colorScheme.onSurface)
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
            Text(
                "Choices stored for each website and permission. Allow lets the site " +
                    "use it, Ask prompts each time, and Deny blocks it.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(12.dp))

            if (viewModel.sitePermissionList.isEmpty()) {
                EmptyState("No site permissions stored yet. Sites that ask for location, notifications or storage will appear here.")
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Stable identity from the storage key (uri + permission
                    // type): ContentPermission objects are recreated on every
                    // refresh, so hashCode() keys changed identity (and could
                    // collide) between refreshes, resetting row state.
                    items(
                        viewModel.sitePermissionList,
                        key = { "${it.uri}|${it.permission}" }
                    ) { permission ->
                        val host = runCatching { URI(permission.uri).host }.getOrNull()
                            ?: permission.uri
                        val label = permissionLabel(permission.permission)

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    host,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    label,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    PermissionOption(
                                        label = "Allow",
                                        semanticsLabel = "$label for $host",
                                        selected = permission.value ==
                                            GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW,
                                        selectedContainer = MaterialTheme.colorScheme.primaryContainer,
                                        selectedContent = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            viewModel.setSitePermission(
                                                permission,
                                                GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                                            )
                                        }
                                    )
                                    PermissionOption(
                                        label = "Ask",
                                        semanticsLabel = "$label for $host",
                                        selected = permission.value ==
                                            GeckoSession.PermissionDelegate.ContentPermission.VALUE_PROMPT,
                                        selectedContainer = MaterialTheme.colorScheme.secondaryContainer,
                                        selectedContent = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            viewModel.setSitePermission(
                                                permission,
                                                GeckoSession.PermissionDelegate.ContentPermission.VALUE_PROMPT
                                            )
                                        }
                                    )
                                    PermissionOption(
                                        label = "Deny",
                                        semanticsLabel = "$label for $host",
                                        selected = permission.value ==
                                            GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY,
                                        selectedContainer = MaterialTheme.colorScheme.errorContainer,
                                        selectedContent = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            viewModel.setSitePermission(
                                                permission,
                                                GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun permissionLabel(type: Int): String = when (type) {
    GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> "Location"
    GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION -> "Notifications"
    GeckoSession.PermissionDelegate.PERMISSION_PERSISTENT_STORAGE -> "Offline storage"
    GeckoSession.PermissionDelegate.PERMISSION_TRACKING -> "Tracking"
    GeckoSession.PermissionDelegate.PERMISSION_STORAGE_ACCESS -> "Third-party storage"
    GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS -> "DRM media"
    // No raw constant numbers in the UI; unmapped Gecko types read plainly.
    else -> "Other permission"
}

@Composable
private fun PermissionOption(
    label: String,
    semanticsLabel: String,
    selected: Boolean,
    selectedContainer: Color,
    selectedContent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .height(48.dp)
            .semantics(mergeDescendants = true) {
                contentDescription =
                    "$label — $semanticsLabel${if (selected) ", currently selected" else ""}"
            },
        shape = RoundedCornerShape(12.dp),
        color = if (selected) selectedContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                label,
                color = if (selected) selectedContent else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
        }
    }
}
