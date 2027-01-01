package com.pixelpulse.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import com.pixelpulse.android.island.PulseIslandPreviewCard

@Composable
fun HomeScreen(
    state: PixelPulseUiState,
    onPrimarySetupAction: () -> Unit,
    onTurnOffOverlay: () -> Unit,
    onToggleIslandExpanded: () -> Unit,
    onDismissEvent: (String) -> Unit,
    onOpenIsland: () -> Unit,
    onOpenFeatures: () -> Unit,
    onOpenAppearance: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activation = state.overlayState.activationState
    val statusColor = when (activation) {
        OverlayActivationState.ENABLED -> PixelPulseColors.PulseMint
        OverlayActivationState.NEEDS_PERMISSION -> PixelPulseColors.PulseAmber
        OverlayActivationState.DISABLED -> PixelPulseColors.OnAmoledMuted
        OverlayActivationState.NOT_SUPPORTED -> PixelPulseColors.PulseCoral
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "PixelPulse",
                style = MaterialTheme.typography.displaySmall,
                color = PixelPulseColors.OnAmoled
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "A calm, floating island built to feel at home on your Pixel.",
                style = MaterialTheme.typography.bodyMedium,
                color = PixelPulseColors.OnAmoledMuted
            )
        }

        // Visual floating island preview
        item {
            PulseIslandPreviewCard(
                activeEvent = state.routingState.activeEvent,
                queuedCount = state.routingState.queuedEvents.size,
                isExpanded = state.routingState.isExpanded,
                onToggleExpanded = onToggleIslandExpanded,
                onDismissEvent = onDismissEvent,
                appearance = state.appearance,
                showSimulatedBadge = true,
                helperText = "Tap the island to try expanding it"
            )
        }

        // Single activation status card with ONE clear primary action
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = PixelPulseColors.SurfaceContainerLow,
                border = BorderStroke(1.dp, PixelPulseColors.Hairline)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when (activation) {
                                    OverlayActivationState.ENABLED -> "Island is active"
                                    OverlayActivationState.NEEDS_PERMISSION -> "Ready to set up"
                                    OverlayActivationState.DISABLED -> "Island is paused"
                                    OverlayActivationState.NOT_SUPPORTED -> "Not available here"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = PixelPulseColors.OnAmoled
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = state.overlayState.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = PixelPulseColors.OnAmoledMuted
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        StatusPill(label = activation.label, color = statusColor)
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    when (activation) {
                        OverlayActivationState.NEEDS_PERMISSION -> {
                            Button(
                                onClick = onPrimarySetupAction,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Get started")
                            }
                        }

                        OverlayActivationState.DISABLED -> {
                            Button(
                                onClick = onPrimarySetupAction,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Turn on floating island")
                            }
                        }

                        OverlayActivationState.ENABLED -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = onOpenAppearance,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Customize")
                                }
                                OutlinedButton(
                                    onClick = onTurnOffOverlay,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Turn off")
                                }
                            }
                        }

                        OverlayActivationState.NOT_SUPPORTED -> Unit
                    }
                }
            }
        }

        // Small capability overview
        item {
            Text(
                text = "What it can do",
                style = MaterialTheme.typography.labelMedium,
                color = PixelPulseColors.OnAmoledMuted,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = PixelPulseColors.SurfaceContainerLow,
                border = BorderStroke(1.dp, PixelPulseColors.Hairline)
            ) {
                Column {
                    CapabilityRow(
                        icon = Icons.Rounded.Layers,
                        accent = MaterialTheme.colorScheme.primary,
                        title = "Floating activities",
                        subtitle = "Preview music, timers, charging, and alerts",
                        onClick = onOpenIsland
                    )
                    RowDivider()
                    CapabilityRow(
                        icon = Icons.Rounded.AutoAwesome,
                        accent = PixelPulseColors.PulseCyan,
                        title = "Helpful suggestions",
                        subtitle = "Smart actions that always wait for your tap",
                        onClick = onOpenFeatures
                    )
                    RowDivider()
                    CapabilityRow(
                        icon = Icons.Rounded.Lock,
                        accent = PixelPulseColors.PulseMint,
                        title = "Private by default",
                        subtitle = "Runs on your phone with cloud AI turned off",
                        onClick = onOpenFeatures
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
internal fun StatusPill(
    label: String,
    color: Color
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun CapabilityRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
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
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = PixelPulseColors.OnAmoled
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = PixelPulseColors.OnAmoledMuted
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = PixelPulseColors.OnAmoledMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
internal fun RowDivider() {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp),
        color = PixelPulseColors.OutlineDivider
    ) {}
}
