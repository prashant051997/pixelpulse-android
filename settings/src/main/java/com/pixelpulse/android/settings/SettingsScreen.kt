package com.pixelpulse.android.settings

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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixelpulse.android.core.theme.PixelPulseThemeDefaults
import com.pixelpulse.android.intelligence.CloudConsentState
import com.pixelpulse.android.intelligence.LocalAvailabilityStatus
import com.pixelpulse.android.island.OverlayActivationState
import com.pixelpulse.android.island.OverlayRuntimeState

data class SettingsUiState(
    val overlayState: OverlayRuntimeState,
    val localAiStatus: LocalAvailabilityStatus,
    val cloudConsentState: CloudConsentState,
    val hasStoredApiKey: Boolean,
    val isCheckingLocalAi: Boolean = false
)

/**
 * Clean, Pixel-native Material 3 Settings screen with borderless tonal groups.
 * Technical provider details and Developer Tools live behind Advanced.
 */
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onOpenAppearance: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAiPreferences: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenAdvanced: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = PixelPulseThemeDefaults.semanticColors
    val permissionBadgeColor = when (state.overlayState.activationState) {
        OverlayActivationState.ENABLED -> semantic.positive
        OverlayActivationState.NEEDS_PERMISSION -> semantic.warning
        OverlayActivationState.DISABLED -> MaterialTheme.colorScheme.onSurfaceVariant
        OverlayActivationState.NOT_SUPPORTED -> semantic.critical
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Settings",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Keep PixelPulse tuned the way you like it.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column {
                    SettingsNavRow(
                        icon = Icons.Rounded.Palette,
                        accent = MaterialTheme.colorScheme.primary,
                        title = "Appearance",
                        subtitle = "Theme, size, colors, and spacing",
                        onClick = onOpenAppearance
                    )
                    SettingsDivider()
                    SettingsNavRow(
                        icon = Icons.Rounded.Security,
                        accent = permissionBadgeColor,
                        title = "Permissions",
                        subtitle = state.overlayState.activationState.label,
                        onClick = onOpenPermissions
                    )
                    SettingsDivider()
                    SettingsNavRow(
                        icon = Icons.Rounded.Lock,
                        accent = semantic.positive,
                        title = "Privacy",
                        subtitle = "Local-first • No ads or trackers",
                        onClick = onOpenPrivacy
                    )
                    SettingsDivider()
                    SettingsNavRow(
                        icon = Icons.Rounded.AutoAwesome,
                        accent = semantic.info,
                        title = "AI preferences",
                        subtitle = if (state.cloudConsentState.cloudAiEnabled) {
                            "On-device first • Optional cloud on"
                        } else {
                            "On-device first • Cloud AI off"
                        },
                        onClick = onOpenAiPreferences
                    )
                }
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column {
                    SettingsNavRow(
                        icon = Icons.Rounded.Info,
                        accent = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = "About PixelPulse",
                        subtitle = "Version 2.0 • Made for Pixel",
                        onClick = onOpenAbout
                    )
                    SettingsDivider()
                    SettingsNavRow(
                        icon = Icons.Rounded.Tune,
                        accent = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = "Advanced",
                        subtitle = "Diagnostics, provider details, and developer tools",
                        onClick = onOpenAdvanced
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun SettingsNavRow(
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

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant
    )
}
