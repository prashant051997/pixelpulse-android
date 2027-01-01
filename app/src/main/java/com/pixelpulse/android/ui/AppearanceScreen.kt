package com.pixelpulse.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixelpulse.android.core.appearance.AppearancePreferences
import com.pixelpulse.android.core.appearance.IslandAnimationStyle
import com.pixelpulse.android.core.appearance.IslandSize
import com.pixelpulse.android.core.appearance.IslandSurfaceStyle
import com.pixelpulse.android.core.appearance.ThemeMode
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.island.PulseIslandPreviewCard
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(
    appearance: AppearancePreferences,
    onUpdateAppearance: ((AppearancePreferences) -> AppearancePreferences) -> Unit,
    onResetAppearance: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var previewExpanded by remember { mutableStateOf(false) }

    val sampleMusic = remember {
        PulseEvent.Media(
            id = "appearance-preview",
            title = "Midnight Echoes",
            subtitle = "Preview",
            artist = "Glass Harbor",
            isPlaying = true,
            progressFraction = 0.52f,
            timestampMillis = 0L
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = "Appearance",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onResetAppearance) {
                    Text("Reset")
                }
            }
        }

        item {
            PulseIslandPreviewCard(
                activeEvent = sampleMusic,
                queuedCount = 0,
                isExpanded = previewExpanded,
                onToggleExpanded = { previewExpanded = !previewExpanded },
                onDismissEvent = { previewExpanded = false },
                appearance = appearance,
                showSimulatedBadge = true,
                helperText = "Live preview • Tap the island to test animation"
            )
        }

        item {
            OptionCard(title = "Theme") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = appearance.themeMode == mode,
                            onClick = {
                                if (appearance.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUpdateAppearance { it.copy(themeMode = mode) }
                            },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }
        }

        item {
            OptionCard(title = "Island size") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IslandSize.entries.forEach { size ->
                        FilterChip(
                            selected = appearance.islandSize == size,
                            onClick = {
                                if (appearance.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUpdateAppearance { it.copy(islandSize = size) }
                            },
                            label = { Text(size.label) }
                        )
                    }
                }
            }
        }

        item {
            OptionCard(title = "Animation style") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IslandAnimationStyle.entries.forEach { style ->
                        FilterChip(
                            selected = appearance.animationStyle == style,
                            onClick = {
                                if (appearance.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUpdateAppearance { it.copy(animationStyle = style) }
                            },
                            label = { Text(style.label) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = appearance.animationStyle.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            OptionCard(title = "Surface style") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IslandSurfaceStyle.entries.forEach { surface ->
                        FilterChip(
                            selected = appearance.surfaceStyle == surface,
                            onClick = {
                                if (appearance.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUpdateAppearance { it.copy(surfaceStyle = surface) }
                            },
                            label = { Text(surface.label) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = appearance.surfaceStyle.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            OptionCard(title = "Position and spacing") {
                Text(
                    text = "Idle camera ring margin: ${appearance.idleMarginDp.roundToInt()} dp",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = appearance.idleMarginDp,
                    onValueChange = { value ->
                        onUpdateAppearance { it.copy(idleMarginDp = value) }
                    },
                    valueRange = AppearancePreferences.MIN_IDLE_MARGIN_DP..AppearancePreferences.MAX_IDLE_MARGIN_DP
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Distance below your camera cutout: +${appearance.extraTopSpacingDp.roundToInt()} dp",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = appearance.extraTopSpacingDp,
                    onValueChange = { value ->
                        onUpdateAppearance { it.copy(extraTopSpacingDp = value) }
                    },
                    valueRange = AppearancePreferences.MIN_EXTRA_SPACING_DP..AppearancePreferences.MAX_EXTRA_SPACING_DP
                )
                Text(
                    text = "Always stays anchored to your camera cutout and safe indicators.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Dynamic color",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Match your Pixel wallpaper palette on Android 12+",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = appearance.dynamicColors,
                            onCheckedChange = { enabled ->
                                onUpdateAppearance { it.copy(dynamicColors = enabled) }
                            }
                        )
                    }
                    RowDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Haptics",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Subtle vibration when tapping the island",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = appearance.hapticsEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateAppearance { it.copy(hapticsEnabled = enabled) }
                            }
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun OptionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}
