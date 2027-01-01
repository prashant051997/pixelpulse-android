package com.pixelpulse.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.pixelpulse.android.core.theme.PixelPulseColors
import com.pixelpulse.android.island.OverlayActivationState

/**
 * Clean, accurate permission screen.
 * Switches NEVER display ON when the underlying Android permission is denied.
 */
@Composable
fun PermissionsScreen(
    state: PixelPulseUiState,
    onOpenOverlayPermission: () -> Unit,
    onToggleOverlayMaster: (Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val overlayState = state.overlayState
    val statusColor = when (overlayState.activationState) {
        OverlayActivationState.ENABLED -> PixelPulseColors.PulseMint
        OverlayActivationState.NEEDS_PERMISSION -> PixelPulseColors.PulseAmber
        OverlayActivationState.DISABLED -> PixelPulseColors.OnAmoledMuted
        OverlayActivationState.NOT_SUPPORTED -> PixelPulseColors.PulseCoral
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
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
                    color = PixelPulseColors.OnAmoled
                )
            }
            Text(
                text = "PixelPulse only asks for what it needs to work safely.",
                style = MaterialTheme.typography.bodySmall,
                color = PixelPulseColors.OnAmoledMuted,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }

        // Display over other apps
        item {
            PermissionRowCard(
                icon = Icons.Rounded.Layers,
                iconTint = MaterialTheme.colorScheme.primary,
                title = "Display over other apps",
                statusLabel = overlayState.activationState.label,
                statusColor = statusColor,
                explanation = "Lets PixelPulse draw the floating island above your apps. It always stays below your camera cutout and status bar."
            ) {
                Spacer(modifier = Modifier.height(12.dp))
                if (!overlayState.isSupported) {
                    Text(
                        text = "This device doesn't support floating overlays.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PixelPulseColors.PulseCoral
                    )
                } else if (!overlayState.hasPermission) {
                    Button(
                        onClick = onOpenOverlayPermission,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Allow permission")
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (overlayState.masterSwitchEnabled) "Floating island is on" else "Floating island is off",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = PixelPulseColors.OnAmoled
                        )
                        // Strictly bound to real permission + active state
                        Switch(
                            checked = overlayState.hasPermission && overlayState.masterSwitchEnabled,
                            onCheckedChange = onToggleOverlayMaster
                        )
                    }
                }
            }
        }

        // Notification access (not requested yet)
        item {
            PermissionRowCard(
                icon = Icons.Rounded.NotificationsOff,
                iconTint = PixelPulseColors.OnAmoledMuted,
                title = "Notification access",
                statusLabel = "Not requested",
                statusColor = PixelPulseColors.OnAmoledMuted,
                explanation = "Needed only in a future update to show live alerts on the island. Your messages stay private on your phone."
            )
        }

        // Accessibility (never used)
        item {
            PermissionRowCard(
                icon = Icons.Rounded.Lock,
                iconTint = PixelPulseColors.PulseMint,
                title = "Accessibility shortcuts",
                statusLabel = "Never used",
                statusColor = PixelPulseColors.PulseMint,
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
        color = PixelPulseColors.SurfaceContainerLow,
        border = BorderStroke(1.dp, PixelPulseColors.Hairline)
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
                    color = PixelPulseColors.OnAmoled,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(label = statusLabel, color = statusColor)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = explanation,
                style = MaterialTheme.typography.bodySmall,
                color = PixelPulseColors.OnAmoledMuted
            )
            footer()
        }
    }
}
