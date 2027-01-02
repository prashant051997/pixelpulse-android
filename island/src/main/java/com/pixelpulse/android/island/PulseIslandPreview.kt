package com.pixelpulse.android.island

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixelpulse.android.core.appearance.AppearancePreferences
import com.pixelpulse.android.core.appearance.IslandAnimationStyle
import com.pixelpulse.android.core.appearance.IslandSurfaceStyle
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.media.MediaControlAction
import com.pixelpulse.android.core.theme.PixelPulseColors

/**
 * Interactive floating island preview with realistic animations, appearance customization,
 * and optional subtle haptics. Clearly reflects a simulated phone header.
 */
@Composable
fun PulseIslandPreviewCard(
    activeEvent: PulseEvent?,
    queuedCount: Int,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onDismissEvent: (String) -> Unit,
    modifier: Modifier = Modifier,
    appearance: AppearancePreferences = AppearancePreferences(),
    showSimulatedBadge: Boolean = true,
    helperText: String? = null,
    onOpenNotification: ((String) -> Unit)? = null,
    onMediaControl: ((MediaControlAction) -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current

    val triggerHaptic = {
        if (appearance.hapticsEnabled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Simulated Pixel top edge: clock (left), camera cutout anchor (center), preview tag (right)
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "9:41",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (showSimulatedBadge) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = "Preview",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(36.dp))
                    }
                }

                // Island expands directly from the camera cutout anchor
                Box(
                    modifier = Modifier.padding(top = (appearance.extraTopSpacingDp * 0.4f).dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    AnimatedContent(
                        targetState = Pair(isExpanded, activeEvent?.id),
                        transitionSpec = {
                            when (appearance.animationStyle) {
                                IslandAnimationStyle.MINIMAL -> {
                                    fadeIn(tween(90)) togetherWith fadeOut(tween(90))
                                }
                                IslandAnimationStyle.SNAPPY -> {
                                    (fadeIn(tween(150)) + scaleIn(initialScale = 0.94f, animationSpec = tween(150))) togetherWith
                                        (fadeOut(tween(110)) + scaleOut(targetScale = 0.96f, animationSpec = tween(110))) using
                                        SizeTransform(clip = false) { _, _ ->
                                            spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMedium
                                            )
                                        }
                                }
                                IslandAnimationStyle.GENTLE -> {
                                    (fadeIn(tween(220)) + scaleIn(initialScale = 0.92f, animationSpec = tween(220))) togetherWith
                                        (fadeOut(tween(160)) + scaleOut(targetScale = 0.96f, animationSpec = tween(160))) using
                                        SizeTransform(clip = false) { _, _ ->
                                            spring(
                                                dampingRatio = Spring.DampingRatioLowBouncy,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                        }
                                }
                            }
                        },
                        label = "IslandActivityTransition"
                    ) { (expanded, _) ->
                        if (!expanded) {
                            CompactIslandPill(
                                event = activeEvent,
                                queuedCount = queuedCount,
                                appearance = appearance,
                                onClick = {
                                    triggerHaptic()
                                    onToggleExpanded()
                                }
                            )
                        } else {
                            ExpandedIslandSurface(
                                event = activeEvent,
                                queuedCount = queuedCount,
                                appearance = appearance,
                                onCollapse = {
                                    triggerHaptic()
                                    onToggleExpanded()
                                },
                                onDismissEvent = { id ->
                                    triggerHaptic()
                                    onDismissEvent(id)
                                },
                                onOpenNotification = onOpenNotification?.let { callback ->
                                    { key ->
                                        triggerHaptic()
                                        callback(key)
                                    }
                                },
                                onMediaControl = onMediaControl?.let { callback ->
                                    { action ->
                                        triggerHaptic()
                                        callback(action)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            if (helperText != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = helperText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CompactIslandPill(
    event: PulseEvent?,
    queuedCount: Int,
    appearance: AppearancePreferences,
    onClick: () -> Unit
) {
    val accent = eventAccentColor(event)
    val (surfaceColor, borderColor) = pillColors(appearance.surfaceStyle, accent)

    // Idle state: match camera cutout diameter tightly with configurable margin — never a wide pill.
    if (event == null) {
        val idleSize = (22f + appearance.idleMarginDp * 2f).dp
        Surface(
            modifier = Modifier
                .size(idleSize)
                .clip(CircleShape)
                .clickable(onClick = onClick),
            shape = CircleShape,
            color = PixelPulseColors.AmoledBlack,
            border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0A0D12))
                )
            }
        }
        return
    }

    // Compact notification state: ONE small originating app icon beside the camera — no wide text banner.
    if (event is PulseEvent.Notification) {
        Surface(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onClick),
            shape = RoundedCornerShape(999.dp),
            color = surfaceColor
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0A0D12))
                )
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Notifications,
                        contentDescription = "Notification from ${event.appName}",
                        tint = accent,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
        return
    }

    Surface(
        modifier = Modifier
            .widthIn(max = appearance.islandSize.widthDp.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = surfaceColor
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = appearance.islandSize.horizontalPaddingDp.dp,
                vertical = appearance.islandSize.verticalPaddingDp.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (event) {
                is PulseEvent.Media -> AnimatedEqualizerBars(color = accent, isPlaying = event.isPlaying)
                else -> Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = eventIcon(event),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            Text(
                text = event.title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = PixelPulseColors.OnAmoled,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )

            val trailing = compactTrailingBadge(event)
            if (trailing != null) {
                Text(
                    text = trailing,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = accent
                )
            }

            if (queuedCount > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.12f))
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
    appearance: AppearancePreferences,
    onCollapse: () -> Unit,
    onDismissEvent: (String) -> Unit,
    onOpenNotification: ((String) -> Unit)? = null,
    onMediaControl: ((MediaControlAction) -> Unit)? = null
) {
    val accent = eventAccentColor(event)
    val (surfaceColor, borderColor) = pillColors(appearance.surfaceStyle, accent)
    val realNotifKey = (event as? PulseEvent.Notification)
        ?.takeIf { it.conversationKey != null && it.hasOriginalAction && onOpenNotification != null }
        ?.conversationKey

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                if (realNotifKey != null) {
                    onOpenNotification?.invoke(realNotifKey)
                } else {
                    onCollapse()
                }
            },
        shape = RoundedCornerShape(24.dp),
        color = surfaceColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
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
                        text = event?.title ?: "Nothing active right now",
                        style = MaterialTheme.typography.titleMedium,
                        color = PixelPulseColors.OnAmoled,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when (event) {
                            is PulseEvent.Notification -> if (event.previewRedacted) {
                                "${event.appName} • Hidden for privacy"
                            } else {
                                event.subtitle
                            }
                            is PulseEvent.Media -> event.artist
                            null -> "Tap a state below to preview how it looks."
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
                            contentDescription = if (event is PulseEvent.Notification && event.conversationKey != null) {
                                "Dismiss notification"
                            } else {
                                "Dismiss preview"
                            },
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
                        trackColor = Color.White.copy(alpha = 0.14f)
                    )
                }

                is PulseEvent.Media -> {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (event.source == com.pixelpulse.android.core.events.PulseEventSource.SYSTEM_PUBLIC_API &&
                            onMediaControl != null
                        ) {
                            if (event.canSkipPrevious) {
                                IconButton(onClick = { onMediaControl(MediaControlAction.PREVIOUS) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.SkipPrevious,
                                        contentDescription = "Previous",
                                        tint = PixelPulseColors.OnAmoled
                                    )
                                }
                            }
                            if (event.isPlaying && event.canPause) {
                                IconButton(onClick = { onMediaControl(MediaControlAction.PAUSE) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Pause,
                                        contentDescription = "Pause",
                                        tint = accent
                                    )
                                }
                            } else if (!event.isPlaying && event.canPlay) {
                                IconButton(onClick = { onMediaControl(MediaControlAction.PLAY) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = "Play",
                                        tint = accent
                                    )
                                }
                            }
                            if (event.canSkipNext) {
                                IconButton(onClick = { onMediaControl(MediaControlAction.NEXT) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.SkipNext,
                                        contentDescription = "Next",
                                        tint = PixelPulseColors.OnAmoled
                                    )
                                }
                            }
                        } else {
                            Icon(
                                imageVector = if (event.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        LinearProgressIndicator(
                            progress = { event.progressFraction.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = accent,
                            trackColor = Color.White.copy(alpha = 0.14f)
                        )
                    }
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
                        trackColor = Color.White.copy(alpha = 0.14f)
                    )
                }

                is PulseEvent.Notification -> {
                    Spacer(modifier = Modifier.height(8.dp))
                    val caption = when {
                        event.previewRedacted -> "Message text stays private on your phone."
                        event.isAiSummary -> "AI summary • On-device (${event.messageCount} messages)"
                        else -> event.summaryStatusNote ?: "${event.appName} • ${event.messageCount} message${if (event.messageCount == 1) "" else "s"}"
                    }
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (event.isAiSummary) PixelPulseColors.PulseCyan else PixelPulseColors.PulseMint
                    )
                    if (event.conversationKey != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (event.hasOriginalAction) {
                                    "Tap to open ${event.appName}"
                                } else {
                                    "Original app link unavailable"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = PixelPulseColors.OnAmoledMuted
                            )
                            androidx.compose.material3.TextButton(onClick = onCollapse) {
                                Text("Collapse", color = PixelPulseColors.OnAmoled)
                            }
                        }
                    }
                }

                null -> Unit
            }

            if (queuedCount > 0) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "$queuedCount more waiting",
                    style = MaterialTheme.typography.labelSmall,
                    color = PixelPulseColors.OnAmoledMuted
                )
            }
        }
    }
}

