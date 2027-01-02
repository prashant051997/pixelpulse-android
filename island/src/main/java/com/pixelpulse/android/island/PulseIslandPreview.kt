package com.pixelpulse.android.island

import android.graphics.Bitmap
import android.widget.ImageView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pixelpulse.android.core.appearance.AppearancePreferences
import com.pixelpulse.android.core.appearance.IslandAnimationStyle
import com.pixelpulse.android.core.appearance.IslandSurfaceStyle
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.events.PulseEventSource
import com.pixelpulse.android.core.media.MediaControlAction
import com.pixelpulse.android.core.theme.PixelPulseColors

/**
 * Interactive floating island preview matching the minimal Pixel-style overlay:
 * - Idle: compact circular AMOLED-black ring around the camera cutout.
 * - Compact Media: thumbnail artwork LEFT of camera, actual app icon RIGHT of camera.
 *   ZERO song title, artist, waveform, progress bar, or oversized capsule in compact mode.
 * - Compact Notification: one small originating app icon beside the camera.
 * - Expanded Media: artwork, title, artist/channel, and advertised MediaController controls.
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
    mediaArtwork: Bitmap? = null,
    transientNotificationPackage: String? = null,
    transientNotificationAppName: String? = null,
    onOpenNotification: ((String) -> Unit)? = null,
    onOpenMediaApp: (() -> Unit)? = null,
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

                Box(
                    modifier = Modifier.padding(top = (appearance.extraTopSpacingDp * 0.4f).dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    AnimatedContent(
                        targetState = Triple(
                            isExpanded,
                            activeEvent?.id,
                            "${(activeEvent as? PulseEvent.Media)?.artworkVersion ?: 0L}|${transientNotificationPackage.orEmpty()}"
                        ),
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
                    ) { (expanded, _, _) ->
                        if (!expanded) {
                            CompactIslandPill(
                                event = activeEvent,
                                queuedCount = queuedCount,
                                appearance = appearance,
                                mediaArtwork = mediaArtwork,
                                transientNotificationPackage = transientNotificationPackage,
                                transientNotificationAppName = transientNotificationAppName,
                                onClick = {
                                    triggerHaptic()
                                    onToggleExpanded()
                                },
                                onOpenMediaApp = onOpenMediaApp?.let { cb ->
                                    {
                                        triggerHaptic()
                                        cb()
                                    }
                                }
                            )
                        } else {
                            ExpandedIslandSurface(
                                event = activeEvent,
                                queuedCount = queuedCount,
                                appearance = appearance,
                                mediaArtwork = mediaArtwork,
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
                                onOpenMediaApp = onOpenMediaApp?.let { cb ->
                                    {
                                        triggerHaptic()
                                        cb()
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
    mediaArtwork: Bitmap?,
    transientNotificationPackage: String? = null,
    transientNotificationAppName: String? = null,
    onClick: () -> Unit,
    onOpenMediaApp: (() -> Unit)? = null
) {
    val accent = eventAccentColor(event)
    val (surfaceColor, _) = pillColors(appearance.surfaceStyle, accent)

    // Idle state: compact circular camera ring.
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

    // Compact media state: [thumbnail LEFT] [camera CENTER] [app icon RIGHT].
    // Zero title, artist, waveform, progress bar, or wide text capsule.
    if (event is PulseEvent.Media) {
        Surface(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onClick),
            shape = RoundedCornerShape(999.dp),
            color = PixelPulseColors.AmoledBlack
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MediaArtworkOrAppIcon(
                    artwork = mediaArtwork,
                    packageName = event.packageName,
                    size = 22.dp,
                    contentDescription = "Media artwork",
                    modifier = if (onOpenMediaApp != null) {
                        Modifier.clickable(onClick = onOpenMediaApp)
                    } else {
                        Modifier
                    }
                )
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0A0D12))
                )
                AppPackageIcon(
                    packageName = transientNotificationPackage ?: event.packageName,
                    size = 22.dp,
                    contentDescription = transientNotificationAppName ?: event.appName ?: "Media app",
                    modifier = if (onOpenMediaApp != null && transientNotificationPackage == null) {
                        Modifier.clickable(onClick = onOpenMediaApp)
                    } else {
                        Modifier
                    }
                )
            }
        }
        return
    }

    // Compact notification state: ONE small originating app icon beside the camera.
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
            Box(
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
    mediaArtwork: Bitmap?,
    onCollapse: () -> Unit,
    onDismissEvent: (String) -> Unit,
    onOpenNotification: ((String) -> Unit)? = null,
    onOpenMediaApp: (() -> Unit)? = null,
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
                if (event is PulseEvent.Media) {
                    MediaArtworkOrAppIcon(
                        artwork = mediaArtwork,
                        packageName = event.packageName,
                        size = 44.dp,
                        contentDescription = event.appName ?: "Media artwork",
                        cornerRadius = 10.dp,
                        modifier = if (onOpenMediaApp != null) {
                            Modifier.clickable(onClick = onOpenMediaApp)
                        } else {
                            Modifier
                        }
                    )
                } else {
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
                                "Dismiss"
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
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (event.source == PulseEventSource.SYSTEM_PUBLIC_API && onMediaControl != null) {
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
                        }
                        if (event.packageName != null) {
                            AppPackageIcon(
                                packageName = event.packageName,
                                size = 24.dp,
                                contentDescription = event.appName ?: "Open media app",
                                modifier = if (onOpenMediaApp != null) {
                                    Modifier.clickable(onClick = onOpenMediaApp)
                                } else {
                                    Modifier
                                }
                            )
                        }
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
                            TextButton(onClick = onCollapse) {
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
private fun MediaArtworkOrAppIcon(
    artwork: Bitmap?,
    packageName: String?,
    size: Dp,
    contentDescription: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 999.dp
) {
    if (artwork != null && !artwork.isRecycled) {
        Image(
            bitmap = artwork.asImageBitmap(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
        )
    } else {
        AppPackageIcon(
            packageName = packageName,
            size = size,
            contentDescription = contentDescription,
            modifier = modifier,
            cornerRadius = cornerRadius
        )
    }
}

@Composable
private fun AppPackageIcon(
    packageName: String?,
    size: Dp,
    contentDescription: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 999.dp
) {
    if (!packageName.isNullOrBlank()) {
        AndroidView(
            factory = { ctx ->
                ImageView(ctx).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    this.contentDescription = contentDescription
                }
            },
            update = { view ->
                val icon = runCatching { view.context.packageManager.getApplicationIcon(packageName) }.getOrNull()
                if (icon != null) {
                    view.setImageDrawable(icon)
                } else {
                    view.setImageResource(android.R.drawable.ic_media_play)
                }
            },
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
                .background(PixelPulseColors.PulseCyan.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = contentDescription,
                tint = PixelPulseColors.PulseCyan,
                modifier = Modifier.size(size * 0.6f)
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
