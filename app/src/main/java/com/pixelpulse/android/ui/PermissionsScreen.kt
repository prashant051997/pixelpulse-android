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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixelpulse.android.PixelPulseUiState
import com.pixelpulse.android.core.theme.PixelPulseColors

@Composable
fun PermissionsScreen(
    state: PixelPulseUiState,
    onOpenOverlayPermission: () -> Unit,
    onToggleOverlayMaster: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Permissions & Safety",
                style = MaterialTheme.typography.headlineSmall,
                color = PixelPulseColors.OnAmoled
            )
            Text(
                text = "Every sensitive permission is explained before you are sent to Android Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = PixelPulseColors.OnAmoledMuted
            )
        }

        // Overlay onboarding card
        item {
            PermissionExplanationCard(
                title = "Display Over Other Apps (Optional)",
                statusText = if (state.overlayState.hasPermission) "Granted" else "Not Granted",
                statusGranted = state.overlayState.hasPermission,
                icon = Icons.Rounded.Layers,
                whyNeeded = "Allows PixelPulse to draw its minimal WindowManager Island prototype outside the app.",
                safetyNotes = listOf(
                    "Positioned dynamically below the status bar and display cutout so clock, battery, and camera/mic privacy indicators are never obscured.",
                    "Uses non-focusable flags so system dialogs and back gestures remain completely unobstructed.",
                    "Zero foreground services and zero wake locks in Phase 1.",
                    "Can be turned off immediately using the master switch below."
                )
            ) {
                if (!state.overlayState.hasPermission) {
                    Button(
                        onClick = onOpenOverlayPermission,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open Android Overlay Permission Settings")
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Master overlay switch",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = PixelPulseColors.OnAmoled
                    )
                    Switch(
                        checked = state.overlayState.masterSwitchEnabled,
                        onCheckedChange = onToggleOverlayMaster
                    )
                }
            }
        }

        // Deferred future permissions — NOT requested in Phase 1
        item {
            PermissionExplanationCard(
                title = "Notification Access",
                statusText = "Not requested in Phase 1",
                statusGranted = false,
                icon = Icons.Rounded.NotificationsOff,
                whyNeeded = "Deferred to Phase 2. Phase 1 uses simulated events in Test Lab only.",
                safetyNotes = listOf(
                    "Will never upload notification content, OTPs, or messages without explicit per-operation consent.",
                    "No NotificationListenerService is declared in Phase 1."
                )
            ) {}
        }

        item {
            PermissionExplanationCard(
                title = "Accessibility & Hidden APIs",
                statusText = "Never Used",
                statusGranted = true,
                icon = Icons.Rounded.Lock,
                whyNeeded = "PixelPulse strictly refuses Accessibility Service workarounds, private APIs, or deceptive privacy indicators.",
                safetyNotes = listOf(
                    "All functionality uses supported public Android APIs only."
                )
            ) {}
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun PermissionExplanationCard(
    title: String,
    statusText: String,
    statusGranted: Boolean,
    icon: ImageVector,
    whyNeeded: String,
    safetyNotes: List<String>,
    footer: @Composable () -> Unit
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
                    imageVector = if (statusGranted) Icons.Rounded.CheckCircle else icon,
                    contentDescription = null,
                    tint = if (statusGranted) PixelPulseColors.PulseMint else PixelPulseColors.PixelBlue
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = PixelPulseColors.OnAmoled
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (statusGranted) PixelPulseColors.PulseMint else PixelPulseColors.PulseAmber
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = whyNeeded,
                style = MaterialTheme.typography.bodySmall,
                color = PixelPulseColors.OnAmoled
            )
            Spacer(modifier = Modifier.height(8.dp))
            safetyNotes.forEach { note ->
                Text(
                    text = "• $note",
                    style = MaterialTheme.typography.bodySmall,
                    color = PixelPulseColors.OnAmoledMuted,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            footer()
        }
    }
}
