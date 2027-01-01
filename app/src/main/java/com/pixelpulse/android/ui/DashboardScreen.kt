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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
import com.pixelpulse.android.core.theme.PixelPulseColors
import com.pixelpulse.android.intelligence.LocalModelState
import com.pixelpulse.android.island.PulseIslandPreviewCard

@Composable
fun DashboardScreen(
    state: PixelPulseUiState,
    onToggleIslandExpanded: () -> Unit,
    onDismissEvent: (String) -> Unit,
    onToggleOverlayMaster: (Boolean) -> Unit,
    onNavigateToTestLab: () -> Unit,
    onNavigateToPermissions: () -> Unit,
    onNavigateToSettings: () -> Unit,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "PixelPulse 2.0",
                        style = MaterialTheme.typography.displaySmall,
                        color = PixelPulseColors.OnAmoled
                    )
                    Text(
                        text = "Phase 1 Foundation • AMOLED Dark",
                        style = MaterialTheme.typography.bodySmall,
                        color = PixelPulseColors.OnAmoledMuted
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = PixelPulseColors.PulseMintContainer,
                    border = BorderStroke(1.dp, PixelPulseColors.PulseMint.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = PixelPulseColors.PulseMint,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Local-First",
                            style = MaterialTheme.typography.labelSmall,
                            color = PixelPulseColors.PulseMint
                        )
                    }
                }
            }
        }

        // Interactive Island Preview
        item {
            PulseIslandPreviewCard(
                activeEvent = state.routingState.activeEvent,
                queuedCount = state.routingState.queuedEvents.size,
                isExpanded = state.routingState.isExpanded,
                onToggleExpanded = onToggleIslandExpanded,
                onDismissEvent = onDismissEvent
            )
        }

        // Master Overlay Prototype Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = PixelPulseColors.SurfaceContainerLow,
                border = BorderStroke(1.dp, PixelPulseColors.Hairline)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Rounded.Layers,
                                contentDescription = null,
                                tint = PixelPulseColors.PixelBlue
                            )
                            Column {
                                Text(
                                    text = "Overlay Prototype",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = PixelPulseColors.OnAmoled
                                )
                                Text(
                                    text = state.overlayState.statusMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PixelPulseColors.OnAmoledMuted
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = state.overlayState.masterSwitchEnabled,
                            onCheckedChange = onToggleOverlayMaster
                        )
                    }

                    state.geometryPlacement?.let { placement ->
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = PixelPulseColors.SurfaceContainerHigh
                        ) {
                            Text(
                                text = "Cutout strategy: ${placement.strategySummary}",
                                style = MaterialTheme.typography.labelSmall,
                                color = PixelPulseColors.PulseCyan,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    if (!state.overlayState.hasPermission) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onNavigateToPermissions,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Read Overlay Explanation & Setup")
                        }
                    }
                }
            }
        }

        // Status grid (AI + Cloud + Automation)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatusMetricTile(
                    title = "On-Device AI",
                    value = when (state.localAiStatus.state) {
                        LocalModelState.AVAILABLE -> "Ready"
                        LocalModelState.DOWNLOADABLE -> "Download"
                        LocalModelState.DOWNLOADING -> "Syncing"
                        LocalModelState.NOT_CHECKED -> "Not Checked"
                        else -> "Unavailable"
                    },
                    subtitle = "Gemini Nano",
                    accent = when (state.localAiStatus.state) {
                        LocalModelState.AVAILABLE -> PixelPulseColors.PulseMint
                        LocalModelState.DOWNLOADABLE, LocalModelState.DOWNLOADING -> PixelPulseColors.PulseAmber
                        else -> PixelPulseColors.PixelBlue
                    },
                    icon = Icons.Rounded.AutoAwesome,
                    onClick = onNavigateToSettings,
                    modifier = Modifier.weight(1f)
                )
                StatusMetricTile(
                    title = "Cloud AI",
                    value = if (state.cloudConsentState.cloudAiEnabled) "Opt-In" else "OFF",
                    subtitle = if (state.cloudConsentState.cloudAiEnabled) "Consent Req." else "Disabled",
                    accent = if (state.cloudConsentState.cloudAiEnabled) {
                        PixelPulseColors.PulseAmber
                    } else {
                        PixelPulseColors.PulseMint
                    },
                    icon = Icons.Rounded.CloudOff,
                    onClick = onNavigateToSettings,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatusMetricTile(
                    title = "PulseQueue",
                    value = "${state.routingState.queuedEvents.size + if (state.routingState.activeEvent != null) 1 else 0}",
                    subtitle = "Active & queued",
                    accent = PixelPulseColors.PulseCyan,
                    icon = Icons.Rounded.Science,
                    onClick = onNavigateToTestLab,
                    modifier = Modifier.weight(1f)
                )
                StatusMetricTile(
                    title = "Proposals",
                    value = "${state.automationState.pendingProposals.size}",
                    subtitle = "Awaiting approval",
                    accent = if (state.automationState.pendingProposals.isNotEmpty()) {
                        PixelPulseColors.PulseAmber
                    } else {
                        PixelPulseColors.PulseMint
                    },
                    icon = Icons.Rounded.Security,
                    onClick = onNavigateToTestLab,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Quick Actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onNavigateToTestLab,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Open Test Lab")
                }
                OutlinedButton(
                    onClick = onNavigateToPermissions,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Permissions")
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun StatusMetricTile(
    title: String,
    value: String,
    subtitle: String,
    accent: Color,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = PixelPulseColors.SurfaceContainerLow,
        border = BorderStroke(1.dp, PixelPulseColors.Hairline)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = PixelPulseColors.OnAmoledMuted
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                color = PixelPulseColors.OnAmoled
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = accent
            )
        }
    }
}
