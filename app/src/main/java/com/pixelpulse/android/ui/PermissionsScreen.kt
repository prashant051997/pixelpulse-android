package com.pixelpulse.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.pixelpulse.android.core.theme.PixelPulseThemeDefaults
import com.pixelpulse.android.island.OverlayActivationState

/**
 * Clean, truthful permission screen following Pixel Material 3 guidelines.
 * Switches NEVER display ON when the underlying Android permission is denied.
 */
@Composable
fun PermissionsScreen(
    state: PixelPulseUiState,
    onOpenOverlayPermission: () -> Unit,
    onToggleOverlayMaster: (Boolean) -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onToggleNotificationIntelligence: (Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = PixelPulseThemeDefaults.semanticColors
    val overlayState = state.overlayState
    val statusColor = when (overlayState.activationState) {
        OverlayActivationState.ENABLED -> semantic.positive
        OverlayActivationState.NEEDS_PERMISSION -> semantic.warning
        OverlayActivationState.DISABLED -> MaterialTheme.colorScheme.onSurfaceVariant
        OverlayActivationState.NOT_SUPPORTED -> semantic.critical
    }

    val notifGranted = state.hasNotificationAccess
    val notifEnabled = notifGranted && state.notificationPreferences.enabled
    val notifStatusLabel = when {
        notifEnabled -> "Enabled"
        notifGranted -> "Disabled"
        else -> "Needs permission"
    }
    val notifStatusColor = when {
        notifEnabled -> semantic.positive
        notifGranted -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> semantic.warning
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = "Permissions",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = "PixelPulse only asks for what it needs to work safely.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }

        item {
            PermissionRowCard(
                icon = Icons.Rounded.Layers,
                iconTint = MaterialTheme.colorScheme.primary,
                title = "Display over other apps",
                statusLabel = overlayState.activationState.label,
                statusColor = statusColor,
                explanation = "Lets PixelPulse anchor the floating island around your front camera while leaving notifications and gestures unobstructed."
            ) {
                Spacer(modifier = Modifier.height(12.dp))
                if (!overlayState.isSupported) {
                    Text(
                        text = "This device doesn't support floating overlays.",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.critical
                    )
                } else if (!overlayState.hasPermission) {
                    Button(
                        onClick = onOpenOverlayPermission,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Allow permission")
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (overlayState.masterSwitchEnabled) "Floating island is on" else "Floating island is off",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Switch(
                            checked = overlayState.hasPermission && overlayState.masterSwitchEnabled,
                            onCheckedChange = onToggleOverlayMaster
                        )
                    }
                }
            }
        }

        item {
            PermissionRowCard(
                icon = if (notifEnabled) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                iconTint = if (notifEnabled) semantic.positive else MaterialTheme.colorScheme.onSurfaceVariant,
                title = "Notification access",
                statusLabel = notifStatusLabel,
                statusColor = notifStatusColor,
                explanation = "Optional. Reads notifications on-device to group conversations and generate Gemini Nano summaries without replacing original alerts."
            ) {
                Spacer(modifier = Modifier.height(12.dp))
                if (!notifGranted) {
                    OutlinedButton(
                        onClick = onOpenNotificationAccess,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Allow notification access")
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (notifEnabled) "Summaries active" else "Summaries paused",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Switch(
                            checked = notifEnabled,
                            onCheckedChange = onToggleNotificationIntelligence
                        )
                    }
                }
            }
        }

        item {
            PermissionRowCard(
                icon = Icons.Rounded.Lock,
                iconTint = semantic.positive,
                title = "Accessibility shortcuts",
                statusLabel = "Never used",
                statusColor = semantic.positive,
                explanation = "PixelPulse relies solely on standard Android features and never uses accessibility permissions to read your screen."
            )
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun PermissionRowCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    statusLabel: String,
    statusColor: Color,
    explanation: String,
    footer: @Composable () -> Unit = {}
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(label = statusLabel, color = statusColor)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = explanation,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            footer()
        }
    }
}
