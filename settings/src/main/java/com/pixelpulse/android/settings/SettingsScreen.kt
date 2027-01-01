package com.pixelpulse.android.settings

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.pixelpulse.android.core.registry.FeatureDescriptor
import com.pixelpulse.android.core.registry.FeatureId
import com.pixelpulse.android.core.registry.FeatureRegistry
import com.pixelpulse.android.core.registry.FeatureStatus
import com.pixelpulse.android.core.theme.PixelPulseColors
import com.pixelpulse.android.intelligence.CloudConsentState
import com.pixelpulse.android.intelligence.LocalAvailabilityStatus
import com.pixelpulse.android.intelligence.LocalModelState
import com.pixelpulse.android.island.OverlayRuntimeState

data class SettingsUiState(
    val overlayState: OverlayRuntimeState,
    val localAiStatus: LocalAvailabilityStatus,
    val cloudConsentState: CloudConsentState,
    val hasStoredApiKey: Boolean,
    val featureFlags: Map<FeatureId, Boolean>,
    val isCheckingLocalAi: Boolean = false
)

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onToggleOverlayMaster: (Boolean) -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onCheckLocalAi: () -> Unit,
    onToggleCloudAi: (Boolean) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onTriggerConsentPreviewDemo: () -> Unit,
    onToggleFeatureFlag: (FeatureId, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var showApiKeyDialog by remember { mutableStateOf(false) }
    var showEnableCloudWarning by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Settings & Privacy",
                style = MaterialTheme.typography.headlineSmall,
                color = PixelPulseColors.OnAmoled
            )
            Text(
                text = "Local-first intelligence • Cloud AI disabled by default",
                style = MaterialTheme.typography.bodySmall,
                color = PixelPulseColors.OnAmoledMuted
            )
            Spacer(modifier = Modifier.height(4.dp))
        }

        // Overlay Master Switch
        item {
            SettingsCard(
                title = "Pulse Island Overlay",
                icon = {
                    Icon(
                        Icons.Rounded.Visibility,
                        contentDescription = null,
                        tint = PixelPulseColors.PixelBlue
                    )
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Master overlay switch",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = PixelPulseColors.OnAmoled
                        )
                        Text(
                            text = state.overlayState.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = PixelPulseColors.OnAmoledMuted
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = state.overlayState.masterSwitchEnabled,
                        onCheckedChange = onToggleOverlayMaster
                    )
                }
                if (!state.overlayState.hasPermission) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onOpenOverlayPermission,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Review & Grant Overlay Permission")
                    }
                }
            }
        }

        // On-device AI status
        item {
            val statusColor = when (state.localAiStatus.state) {
                LocalModelState.AVAILABLE -> PixelPulseColors.PulseMint
                LocalModelState.DOWNLOADABLE, LocalModelState.DOWNLOADING -> PixelPulseColors.PulseAmber
                else -> PixelPulseColors.OnAmoledMuted
            }
            SettingsCard(
                title = "On-Device Intelligence (Default)",
                icon = {
                    Icon(
                        Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = statusColor
                    )
                }
            ) {
                Text(
                    text = state.localAiStatus.state.displayName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = statusColor
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = state.localAiStatus.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = PixelPulseColors.OnAmoledMuted
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Provider: ${state.localAiStatus.apiName}. Runtime availability is checked honestly; Pixel 10 support is never assumed.",
                    style = MaterialTheme.typography.labelSmall,
                    color = PixelPulseColors.OnAmoledMuted
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onCheckLocalAi,
                    enabled = !state.isCheckingLocalAi,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (state.isCheckingLocalAi) "Checking AICore runtime..." else "Check Gemini Nano Availability"
                    )
                }
            }
        }

        // Cloud AI disabled by default
        item {
            val cloudOn = state.cloudConsentState.cloudAiEnabled
            SettingsCard(
                title = "Gemini Cloud AI (Optional)",
                icon = {
                    Icon(
                        imageVector = if (cloudOn) Icons.Rounded.CloudQueue else Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = if (cloudOn) PixelPulseColors.PulseAmber else PixelPulseColors.PulseMint
                    )
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (cloudOn) "Enabled (per-operation consent)" else "Disabled (local processing only)",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (cloudOn) PixelPulseColors.PulseAmber else PixelPulseColors.PulseMint
                        )
                        Text(
                            text = "No silent cloud fallback. Every send shows a payload preview first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = PixelPulseColors.OnAmoledMuted
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = cloudOn,
                        onCheckedChange = { enable ->
                            if (enable) {
                                showEnableCloudWarning = true
                            } else {
                                onToggleCloudAi(false)
                            }
                        }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = PixelPulseColors.SurfaceContainerHigh
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Key,
                            contentDescription = null,
                            tint = PixelPulseColors.PixelBlue,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (state.hasStoredApiKey) {
                                "User API key encrypted in Android Keystore (AES-256-GCM)."
                            } else {
                                "No API key stored. Never hardcoded or logged."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = PixelPulseColors.OnAmoled
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showApiKeyDialog = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (state.hasStoredApiKey) "Replace Key" else "Add Key")
                    }
                    if (state.hasStoredApiKey) {
                        OutlinedButton(
                            onClick = onClearApiKey,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = PixelPulseColors.PulseCoral
                            )
                        ) {
                            Text("Clear Key")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onTriggerConsentPreviewDemo,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Test Cloud Consent Preview")
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = state.cloudConsentState.lastDecisionSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = PixelPulseColors.OnAmoledMuted
                )
            }
        }

        // Privacy commitments
        item {
            SettingsCard(
                title = "Non-Negotiable Privacy Guarantees",
                icon = {
                    Icon(
                        Icons.Rounded.Security,
                        contentDescription = null,
                        tint = PixelPulseColors.PulseMint
                    )
                }
            ) {
                val guarantees = listOf(
                    "No advertising SDKs, analytics trackers, or hidden data collection.",
                    "No Accessibility Service workarounds, hidden APIs, or deceptive indicators.",
                    "No unnecessary foreground services or wake locks.",
                    "Notifications, clipboard, OTPs, passwords, payment, and screen data are never uploaded without per-operation approval."
                )
                guarantees.forEach { line ->
                    Text(
                        text = "• $line",
                        style = MaterialTheme.typography.bodySmall,
                        color = PixelPulseColors.OnAmoledMuted,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }

        // Feature registry header
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Module & Feature Registry (${FeatureRegistry.features.size})",
                style = MaterialTheme.typography.titleMedium,
                color = PixelPulseColors.OnAmoled
            )
            Text(
                text = "5 active Phase 1 Gradle modules • Deferred areas kept out of empty modules",
                style = MaterialTheme.typography.bodySmall,
                color = PixelPulseColors.OnAmoledMuted
            )
        }

        items(FeatureRegistry.features, key = { it.id.key }) { descriptor ->
            FeatureFlagRow(
                descriptor = descriptor,
                enabled = state.featureFlags[descriptor.id] ?: descriptor.defaultEnabled,
                onToggle = { onToggleFeatureFlag(descriptor.id, it) }
            )
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }

    if (showEnableCloudWarning) {
        AlertDialog(
            onDismissRequest = { showEnableCloudWarning = false },
            containerColor = PixelPulseColors.SurfaceContainer,
            title = { Text("Enable Optional Gemini Cloud AI?") },
            text = {
                Text(
                    "Cloud AI remains optional. Even when enabled, PixelPulse defaults to on-device AI and never falls back silently to Gemini. Before any cloud request, you will review the exact payload and approve it per operation."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEnableCloudWarning = false
                        onToggleCloudAi(true)
                    }
                ) {
                    Text("Enable Explicitly")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEnableCloudWarning = false }) {
                    Text("Keep Disabled")
                }
            }
        )
    }

    if (showApiKeyDialog) {
        ApiKeyEntryDialog(
            onDismiss = { showApiKeyDialog = false },
            onSave = { key ->
                showApiKeyDialog = false
                onSaveApiKey(key)
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = PixelPulseColors.SurfaceContainerLow,
        border = BorderStroke(1.dp, PixelPulseColors.Hairline)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                icon()
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = PixelPulseColors.OnAmoled
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun FeatureFlagRow(
    descriptor: FeatureDescriptor,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val badgeColor = when (descriptor.status) {
        FeatureStatus.ACTIVE -> PixelPulseColors.PulseMint
        FeatureStatus.SIMULATED -> PixelPulseColors.PixelBlue
        FeatureStatus.DEFERRED -> PixelPulseColors.OnAmoledMuted
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = PixelPulseColors.SurfaceContainerLow,
        border = BorderStroke(1.dp, PixelPulseColors.Hairline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = descriptor.title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PixelPulseColors.OnAmoled
                    )
                    Text(
                        text = descriptor.gradleModule ?: descriptor.status.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = descriptor.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = PixelPulseColors.OnAmoledMuted
                )
                descriptor.requiresPermissionNote?.let { note ->
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall,
                        color = PixelPulseColors.PulseAmber
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = enabled,
                enabled = descriptor.userToggleable,
                onCheckedChange = onToggle
            )
        }
    }
}

@Composable
private fun ApiKeyEntryDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var keyInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PixelPulseColors.SurfaceContainer,
        title = { Text("Store Gemini API Key") },
        text = {
            Column {
                Text(
                    "Your key is encrypted locally using Android Keystore (AES-256-GCM). It is never logged, backed up, or committed to Git.",
                    style = MaterialTheme.typography.bodySmall,
                    color = PixelPulseColors.OnAmoledMuted
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = keyInput,
                    onValueChange = { keyInput = it },
                    label = { Text("User-supplied Gemini API key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(keyInput) },
                enabled = keyInput.isNotBlank()
            ) {
                Text("Encrypt & Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
