package com.apex.browser.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.components.EmptyState
import com.apex.browser.ui.components.PanelScaffold
import com.apex.browser.ui.glass.apexBackdrop
import com.apex.browser.ui.glass.apexGlass
import com.apex.browser.ui.theme.ApexSemanticColors
import org.mozilla.geckoview.GeckoSession
import java.net.URI

@Composable
fun SitePermissionsPanel(viewModel: MainViewModel, onClose: () -> Unit) {
    val backdrop = apexBackdrop()
    val tint = Color(0x20FFFFFF)

    LaunchedEffect(Unit) { viewModel.refreshSitePermissions() }

    PanelScaffold(
        title = "Site permissions",
        onClose = onClose,
        actions = {
            IconButton(onClick = { viewModel.refreshSitePermissions() }) {
                Icon(Icons.Default.Refresh, "Refresh", tint = Color.White)
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
            Text(
                "Permissions you granted to websites. Revoke anything you no longer trust.",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 12.sp
            )
            Spacer(Modifier.height(12.dp))

            if (viewModel.sitePermissionList.isEmpty()) {
                EmptyState("No site permissions stored")
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(viewModel.sitePermissionList, key = { it.hashCode() }) { permission ->
                        val host = runCatching { URI(permission.uri).host }.getOrNull()
                            ?: permission.uri
                        val label = permissionLabel(permission.permission)
                        val allowed = permission.value ==
                            GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .apexGlass(backdrop, RoundedCornerShape(18.dp), tint),
                            shape = RoundedCornerShape(18.dp),
                            color = Color.Transparent
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        host,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        label,
                                        color = if (allowed) Color(0xFF4ADE80)
                                        else Color(0xFFCF6679),
                                        fontSize = 11.sp
                                    )
                                }
                                TextButton(onClick = {
                                    viewModel.setSitePermission(
                                        permission,
                                        GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                                    )
                                }) {
                                    Text("Deny", color = Color.White)
                                }
                                IconButton(onClick = {
                                    viewModel.setSitePermission(
                                        permission,
                                        GeckoSession.PermissionDelegate.ContentPermission.VALUE_PROMPT
                                    )
                                }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        "Revoke",
                                        tint = ApexSemanticColors.shieldsDown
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
    GeckoSession.PermissionDelegate.PERMISSION_NOTIFICATION -> "Notifications"
    GeckoSession.PermissionDelegate.PERMISSION_PERSISTENT_STORAGE -> "Offline storage"
    GeckoSession.PermissionDelegate.PERMISSION_CAMERA -> "Camera"
    GeckoSession.PermissionDelegate.PERMISSION_MICROPHONE -> "Microphone"
    GeckoSession.PermissionDelegate.PERMISSION_TRACKING -> "Tracking"
    GeckoSession.PermissionDelegate.PERMISSION_STORAGE_ACCESS -> "Third-party storage"
    GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS -> "DRM media"
    else -> "Permission $type"
}