@Composable
private fun AnimatedEqualizerBars(
    color: Color,
    isPlaying: Boolean
) {
    val transition = rememberInfiniteTransition(label = "EqBars")
    val bar1 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse),
        label = "Bar1"
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.9f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Reverse),
        label = "Bar2"
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(380, easing = LinearEasing), RepeatMode.Reverse),
        label = "Bar3"
    )

    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(14.dp)
    ) {
        val heights = if (isPlaying) listOf(bar1, bar2, bar3) else listOf(0.4f, 0.55f, 0.35f)
        heights.forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height((14f * fraction).dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(color)
            )
        }
    }
}

private fun pillColors(surfaceStyle: IslandSurfaceStyle, accent: Color): Pair<Color, Color> =
    when (surfaceStyle) {
        IslandSurfaceStyle.PURE_BLACK -> PixelPulseColors.AmoledBlack to PixelPulseColors.Hairline
        IslandSurfaceStyle.FROSTED_DARK -> PixelPulseColors.SurfaceContainerHigh to PixelPulseColors.Hairline
        IslandSurfaceStyle.SUBTLE_BORDER -> PixelPulseColors.AmoledBlack to accent.copy(alpha = 0.65f)
    }

private fun eventIcon(event: PulseEvent?): ImageVector = when (event) {
    is PulseEvent.Charging -> Icons.Rounded.BatteryChargingFull
    is PulseEvent.Notification -> Icons.Rounded.Notifications
    is PulseEvent.Media -> Icons.Rounded.MusicNote
    is PulseEvent.Timer -> Icons.Rounded.Timer
    null -> Icons.Rounded.Notifications
}

@Composable
private fun eventAccentColor(event: PulseEvent?): Color = when (event) {
    is PulseEvent.Charging -> PixelPulseColors.PulseMint
    is PulseEvent.Notification -> MaterialTheme.colorScheme.primary
    is PulseEvent.Media -> PixelPulseColors.PulseCyan
    is PulseEvent.Timer -> PixelPulseColors.PulseAmber
    null -> MaterialTheme.colorScheme.primary
}

private fun compactTrailingBadge(event: PulseEvent?): String? = when (event) {
    is PulseEvent.Charging -> "${event.batteryPercent}%"
    is PulseEvent.Timer -> {
        val m = event.remainingSeconds / 60
        val s = event.remainingSeconds % 60
        "%d:%02d".format(m, s)
    }
    is PulseEvent.Media -> null
    is PulseEvent.Notification -> "New"
    null -> null
}
