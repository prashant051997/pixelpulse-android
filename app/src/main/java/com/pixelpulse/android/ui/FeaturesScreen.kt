package com.pixelpulse.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixelpulse.android.PixelPulseUiState
import com.pixelpulse.android.core.registry.FeatureId
import com.pixelpulse.android.core.theme.PixelPulseThemeDefaults

/**
 * Pixel-native Features screen grouped into Daily experience, Smart features, and Mini tools.
 * Shows only genuinely implemented capabilities as interactive controls.
 */
@Composable
fun FeaturesScreen(
    state: PixelPulseUiState,
    onToggleFeature: (FeatureId, Boolean) -> Unit,
    onOpenIslandPreset: (IslandPreviewPreset) -> Unit,
    onOpenAiPreferences: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = PixelPulseThemeDefaults.semanticColors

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
                text = "Simple controls for what PixelPulse shows and suggests.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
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
                        title = "Notifications",
                        subtitle = "Interactive preview ready • Live alerts coming later",
                        onClick = { onOpenIslandPreset(IslandPreviewPreset.NOTIFICATION) }
                    )
                    RowDivider()
                    FeatureActionRow(
                        icon = Icons.Rounded.MusicNote,
                        accent = semantic.info,
                        title = "Music",
                        subtitle = "Interactive preview ready • Live playback coming later",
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
                    FeatureToggleRow(
                        icon = Icons.Rounded.Lightbulb,
                        accent = semantic.warning,
                        title = "Smart suggestions",
                        subtitle = "Helpful ideas that always wait for your approval",
                        checked = state.featureFlags[FeatureId.AUTOMATION] ?: true,
                        onCheckedChange = { onToggleFeature(FeatureId.AUTOMATION, it) }
                    )
                    RowDivider()
                    FeatureToggleRow(
                        icon = Icons.Rounded.Memory,
                        accent = semantic.positive,
                        title = "Local AI",
                        subtitle = "Private processing on your phone when supported",
                        checked = state.featureFlags[FeatureId.INTELLIGENCE] ?: true,
                        onCheckedChange = { onToggleFeature(FeatureId.INTELLIGENCE, it) }
                    )
                    RowDivider()
                    FeatureActionRow(
                        icon = if (state.cloudConsentState.cloudAiEnabled) Icons.Rounded.CloudQueue else Icons.Rounded.CloudOff,
                        accent = if (state.cloudConsentState.cloudAiEnabled) semantic.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                        title = "Optional Gemini AI",
                        subtitle = if (state.cloudConsentState.cloudAiEnabled) {
                            "Enabled • Always asks before sending"
                        } else {
                            "Off by default • Manage in AI preferences"
                        },
                        onClick = onOpenAiPreferences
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
