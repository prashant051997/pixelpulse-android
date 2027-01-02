package com.pixelpulse.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixelpulse.android.PixelPulseUiState
import com.pixelpulse.android.core.notifications.NotificationConversationGroup
import com.pixelpulse.android.core.notifications.NotificationOpenSource
import com.pixelpulse.android.core.registry.FeatureId
import com.pixelpulse.android.core.theme.PixelPulseThemeDefaults

/**
 * Pixel-native Features screen grouped into Notification intelligence, Daily experience,
 * Smart features, and Mini tools. Shows only genuinely implemented capabilities as interactive.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FeaturesScreen(
    state: PixelPulseUiState,
    onToggleFeature: (FeatureId, Boolean) -> Unit,
    onToggleNotificationIntelligence: (Boolean) -> Unit,
    onToggleSummaries: (Boolean) -> Unit,
    onToggleHideSilent: (Boolean) -> Unit,
    onTogglePackageExclusion: (String, Boolean) -> Unit,
    onOpenOriginalNotification: (String, NotificationOpenSource) -> Unit,
    onDismissNotificationGroup: (String) -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onOpenIslandPreset: (IslandPreviewPreset) -> Unit,
    onOpenAiPreferences: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = PixelPulseThemeDefaults.semanticColors
    val notifGranted = state.hasNotificationAccess
    val notifPrefs = state.notificationPreferences
    val notifEnabled = notifGranted && notifPrefs.enabled
    val knownPackages = (state.notificationGroups.map { it.packageName } + notifPrefs.excludedPackages)
        .distinct()
        .sorted()
    val appNamesByPackage = state.notificationGroups.associate { it.packageName to it.appName }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Features",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Simple controls for what PixelPulse shows and summarizes on your phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        item {
            SectionLabel("Notification intelligence")
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column {
                    FeatureToggleRow(
                        icon = Icons.Rounded.Notifications,
                        accent = if (notifEnabled) semantic.positive else MaterialTheme.colorScheme.primary,
                        title = "Smart notifications",
                        subtitle = when {
                            notifEnabled -> "Active on this device • Original notifications stay intact"
                            notifGranted -> "Off • Turn on to group and summarize alerts locally"
                            else -> "Needs notification access before turning on"
                        },
                        checked = notifEnabled,
                        onCheckedChange = onToggleNotificationIntelligence
                    )
                    if (!notifGranted) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 54.dp, end = 16.dp, bottom = 14.dp)
                        ) {
                            Button(onClick = onOpenNotificationAccess) {
                                Text("Allow notification access")
                            }
                        }
                    } else {
                        RowDivider()
                        FeatureToggleRow(
                            icon = Icons.Rounded.AutoAwesome,
                            accent = MaterialTheme.colorScheme.primary,
                            title = "On-device summaries",
                            subtitle = "Gemini Nano • ${state.nanoCapability.state.label}",
                            checked = notifPrefs.summarizationEnabled,
                            onCheckedChange = onToggleSummaries
                        )
                        RowDivider()
                        FeatureToggleRow(
                            icon = Icons.Rounded.NotificationsOff,
                            accent = MaterialTheme.colorScheme.onSurfaceVariant,
                            title = "Hide silent notifications",
                            subtitle = "Skip low-priority background alerts from the island",
                            checked = notifPrefs.hideSilentNotifications,
                            onCheckedChange = onToggleHideSilent
                        )
                    }
                }
            }
        }

        if (knownPackages.isNotEmpty()) {
            item {
                Column(modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(
                        text = "Excluded apps",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Tap an app to keep its notifications out of PixelPulse summaries.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        knownPackages.forEach { pkg ->
                            val excluded = pkg in notifPrefs.excludedPackages
                            val label = appNamesByPackage[pkg] ?: pkg.substringAfterLast('.')
                            FilterChip(
                                selected = excluded,
                                onClick = { onTogglePackageExclusion(pkg, !excluded) },
                                label = { Text(if (excluded) "$label (hidden)" else label) }
                            )
                        }
                    }
                }
            }
        }

        if (notifEnabled) {
            item {
                SectionLabel("Recent conversations")
            }
            if (state.notificationGroups.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "No summarized conversations yet",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Incoming messages from apps you haven't excluded will appear here. Original Android notifications are never removed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(
                    items = state.notificationGroups,
                    key = { it.conversationKey }
                ) { group ->
                    NotificationGroupSummaryCard(
                        group = group,
                        onOpenFromCard = {
                            onOpenOriginalNotification(group.conversationKey, NotificationOpenSource.FEATURES_CARD)
                        },
                        onOpenFromButton = {
                            onOpenOriginalNotification(group.conversationKey, NotificationOpenSource.FEATURES_OPEN_BUTTON)
                        },
                        onDismiss = { onDismissNotificationGroup(group.conversationKey) }
                    )
                }
            }
        }

        item {
            SectionLabel("Daily experience")
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column {
                    FeatureActionRow(
                        icon = Icons.Rounded.Notifications,
                        accent = MaterialTheme.colorScheme.primary,
                        title = "Notification preview",
                        subtitle = "See how the compact camera icon and summary expand",
                        onClick = { onOpenIslandPreset(IslandPreviewPreset.NOTIFICATION) }
                    )
                    RowDivider()
                    FeatureActionRow(
                        icon = Icons.Rounded.MusicNote,
                        accent = semantic.info,
                        title = "Music & video",
                        subtitle = when {
                            state.activeMediaSession != null -> {
                                "${state.activeMediaSession.appName} • ${state.activeMediaSession.title}"
                            }
                            state.hasNotificationAccess -> {
                                "Listening via MediaSessionManager (supports YouTube)"
                            }
                            else -> "Allow Notification access to detect active playback"
                        },
                        onClick = { onOpenIslandPreset(IslandPreviewPreset.MUSIC) }
                    )
                    RowDivider()
                    FeatureActionRow(
                        icon = Icons.Rounded.BatteryChargingFull,
                        accent = semantic.positive,
                        title = "Charging",
                        subtitle = "Interactive preview ready • Live battery coming later",
                        onClick = { onOpenIslandPreset(IslandPreviewPreset.CHARGING) }
                    )
                    RowDivider()
                    FeatureActionRow(
                        icon = Icons.Rounded.Timer,
                        accent = semantic.warning,
                        title = "Timers",
                        subtitle = "Interactive preview ready • Live timers coming later",
                        onClick = { onOpenIslandPreset(IslandPreviewPreset.TIMER) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Navigation activities aren't available in this version yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }

        item {
            SectionLabel("Smart features")
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column {
                    FeatureActionRow(
                        icon = Icons.Rounded.Memory,
                        accent = semantic.positive,
                        title = "On-device Gemini Nano",
                        subtitle = "${state.nanoCapability.state.label} • No API key or login required",
                        onClick = onOpenAiPreferences
                    )
                    RowDivider()
                    FeatureToggleRow(
                        icon = Icons.Rounded.Lightbulb,
                        accent = semantic.warning,
                        title = "Smart suggestions",
                        subtitle = "Helpful ideas that always wait for your approval",
                        checked = state.featureFlags[FeatureId.AUTOMATION] ?: true,
                        onCheckedChange = { onToggleFeature(FeatureId.AUTOMATION, it) }
                    )
                    RowDivider()
                    FeatureActionRow(
                        icon = Icons.Rounded.TouchApp,
                        accent = MaterialTheme.colorScheme.primary,
                        title = "Contextual actions",
                        subtitle = "Opens quick system settings only after you tap Approve",
                        onClick = onOpenAiPreferences
                    )
                }
            }
        }

        item {
            SectionLabel("Mini tools")
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Construction,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Coming later",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Calculator, Notes, and QR scanner aren't built in this version yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun NotificationGroupSummaryCard(
    group: NotificationConversationGroup,
    onOpenFromCard: () -> Unit,
    onOpenFromButton: () -> Unit,
    onDismiss: () -> Unit
) {
    val semantic = PixelPulseThemeDefaults.semanticColors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (group.hasOriginalAction) {
                    Modifier.clickable(
                        onClickLabel = "Open ${group.appName}",
                        onClick = onOpenFromCard
                    )
                } else {
                    Modifier
                }
            ),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${group.appName} • ${group.messageCount} message${if (group.messageCount == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (group.importance.isPotentiallyImportant) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = semantic.warning.copy(alpha = 0.14f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PriorityHigh,
                                contentDescription = "Time-sensitive hint",
                                tint = semantic.warning,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Time-sensitive",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.warning
                            )
                        }
                    }
                }
            }

            if (group.isSummaryAiGenerated && !group.aiSummary.isNullOrBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (group.summaryTruncated) {
                                    "AI summary • On-device (recent messages)"
                                } else {
                                    "AI summary • On-device"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = group.aiSummary.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            } else {
                Text(
                    text = group.summaryStatusNote
                        ?: if (group.hasRedactedContent) {
                            "Hidden on lock screen for privacy."
                        } else {
                            "Original notification kept intact. No AI summary generated."
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (group.importance.isPotentiallyImportant && !group.importance.reason.isNullOrBlank()) {
                Text(
                    text = group.importance.reason.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!group.hasOriginalAction) {
                    Text(
                        text = "Original app link unavailable",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Dismiss")
                    }
                    if (group.hasOriginalAction) {
                        OutlinedButton(
                            onClick = onOpenFromButton,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 8.dp)
    )
}

@Composable
private fun FeatureToggleRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun FeatureActionRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}
