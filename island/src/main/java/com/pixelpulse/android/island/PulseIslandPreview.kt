package com.pixelpulse.android.island

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.theme.PixelPulseColors

/**
 * Interactive compact and expanded Pulse Island preview.
 * Positioned below a simulated camera cutout bar to demonstrate cutout-safe spacing.
 */
@Composable
fun PulseIslandPreviewCard(
    activeEvent: PulseEvent?,
    queuedCount: Int,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onDismissEvent: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = PixelPulseColors.SurfaceContainerLow,
        border = BorderStroke(1.dp, PixelPulseColors.Hairline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Simulated top cutout / status safe zone indicator.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "9:41",
                    style = MaterialTheme.typography.labelSmall,
                    color = PixelPulseColors.OnAmoledMuted
                )
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0A0D12))
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(PixelPulseColors.PulseMint)
                    )
                    Text(
                        text = "Cutout safe",
                        style = MaterialTheme.typography.labelSmall,
                        color = PixelPulseColors.OnAmoledMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            AnimatedContent(
                targetState = isExpanded,
                transitionSpec = {
                    (fadeIn() togetherWith fadeOut()) using SizeTransform(clip = false) { _, _ ->
                        spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    }
                },
                label = "IslandExpandTransition"
            ) { expanded ->
                if (!expanded) {
                    CompactIslandPill(
                        event = activeEvent,
                        queuedCount = queuedCount,
                        onClick = onToggleExpanded
                    )
                } else {
                    ExpandedIslandSurface(
                        event = activeEvent,
                        queuedCount = queuedCount,
                        onCollapse = onToggleExpanded,
                        onDismissEvent = onDismissEvent
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = if (isExpanded) {
                    "Expanded preview • Tap header to collapse"
                } else {
                    "Compact preview • Anchored below status indicators (tap to expand)"
                },
                style = MaterialTheme.typography.bodySmall,
                color = PixelPulseColors.OnAmoledMuted
            )
        }
    }
}

@Composable
private fun CompactIslandPill(
    event: PulseEvent?,
    queuedCount: Int,
    onClick: () -> Unit
) {
    val accent = eventAccentColor(event)
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = PixelPulseColors.AmoledBlack,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = eventIcon(event),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = event?.title ?: "PixelPulse Idle",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = PixelPulseColors.OnAmoled,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val trailing = compactTrailingBadge(event)
            if (trailing != null) {
                Text(
                    text = trailing,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
            }
            if (queuedCount > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(PixelPulseColors.SurfaceContainerHighest)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "+$queuedCount",
                        style = MaterialTheme.typography.labelSmall,
                        color = PixelPulseColors.OnAmoled
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandedIslandSurface(
    event: PulseEvent?,
    queuedCount: Int,
    onCollapse: () -> Unit,
    onDismissEvent: (String) -> Unit
) {
    val accent = eventAccentColor(event)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = PixelPulseColors.AmoledBlack,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onCollapse),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = eventIcon(event),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = event?.title ?: "No Active Event",
                        style = MaterialTheme.typography.titleMedium,
                        color = PixelPulseColors.OnAmoled,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when (event) {
                            is PulseEvent.Notification -> if (event.previewRedacted) {
                                "${event.appName} • Content redacted for privacy"
                            } else {
                                event.subtitle
                            }
                            null -> "Trigger a simulated event from Test Lab below"
                            else -> event.subtitle
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = PixelPulseColors.OnAmoledMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (event != null) {
                    IconButton(onClick = { onDismissEvent(event.id) }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss event",
                            tint = PixelPulseColors.OnAmoledMuted
                        )
                    }
                }
            }

            when (event) {
                is PulseEvent.Charging -> {
                    Spacer(modifier = Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { (event.batteryPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = accent,
                        trackColor = PixelPulseColors.SurfaceContainerHighest
                    )
                }

                is PulseEvent.Media -> {
                    Spacer(modifier = Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { event.progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = accent,
                        trackColor = PixelPulseColors.SurfaceContainerHighest
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${event.artist} • ${if (event.isPlaying) "Playing (simulated)" else "Paused"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = PixelPulseColors.OnAmoledMuted
                    )
                }

                is PulseEvent.Timer -> {
                    val progress = if (event.totalSeconds > 0) {
                        (event.remainingSeconds.toFloat() / event.totalSeconds.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    Spacer(modifier = Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = accent,
                        trackColor = PixelPulseColors.SurfaceContainerHighest
                    )
                }

                is PulseEvent.Notification -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = PixelPulseColors.PulseMint,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Never uploaded to cloud without explicit per-operation consent",
                            style = MaterialTheme.typography.labelSmall,
                            color = PixelPulseColors.PulseMint
                        )
                    }
                }

                null -> Unit
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (queuedCount > 0) "$queuedCount queued in PulseQueue" else "Queue empty",
                    style = MaterialTheme.typography.labelSmall,
                    color = PixelPulseColors.OnAmoledMuted
                )
                TextButton(onClick = onCollapse) {
                    Text(text = "Collapse")
                }
            }
        }
    }
}

private fun eventIcon(event: PulseEvent?): ImageVector = when (event) {
    is PulseEvent.Charging -> Icons.Rounded.BatteryChargingFull
    is PulseEvent.Notification -> Icons.Rounded.Notifications
    is PulseEvent.Media -> Icons.Rounded.MusicNote
    is PulseEvent.Timer -> Icons.Rounded.Timer
    null -> Icons.Rounded.Visibility
}

private fun eventAccentColor(event: PulseEvent?): Color = when (event) {
    is PulseEvent.Charging -> PixelPulseColors.PulseMint
    is PulseEvent.Notification -> PixelPulseColors.PixelBlue
    is PulseEvent.Media -> PixelPulseColors.PulseCyan
    is PulseEvent.Timer -> PixelPulseColors.PulseAmber
    null -> PixelPulseColors.OnAmoledMuted
}

private fun compactTrailingBadge(event: PulseEvent?): String? = when (event) {
    is PulseEvent.Charging -> "${event.batteryPercent}%"
    is PulseEvent.Timer -> {
        val m = event.remainingSeconds / 60
        val s = event.remainingSeconds % 60
        "%d:%02d".format(m, s)
    }
    is PulseEvent.Media -> if (event.isPlaying) "LIVE" else "PAUSED"
    is PulseEvent.Notification -> if (event.previewRedacted) "PRIVATE" else event.appName
    null -> null
}
