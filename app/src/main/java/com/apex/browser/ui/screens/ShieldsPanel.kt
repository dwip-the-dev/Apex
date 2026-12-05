package com.apex.browser.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdUnits
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Https
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apex.browser.data.local.SiteSettingsEntity
import com.apex.browser.shields.ShieldsManager
import com.apex.browser.shields.ShieldsMode
import com.apex.browser.shields.ShieldsStatus
import com.apex.browser.shields.SiteShieldsSettings
import com.apex.browser.ui.theme.ApexSemanticColors
import com.apex.browser.ui.theme.ApexTheme

@Composable
fun ShieldsPanel(
    shieldsStatus: ShieldsStatus,
    siteSettings: SiteShieldsSettings?,
    onDismiss: () -> Unit,
    onSettingsChanged: (SiteShieldsSettings) -> Unit,
    onOpenSettings: () -> Unit
) {
    var expandedCategories by remember { mutableStateOf(mapOf<String, Boolean>()) }
    var shieldsUp by remember { mutableStateOf(shieldsStatus.shieldsUp) }
    var currentMode by remember { mutableStateOf(shieldsStatus.mode) }

    // Update from props
    androidx.compose.runtime.LaunchedEffect(shieldsStatus) {
        shieldsUp = shieldsStatus.shieldsUp
        currentMode = shieldsStatus.mode
    }

    val settings = siteSettings ?: SiteShieldsSettings()

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 32.dp)
        ) {
            // Handle bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .padding(top = 8.dp)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(40.dp)
                        .height(4.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(2.dp))
                )
            }

            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .background(
                                if (shieldsUp) ApexSemanticColors.shieldsUp.copy(alpha = 0.15f)
                                else ApexSemanticColors.shieldsDown.copy(alpha = 0.15f),
                                RoundedCornerShape(16.dp)
                            )
                    ) {
                        Icon(
                            imageVector = if (shieldsUp) Icons.Default.Shield else Icons.Default.ShieldOff,
                            contentDescription = "",
                            tint = if (shieldsUp) ApexSemanticColors.shieldsUp else ApexSemanticColors.shieldsDown,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp)
                        )
                    }
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(
                            text = if (shieldsUp) "Shields Up" else "Shields Down",
                            style = MaterialTheme.typography.titleLarge.copy(
                                color = if (shieldsUp) ApexSemanticColors.shieldsUp else ApexSemanticColors.shieldsDown
                            )
                        )
                        Text(
                            text = "${shieldsStatus.blockedRequests} requests blocked • ${shieldsStatus.blockedTrackers} trackers • ${shieldsStatus.blockedAds} ads",
                            style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                    }
                }

                // Master toggle
                Switch(
                    checked = shieldsUp,
                    onCheckedChange = { newValue ->
                        shieldsUp = newValue
                        val newSettings = settings.copy(shieldsDisabled = !newValue)
                        onSettingsChanged(newSettings)
                    },
                    colors = androidx.compose.material3.SwitchDefaults.colors(
                        checkedThumbColor = if (shieldsUp) ApexSemanticColors.shieldsUp else ApexSemanticColors.shieldsDown,
                        checkedTrackColor = if (shieldsUp) ApexSemanticColors.shieldsUp.copy(alpha = 0.3f) else ApexSemanticColors.shieldsDown.copy(alpha = 0.3f)
                    )
                )
            }

            // Mode selector
            ShieldsModeSelector(
                currentMode = currentMode,
                onModeChanged = { mode ->
                    currentMode = mode
                    // Update settings based on mode
                }
            )

            // Protection categories
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ProtectionCategoryRow(
                    icon = Icons.Default.TrackChanges,
                    title = "Trackers",
                    subtitle = "${shieldsStatus.blockedTrackers} blocked",
                    enabled = settings.trackerProtection,
                    onToggle = { enabled ->
                        onSettingsChanged(settings.copy(trackerProtection = enabled))
                    },
                    isExpanded = expandedCategories["trackers"] ?: false,
                    onExpandClick = {
                        expandedCategories = expandedCategories + ("trackers" to !(expandedCategories["trackers"] ?: false))
                    },
                    children = {
                        ProtectionDetailItem("Third-party trackers", true)
                        ProtectionDetailItem("Analytics scripts", true)
                        ProtectionDetailItem("Social media trackers", settings.trackerProtection)
                    }
                )

                ProtectionCategoryRow(
                    icon = Icons.Default.AdUnits,
                    title = "Ads & Pop-ups",
                    subtitle = "${shieldsStatus.blockedAds} blocked",
                    enabled = settings.trackerProtection, // Ads are part of tracker protection in standard mode
                    onToggle = { enabled ->
                        // Ads blocking tied to tracker protection in standard mode
                    },
                    isExpanded = expandedCategories["ads"] ?: false,
                    onExpandClick = {
                        expandedCategories = expandedCategories + ("ads" to !(expandedCategories["ads"] ?: false))
                    },
                    children = {
                        ProtectionDetailItem("Banner ads", true)
                        ProtectionDetailItem("Pop-up ads", true)
                        ProtectionDetailItem("Video ads", true)
                    }
                )

                ProtectionCategoryRow(
                    icon = Icons.Default.Cookie,
                    title = "Cookies",
                    subtitle = if (settings.cookieProtection) "Third-party blocked" else "Allowed",
                    enabled = settings.cookieProtection,
                    onToggle = { enabled ->
                        onSettingsChanged(settings.copy(cookieProtection = enabled))
                    },
                    isExpanded = expandedCategories["cookies"] ?: false,
                    onExpandClick = {
                        expandedCategories = expandedCategories + ("cookies" to !(expandedCategories["cookies"] ?: false))
                    },
                    children = {
                        ProtectionDetailItem("Third-party cookies", settings.cookieProtection)
                        ProtectionDetailItem("Cross-site tracking cookies", settings.cookieProtection)
                        ProtectionDetailItem("First-party cookies", true)
                    }
                )

                ProtectionCategoryRow(
                    icon = Icons.Default.Fingerprint,
                    title = "Fingerprinting",
                    subtitle = if (settings.fingerprintingProtection) "Protected" else "Disabled",
                    enabled = settings.fingerprintingProtection,
                    onToggle = { enabled ->
                        onSettingsChanged(settings.copy(fingerprintingProtection = enabled))
                    },
                    isExpanded = expandedCategories["fingerprinting"] ?: false,
                    onExpandClick = {
                        expandedCategories = expandedCategories + ("fingerprinting" to !(expandedCategories["fingerprinting"] ?: false))
                    },
                    children = {
                        ProtectionDetailItem("Canvas fingerprinting", settings.fingerprintingProtection)
                        ProtectionDetailItem("WebGL fingerprinting", settings.fingerprintingProtection)
                        ProtectionDetailItem("Audio fingerprinting", settings.fingerprintingProtection)
                        ProtectionDetailItem("Font enumeration", settings.fingerprintingProtection)
                    }
                )

                ProtectionCategoryRow(
                    icon = Icons.Default.Https,
                    title = "HTTPS Upgrades",
                    subtitle = "${shieldsStatus.httpsUpgrades} upgraded",
                    enabled = settings.httpsOnly,
                    onToggle = { enabled ->
                        onSettingsChanged(settings.copy(httpsOnly = enabled))
                    },
                    isExpanded = expandedCategories["https"] ?: false,
                    onExpandClick = {
                        expandedCategories = expandedCategories + ("https" to !(expandedCategories["https"] ?: false))
                    },
                    children = {
                        ProtectionDetailItem("Auto-upgrade HTTP to HTTPS", settings.httpsOnly)
                        ProtectionDetailItem("Strict HTTPS-only mode", settings.httpsOnly)
                    }
                )
            }

            // Site controls
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(text = "Site controls", style = MaterialTheme.typography.titleMedium)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // JavaScript toggle
                            ExpandedCard(
                                icon = Icons.Default.Code,
                                title = "JavaScript",
                                subtitle = if (settings.javaScriptEnabled) "Allowed" else "Blocked",
                                enabled = settings.javaScriptEnabled,
                                onToggle = { enabled ->
                                    onSettingsChanged(settings.copy(javaScriptEnabled = enabled))
                                }
                            )

                            // Pop-ups toggle
                            ExpandedCard(
                                icon = Icons.Default.PopupWindow,
                                title = "Pop-ups",
                                subtitle = if (settings.popupsAllowed) "Allowed" else "Blocked",
                                enabled = settings.popupsAllowed,
                                onToggle = { enabled ->
                                    onSettingsChanged(settings.copy(popupsAllowed = enabled))
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Auto-play toggle
                            ExpandedCard(
                                icon = Icons.Default.PlayArrow,
                                title = "Auto-play",
                                subtitle = if (settings.autoplayAllowed) "Allowed" else "Blocked",
                                enabled = settings.autoplayAllowed,
                                onToggle = { enabled ->
                                    onSettingsChanged(settings.copy(autoplayAllowed = enabled))
                                }
                            )

                            // Desktop site toggle
                            ExpandedCard(
                                icon = Icons.Default.Computer,
                                title = "Desktop site",
                                subtitle = if (settings.desktopSiteRequested) "On" else "Off",
                                enabled = settings.desktopSiteRequested,
                                onToggle = { enabled ->
                                    onSettingsChanged(settings.copy(desktopSiteRequested = enabled))
                                }
                            )
                        }
                    }
                )
            }

            // Actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                androidx.compose.material3.OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                ) {
                    Text(text = "Shields settings")
                }
                androidx.compose.material3.FilledButton(
                    onClick = { /* Reset site permissions */ },
                    modifier = Modifier.fillMaxWidth().weight(1f)
                ) {
                    Text(text = "Reset permissions")
                }
            }
        }
    }
}

