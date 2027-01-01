package com.pixelpulse.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.pixelpulse.android.PixelPulseUiState
import com.pixelpulse.android.core.events.PulseEvent
import com.pixelpulse.android.core.theme.PixelPulseColors
import com.pixelpulse.android.island.PulseIslandPreviewCard

enum class IslandPreviewPreset(val label: String, val icon: ImageVector) {
    IDLE("Idle", Icons.Rounded.RadioButtonUnchecked),
    NOTIFICATION("Notification", Icons.Rounded.Notifications),
    MUSIC("Music", Icons.Rounded.MusicNote),
    CHARGING("Charging", Icons.Rounded.BatteryChargingFull),
    TIMER("Timer", Icons.Rounded.Timer),
    EXPANDED("Expanded", Icons.Rounded.OpenInFull)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IslandStudioScreen(
    state: PixelPulseUiState,
    initialPreset: IslandPreviewPreset = IslandPreviewPreset.MUSIC,
    onOpenAppearance: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedPreset by remember(initialPreset) { mutableStateOf(initialPreset) }
    var isExpanded by remember(initialPreset) {
        mutableStateOf(initialPreset == IslandPreviewPreset.EXPANDED)
    }

    val previewEvent: PulseEvent? = remember(selectedPreset) {
        when (selectedPreset) {
            IslandPreviewPreset.IDLE -> null
            IslandPreviewPreset.NOTIFICATION -> PulseEvent.Notification(
                id = "preview-ntf",
                appName = "Messages",
                title = "New message",
                subtitle = "Hidden for privacy",
                previewRedacted = true,
                timestampMillis = 0L
            )
            IslandPreviewPreset.MUSIC -> PulseEvent.Media(
                id = "preview-music",
                title = "Midnight Echoes",
                subtitle = "Now playing",
                artist = "Glass Harbor",
                isPlaying = true,
                progressFraction = 0.48f,
                timestampMillis = 0L
            )
            IslandPreviewPreset.CHARGING -> PulseEvent.Charging(
                id = "preview-charge",
                title = "Fast charging",
                subtitle = "About 28 min until full",
                batteryPercent = 64,
                isFastCharging = true,
                timestampMillis = 0L
            )
            IslandPreviewPreset.TIMER -> PulseEvent.Timer(
                id = "preview-timer",
                title = "Tea timer",
                subtitle = "4:30 remaining",
                remainingSeconds = 270,
                totalSeconds = 600,
                timestampMillis = 0L
            )
            IslandPreviewPreset.EXPANDED -> PulseEvent.Media(
                id = "preview-expanded",
                title = "Midnight Echoes",
                subtitle = "Now playing",
                artist = "Glass Harbor",
                isPlaying = true,
                progressFraction = 0.62f,
                timestampMillis = 0L
            )
        }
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
                text = "Island",
                style = MaterialTheme.typography.displaySmall,
                color = PixelPulseColors.OnAmoled
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Preview how your floating island looks in everyday moments.",
                style = MaterialTheme.typography.bodyMedium,
                color = PixelPulseColors.OnAmoledMuted
            )
        }

        // Clearly labeled simulated stage
        item {
            PulseIslandPreviewCard(
                activeEvent = previewEvent,
                queuedCount = if (selectedPreset == IslandPreviewPreset.EXPANDED) 1 else 0,
                isExpanded = isExpanded,
                onToggleExpanded = { isExpanded = !isExpanded },
                onDismissEvent = {
                    selectedPreset = IslandPreviewPreset.IDLE
                    isExpanded = false
                },
                appearance = state.appearance,
                showSimulatedBadge = true,
                helperText = "Simulated preview • Tap the island to ${if (isExpanded) "collapse" else "expand"}"
            )
        }

        // State selector chips
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = PixelPulseColors.SurfaceContainerLow,
                border = BorderStroke(1.dp, PixelPulseColors.Hairline)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Try a state",
                        style = MaterialTheme.typography.titleMedium,
                        color = PixelPulseColors.OnAmoled
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IslandPreviewPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = selectedPreset == preset,
                                onClick = {
                                    selectedPreset = preset
                                    isExpanded = preset == IslandPreviewPreset.EXPANDED
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = preset.icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(preset.label) }
                            )
                        }
                    }
                }
            }
        }

        // Friendly note + Appearance shortcut
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onOpenAppearance,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Customize appearance")
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
