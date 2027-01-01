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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixelpulse.android.PixelPulseUiState
import com.pixelpulse.android.core.automation.AutomationProposal
import com.pixelpulse.android.core.automation.ProposalStatus
import com.pixelpulse.android.core.theme.PixelPulseColors
import com.pixelpulse.android.island.PulseIslandPreviewCard

@Composable
fun TestLabScreen(
    state: PixelPulseUiState,
    onToggleIslandExpanded: () -> Unit,
    onDismissEvent: (String) -> Unit,
    onClearAllEvents: () -> Unit,
    onSimulateCharging: (batteryPercent: Int, isFast: Boolean) -> Unit,
    onSimulateNotification: () -> Unit,
    onSimulateMedia: () -> Unit,
    onSimulateTimer: () -> Unit,
    onApproveProposal: (String) -> Unit,
    onDismissProposal: (String) -> Unit,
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
                        text = "Test Lab",
                        style = MaterialTheme.typography.headlineSmall,
                        color = PixelPulseColors.OnAmoled
                    )
                    Text(
                        text = "Simulated local events — no live permissions needed",
                        style = MaterialTheme.typography.bodySmall,
                        color = PixelPulseColors.OnAmoledMuted
                    )
                }
                TextButton(onClick = onClearAllEvents) {
                    Text("Clear")
                }
            }
        }

        item {
            PulseIslandPreviewCard(
                activeEvent = state.routingState.activeEvent,
                queuedCount = state.routingState.queuedEvents.size,
                isExpanded = state.routingState.isExpanded,
                onToggleExpanded = onToggleIslandExpanded,
                onDismissEvent = onDismissEvent
            )
        }

        // Simulation buttons
        item {
            Text(
                text = "Simulate Events",
                style = MaterialTheme.typography.titleMedium,
                color = PixelPulseColors.OnAmoled
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SimulationTile(
                    label = "Fast Charge (22%)",
                    icon = Icons.Rounded.BatteryChargingFull,
                    onClick = { onSimulateCharging(22, true) },
                    modifier = Modifier.weight(1f)
                )
                SimulationTile(
                    label = "Notification",
                    icon = Icons.Rounded.Notifications,
                    onClick = onSimulateNotification,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SimulationTile(
                    label = "Media Session",
                    icon = Icons.Rounded.MusicNote,
                    onClick = onSimulateMedia,
                    modifier = Modifier.weight(1f)
                )
                SimulationTile(
                    label = "Focus Timer",
                    icon = Icons.Rounded.Timer,
                    onClick = onSimulateTimer,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Pending Automation Proposals
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Automation Proposals (${state.automationState.pendingProposals.size})",
                style = MaterialTheme.typography.titleMedium,
                color = PixelPulseColors.OnAmoled
            )
            Text(
                text = "Nothing executes automatically. Every action requires explicit approval.",
                style = MaterialTheme.typography.bodySmall,
                color = PixelPulseColors.OnAmoledMuted
            )
        }

        if (state.automationState.pendingProposals.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = PixelPulseColors.SurfaceContainerLow,
                    border = BorderStroke(1.dp, PixelPulseColors.Hairline)
                ) {
                    Text(
                        text = "Trigger any simulated event above to generate a transparent suggestion.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PixelPulseColors.OnAmoledMuted,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(state.automationState.pendingProposals, key = { it.proposalId }) { proposal ->
                ProposalCard(
                    proposal = proposal,
                    onApprove = { onApproveProposal(proposal.proposalId) },
                    onDismiss = { onDismissProposal(proposal.proposalId) }
                )
            }
        }

        // Local Execution Log
        if (state.automationState.executionHistory.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Local Execution Status",
                    style = MaterialTheme.typography.titleMedium,
                    color = PixelPulseColors.OnAmoled
                )
            }
            items(state.automationState.executionHistory.take(6)) { record ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = PixelPulseColors.SurfaceContainerLow,
                    border = BorderStroke(1.dp, PixelPulseColors.Hairline)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "${record.actionLabel} • ${
                                when (record.status) {
                                    ProposalStatus.APPROVED_EXECUTED -> "Approved & executed"
                                    ProposalStatus.DISMISSED -> "Dismissed"
                                    ProposalStatus.BLOCKED_UNSUPPORTED_API -> "Blocked"
                                    ProposalStatus.PENDING_APPROVAL -> "Pending"
                                }
                            }",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = when (record.status) {
                                ProposalStatus.APPROVED_EXECUTED -> PixelPulseColors.PulseMint
                                ProposalStatus.DISMISSED -> PixelPulseColors.OnAmoledMuted
                                else -> PixelPulseColors.PulseAmber
                            }
                        )
                        Text(
                            text = record.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = PixelPulseColors.OnAmoledMuted
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun SimulationTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = PixelPulseColors.SurfaceContainerLow,
        border = BorderStroke(1.dp, PixelPulseColors.Hairline)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = PixelPulseColors.PixelBlue
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = PixelPulseColors.OnAmoled
            )
        }
    }
}

@Composable
private fun ProposalCard(
    proposal: AutomationProposal,
    onApprove: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = PixelPulseColors.SurfaceContainerLow,
        border = BorderStroke(1.dp, PixelPulseColors.PulseAmber.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = proposal.proposedAction.label,
                style = MaterialTheme.typography.titleMedium,
                color = PixelPulseColors.OnAmoled
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Why: ${proposal.rationale}",
                style = MaterialTheme.typography.bodySmall,
                color = PixelPulseColors.OnAmoledMuted
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Affected: ${proposal.proposedAction.affectedAppOrData}",
                style = MaterialTheme.typography.labelSmall,
                color = PixelPulseColors.PulseCyan
            )
            Text(
                text = "API: ${proposal.proposedAction.publicApiContract} • ${proposal.proposedAction.riskLevel.label}",
                style = MaterialTheme.typography.labelSmall,
                color = PixelPulseColors.OnAmoledMuted
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = onApprove, modifier = Modifier.weight(1f)) {
                    Text("Approve")
                }
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("Dismiss")
                }
            }
        }
    }
}