@Composable
fun ShieldsModeSelector(
    currentMode: ShieldsMode,
    onModeChanged: (ShieldsMode) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(
            ShieldsMode.STANDARD to "Standard",
            ShieldsMode.STRICT to "Strict",
            ShieldsMode.CUSTOM to "Custom"
        ).forEach { (mode, label) ->
            val isSelected = currentMode == mode
            androidx.compose.material3.FilterChip(
                selected = isSelected,
                onClick = { onModeChanged(mode) },
                label = { Text(text = label) },
                modifier = Modifier.fillMaxWidth().weight(1f),
                colors = androidx.compose.material3.FilterChipDefaults.colors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    unselectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unselectedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}

@Composable
fun ProtectionCategoryRow(
    icon: androidx.compose.material.icons.filled.ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    isExpanded: Boolean,
    onExpandClick: () -> Unit,
    children: @Composable () -> Unit
) {
    var expanded by remember { mutableStateOf(isExpanded) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(200, 0, spring(dampingRatio = 1f, stiffness = 1000f))),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(text = title, style = MaterialTheme.typography.bodyLarge)
                        Text(text = subtitle, style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(
                        checked = enabled,
                        onCheckedChange = onToggle,
                        enabled = true
                    )
                    IconButton(onClick = onExpandClick) {
                        Icon(
                            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (expanded) "Collapse" else "Expand",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, start = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    children()
                }
            }
        }
    }
}

@Composable
fun ProtectionDetailItem(
    title: String,
    blocked: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (blocked) Icons.Default.CheckCircle else Icons.Default.Close,
            contentDescription = if (blocked) "Blocked" else "Allowed",
            tint = if (blocked) ApexSemanticColors.success else ApexSemanticColors.error,
            modifier = Modifier.size(16.dp)
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(8.dp))
        Text(text = title, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun ExpandedCard(
    icon: androidx.compose.material.icons.filled.ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().weight(1f),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(text = title, style = MaterialTheme.typography.labelMedium)
                        Text(text = subtitle, style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                    }
                }
                Switch(checked = enabled, onCheckedChange = onToggle)
            }
        }
    }
}