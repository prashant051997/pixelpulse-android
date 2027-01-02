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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import com.pixelpulse.android.core.events.PulseEventSource
import com.pixelpulse.android.core.media.MediaControlAction
import com.pixelpulse.android.core.theme.PixelPulseThemeDefaults
import com.pixelpulse.android.island.OverlayActivationState
import com.pixelpulse.android.island.PulseIslandPreviewCard

@Composable
fun HomeScreen(
    state: PixelPulseUiState,
    onPrimarySetupAction: () -> Unit,
    onTurnOffOverlay: () -> Unit,
    onToggleIslandExpanded: () -> Unit,
    onDismissEvent: (String) -> Unit,
    onOpenNotification: (String) -> Unit,
    onOpenMediaApp: () -> Unit,
    onMediaControl: (MediaControlAction) -> Unit,
    onCheckLocalAi: () -> Unit,
    onOpenIsland: () -> Unit,
    onOpenFeatures: () -> Unit,
    onOpenAppearance: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = PixelPulseThemeDefaults.semanticColors
    val activation = state.overlayState.activationState
    val statusColor = when (activation) {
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
                text = "PixelPulse",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "A calm, floating island built to feel at home on your Pixel.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        item {
            PulseIslandPreviewCard(
                activeEvent = state.routingState.activeEvent,
                queuedCount = state.routingState.queuedEvents.size,
                isExpanded = state.routingState.isExpanded,
                onToggleExpanded = onToggleIslandExpanded,
                onDismissEvent = onDismissEvent,
                mediaArtwork = state.activeMediaArtwork,
                transientNotificationPackage = state.transientNotifications.current?.packageName,
                transientNotificationAppName = state.transientNotifications.current?.appName,
                onOpenNotification = onOpenNotification,
                onOpenMediaApp = onOpenMediaApp,
                onMediaControl = onMediaControl,
                appearance = state.appearance,
                showSimulatedBadge = state.routingState.activeEvent?.source != PulseEventSource.SYSTEM_PUBLIC_API,
                helperText = if (state.routingState.activeEvent?.source == PulseEventSource.SYSTEM_PUBLIC_API) {
                    "Tap to expand, control playback, or open the originating app"
                } else {
                    "Tap the island to try expanding it"
                }
            )
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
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
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = state.overlayState.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Text("Get started")
                            }
                        }

                        OverlayActivationState.DISABLED -> {
                            Button(
                                onClick = onPrimarySetupAction,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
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
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) {
                                    Text("Customize")
                                }
                                OutlinedButton(
                                    onClick = onTurnOffOverlay,
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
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

        item {
            Text(
                text = "What it can do",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column {
                    CapabilityRow(
                        icon = Icons.Rounded.Layers,
                        accent = MaterialTheme.colorScheme.primary,
                        title = "Floating island",
                        subtitle = when {
                            !state.hasNotificationAccess -> "Enable Notification access for live media & 5s app icons"
                            state.notificationPreferences.enabled -> "5s notification icons & live media ready"
                            else -> "Live media ready • notification icons paused"
                        },
                        onClick = onOpenIsland
                    )
                    RowDivider()
                    CapabilityRow(
                        icon = Icons.Rounded.AutoAwesome,
                        accent = semantic.info,
                        title = "On-device summaries",
                        subtitle = buildString {
                            append("Gemini Nano • ${state.nanoCapability.state.label}\n${state.nanoCapability.detail}")
                            if (!state.lastGeminiRefreshError.isNullOrBlank() && state.lastGeminiRefreshError != state.nanoCapability.detail) {
                                append("\nLast refresh issue: ${state.lastGeminiRefreshError}")
                            }
                        },
                        onClick = onOpenFeatures
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 54.dp, end = 16.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (state.isCheckingLocalAi) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "Checking Gemini Nano availability…",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            TextButton(
                                onClick = onCheckLocalAi,
                                enabled = state.nanoCapability.state != com.pixelpulse.android.intelligence.NanoCapabilityState.DOWNLOADING,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Check availability")
                            }
                        }
                    }
                    RowDivider()
                    CapabilityRow(
                        icon = Icons.Rounded.Lock,
                        accent = semantic.positive,
                        title = "Private by design",
                        subtitle = "No API key, no login, stays on your Pixel",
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
internal fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant
    )
}
