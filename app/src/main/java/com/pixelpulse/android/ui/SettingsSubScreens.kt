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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import android.widget.ImageView
import androidx.compose.foundation.layout.size
import androidx.compose.ui.viewinterop.AndroidView
import com.pixelpulse.android.BuildConfig
import com.pixelpulse.android.PixelPulseUiState
import com.pixelpulse.android.R
import com.pixelpulse.android.core.automation.AutomationProposal
import com.pixelpulse.android.core.automation.ProposalStatus
import com.pixelpulse.android.core.registry.FeatureDescriptor
import com.pixelpulse.android.core.registry.FeatureId
import com.pixelpulse.android.core.registry.FeatureRegistry
import com.pixelpulse.android.core.registry.FeatureStatus
import com.pixelpulse.android.core.theme.PixelPulseColors
import com.pixelpulse.android.intelligence.LocalModelState
import com.pixelpulse.android.island.PulseIslandPreviewCard

/**
 * Friendly Privacy summary sub-screen.
 */
@Composable
fun PrivacyScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text("Privacy", style = MaterialTheme.typography.headlineSmall, color = PixelPulseColors.OnAmoled)
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = PixelPulseColors.SurfaceContainerLow,
                border = BorderStroke(1.dp, PixelPulseColors.Hairline)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Built to stay on your phone",
                        style = MaterialTheme.typography.titleMedium,
                        color = PixelPulseColors.PulseMint
                    )
                    listOf(
                        "No ads, no analytics trackers, and no hidden data collection.",
                        "Your notifications, clipboard, passwords, codes, and payment details are never uploaded without asking you first.",
                        "Cloud AI stays completely off unless you turn it on yourself.",
                        "Smart suggestions always wait for your tap before taking action.",
                        "No accessibility workarounds or hidden Android APIs."
                    ).forEach { line ->
                        Text(
                            text = "• $line",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PixelPulseColors.OnAmoled
                        )
                    }
                }
            }
        }
    }
}

/**
 * Simple, non-technical AI Preferences sub-screen.
 */
@Composable
fun AiPreferencesScreen(
    state: PixelPulseUiState,
    onToggleCloudAi: (Boolean) -> Unit,
    onToggleLocalAiFlag: (Boolean) -> Unit,
    onOpenAdvanced: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showEnableCloudDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text("AI preferences", style = MaterialTheme.typography.headlineSmall, color = PixelPulseColors.OnAmoled)
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = PixelPulseColors.SurfaceContainerLow,
                border = BorderStroke(1.dp, PixelPulseColors.Hairline)
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "On-device AI",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = PixelPulseColors.OnAmoled
                            )
                            Text(
                                "Private processing directly on your phone whenever supported.",
                                style = MaterialTheme.typography.bodySmall,
                                color = PixelPulseColors.OnAmoledMuted
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = state.featureFlags[FeatureId.INTELLIGENCE] ?: true,
                            onCheckedChange = onToggleLocalAiFlag
                        )
                    }
                    RowDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Optional Gemini cloud AI",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = PixelPulseColors.OnAmoled
                            )
                            Text(
                                "Off by default. Always shows what would be sent and asks before uploading.",
                                style = MaterialTheme.typography.bodySmall,
                                color = PixelPulseColors.OnAmoledMuted
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = state.cloudConsentState.cloudAiEnabled,
                            onCheckedChange = { enable ->
                                if (enable) showEnableCloudDialog = true else onToggleCloudAi(false)
                            }
                        )
                    }
                }
            }
        }

        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenAdvanced),
                shape = RoundedCornerShape(20.dp),
                color = PixelPulseColors.SurfaceContainerLow,
                border = BorderStroke(1.dp, PixelPulseColors.Hairline)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Advanced provider settings",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = PixelPulseColors.OnAmoled
                        )
                        Text(
                            "API key, runtime status check, and consent preview",
                            style = MaterialTheme.typography.bodySmall,
                            color = PixelPulseColors.OnAmoledMuted
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = PixelPulseColors.OnAmoledMuted)
                }
            }
        }
    }

    if (showEnableCloudDialog) {
        AlertDialog(
            onDismissRequest = { showEnableCloudDialog = false },
            containerColor = PixelPulseColors.SurfaceContainer,
            title = { Text("Turn on optional Gemini cloud AI?") },
            text = {
                Text(
                    "PixelPulse still prefers on-device AI and never sends data automatically. You will review and approve each request before anything leaves your phone."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showEnableCloudDialog = false
                    onToggleCloudAi(true)
                }) {
                    Text("Turn on")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEnableCloudDialog = false }) {
                    Text("Keep off")
                }
            }
        )
    }
}

/**
 * Simple About PixelPulse screen.
 */
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text("About PixelPulse", style = MaterialTheme.typography.headlineSmall, color = PixelPulseColors.OnAmoled)
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = PixelPulseColors.SurfaceContainerLow,
                border = BorderStroke(1.dp, PixelPulseColors.Hairline)
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                ImageView(ctx).apply {
                                    setImageResource(R.mipmap.ic_launcher_round)
                                    contentDescription = "PixelPulse app icon"
                                    scaleType = ImageView.ScaleType.FIT_CENTER
                                }
                            },
                            modifier = Modifier.size(56.dp)
                        )
                        Column {
                            Text("PixelPulse 2.0", style = MaterialTheme.typography.titleMedium, color = PixelPulseColors.OnAmoled)
                            Text(
                                "Version ${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.bodySmall,
                                color = PixelPulseColors.OnAmoledMuted
                            )
                        }
                    }
                    Text("A privacy-first floating island and smart assistant designed for Google Pixel.", style = MaterialTheme.typography.bodyMedium, color = PixelPulseColors.OnAmoledMuted)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("Built with Kotlin, Jetpack Compose, and Material 3.", style = MaterialTheme.typography.bodySmall, color = PixelPulseColors.OnAmoledMuted)
                    Text("No ads • No trackers • Local-first by design", style = MaterialTheme.typography.labelSmall, color = PixelPulseColors.PulseMint)
                }
            }
        }
    }
}

/**
 * Advanced settings: holds technical AI provider info, Keystore API key management,
 * cloud consent preview test, and entry to Developer Tools.
 */
@Composable
fun AdvancedSettingsScreen(
    state: PixelPulseUiState,
    onCheckLocalAi: () -> Unit,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onTriggerConsentPreviewDemo: () -> Unit,
    onOpenDeveloperTools: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showApiKeyDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text("Advanced", style = MaterialTheme.typography.headlineSmall, color = PixelPulseColors.OnAmoled)
            }
        }

        // Technical AI provider info
        item {
            val statusColor = when (state.localAiStatus.state) {
                LocalModelState.AVAILABLE -> PixelPulseColors.PulseMint
                LocalModelState.DOWNLOADABLE, LocalModelState.DOWNLOADING -> PixelPulseColors.PulseAmber
                else -> PixelPulseColors.OnAmoledMuted
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = PixelPulseColors.SurfaceContainerLow,
                border = BorderStroke(1.dp, PixelPulseColors.Hairline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = statusColor)
                        Text("On-device AI runtime", style = MaterialTheme.typography.titleMedium, color = PixelPulseColors.OnAmoled)
                    }
                    Text(state.localAiStatus.state.displayName, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = statusColor)
                    Text(state.localAiStatus.detail, style = MaterialTheme.typography.bodySmall, color = PixelPulseColors.OnAmoledMuted)
                    Text("Provider: ${state.localAiStatus.apiName}", style = MaterialTheme.typography.labelSmall, color = PixelPulseColors.OnAmoledMuted)
                    OutlinedButton(
                        onClick = onCheckLocalAi,
                        enabled = !state.isCheckingLocalAi,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (state.isCheckingLocalAi) "Checking AICore runtime..." else "Check Gemini Nano availability")
                    }
                }
            }
        }

        // Keystore API key & consent preview
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = PixelPulseColors.SurfaceContainerLow,
                border = BorderStroke(1.dp, PixelPulseColors.Hairline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Optional Gemini API key", style = MaterialTheme.typography.titleMedium, color = PixelPulseColors.OnAmoled)
                    }
                    Text(
                        if (state.hasStoredApiKey) "Encrypted in Android Keystore (AES-256-GCM)." else "No key stored. Never logged or committed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PixelPulseColors.OnAmoledMuted
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showApiKeyDialog = true }, modifier = Modifier.weight(1f)) {
                            Text(if (state.hasStoredApiKey) "Replace key" else "Add key")
                        }
                        if (state.hasStoredApiKey) {
                            OutlinedButton(
                                onClick = onClearApiKey,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PixelPulseColors.PulseCoral)
                            ) {
                                Text("Clear key")
                            }
                        }
                    }
                    OutlinedButton(onClick = onTriggerConsentPreviewDemo, modifier = Modifier.fillMaxWidth()) {
                        Text("Preview cloud consent gate")
                    }
                    Text(state.cloudConsentState.lastDecisionSummary, style = MaterialTheme.typography.labelSmall, color = PixelPulseColors.OnAmoledMuted)
                }
            }
        }

        // Developer Tools link
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenDeveloperTools),
                shape = RoundedCornerShape(24.dp),
                color = PixelPulseColors.SurfaceContainerLow,
                border = BorderStroke(1.dp, PixelPulseColors.Hairline)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Code, contentDescription = null, tint = PixelPulseColors.OnAmoledMuted)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Developer tools", style = MaterialTheme.typography.titleMedium, color = PixelPulseColors.OnAmoled)
                        Text("Test Lab, simulated events, execution logs, and module flags", style = MaterialTheme.typography.bodySmall, color = PixelPulseColors.OnAmoledMuted)
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = PixelPulseColors.OnAmoledMuted)
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }

    if (showApiKeyDialog) {
        var keyInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showApiKeyDialog = false },
            containerColor = PixelPulseColors.SurfaceContainer,
            title = { Text("Store Gemini API key") },
            text = {
                Column {
                    Text(
                        "Encrypted locally with Android Keystore (AES-256-GCM). Never logged or backed up.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PixelPulseColors.OnAmoledMuted
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        label = { Text("Gemini API key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showApiKeyDialog = false
                        onSaveApiKey(keyInput)
                    },
                    enabled = keyInput.isNotBlank()
                ) { Text("Encrypt & save") }
            },
            dismissButton = {
                TextButton(onClick = { showApiKeyDialog = false }) { Text("Cancel") }
            }
        )
    }
}

/**
 * Isolated Developer Tools screen containing all Phase 1 testing & diagnostic functionality:
 * Test Lab simulations, PulseQueue state, automation proposals/logs, overlay diagnostics,
 * and internal FeatureRegistry module flags.
 */
@Composable
fun DeveloperToolsScreen(
    state: PixelPulseUiState,
    onToggleIslandExpanded: () -> Unit,
    onDismissEvent: (String) -> Unit,
    onClearAllEvents: () -> Unit,
    onSimulateCharging: (Int, Boolean) -> Unit,
    onSimulateNotification: () -> Unit,
    onSimulateMedia: () -> Unit,
    onSimulateTimer: () -> Unit,
    onApproveProposal: (String) -> Unit,
    onDismissProposal: (String) -> Unit,
    onToggleFeatureFlag: (FeatureId, Boolean) -> Unit,
    onCopyCameraDiagnostics: () -> Unit,
    onRefreshCameraDiagnostics: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val diagnosticsText = state.overlayState.diagnostics?.formatPlainText()
        ?: "Diagnostics unavailable — tap Refresh."

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text("Developer tools", style = MaterialTheme.typography.headlineSmall, color = PixelPulseColors.OnAmoled, modifier = Modifier.weight(1f))
                TextButton(onClick = onClearAllEvents) { Text("Clear") }
            }
        }

        // Camera alignment diagnostics card + copy button
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = PixelPulseColors.SurfaceContainerLow,
                border = BorderStroke(1.dp, PixelPulseColors.Hairline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Camera alignment diagnostics",
                            style = MaterialTheme.typography.titleMedium,
                            color = PixelPulseColors.PulseCyan
                        )
                        TextButton(onClick = onRefreshCameraDiagnostics) {
                            Text("Refresh")
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = PixelPulseColors.AmoledBlack,
                        border = BorderStroke(1.dp, PixelPulseColors.Hairline)
                    ) {
                        Text(
                            text = diagnosticsText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                            ),
                            color = PixelPulseColors.OnAmoled,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Button(
                        onClick = onCopyCameraDiagnostics,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("COPY CAMERA ALIGNMENT DIAGNOSTICS")
                    }
                }
            }
        }

        item {
            PulseIslandPreviewCard(
                activeEvent = state.routingState.activeEvent,
                queuedCount = state.routingState.queuedEvents.size,
                isExpanded = state.routingState.isExpanded,
                onToggleExpanded = onToggleIslandExpanded,
                onDismissEvent = onDismissEvent,
                appearance = state.appearance,
                showSimulatedBadge = true
            )
        }

        // Test Lab simulations
        item {
            Text("Simulate events (Test Lab)", style = MaterialTheme.typography.titleMedium, color = PixelPulseColors.OnAmoled)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DevSimButton("Charge 22%", Icons.Rounded.BatteryChargingFull, { onSimulateCharging(22, true) }, Modifier.weight(1f))
                DevSimButton("Notification", Icons.Rounded.Notifications, onSimulateNotification, Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DevSimButton("Media", Icons.Rounded.MusicNote, onSimulateMedia, Modifier.weight(1f))
                DevSimButton("Timer", Icons.Rounded.Timer, onSimulateTimer, Modifier.weight(1f))
            }
        }

        // Proposals & execution log
        item {
            Text("Automation proposals (${state.automationState.pendingProposals.size})", style = MaterialTheme.typography.titleMedium, color = PixelPulseColors.OnAmoled)
        }
        items(state.automationState.pendingProposals, key = { it.proposalId }) { proposal ->
            DevProposalCard(
                proposal = proposal,
                onApprove = { onApproveProposal(proposal.proposalId) },
                onDismiss = { onDismissProposal(proposal.proposalId) }
            )
        }

        if (state.automationState.executionHistory.isNotEmpty()) {
            item {
                Text("Execution logs", style = MaterialTheme.typography.titleMedium, color = PixelPulseColors.OnAmoled)
            }
            items(state.automationState.executionHistory.take(10)) { record ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = PixelPulseColors.SurfaceContainerLow,
                    border = BorderStroke(1.dp, PixelPulseColors.Hairline)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            "${record.actionLabel} • ${record.status.name}",
                            style = MaterialTheme.typography.labelMedium,
                            color = when (record.status) {
                                ProposalStatus.APPROVED_EXECUTED -> PixelPulseColors.PulseMint
                                ProposalStatus.DISMISSED -> PixelPulseColors.OnAmoledMuted
                                else -> PixelPulseColors.PulseAmber
                            }
                        )
                        Text(record.message, style = MaterialTheme.typography.bodySmall, color = PixelPulseColors.OnAmoledMuted)
                    }
                }
            }
        }

        // Internal FeatureRegistry
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text("Module & feature registry (${FeatureRegistry.features.size})", style = MaterialTheme.typography.titleMedium, color = PixelPulseColors.OnAmoled)
        }
        items(FeatureRegistry.features, key = { it.id.key }) { descriptor ->
            DevFlagRow(
                descriptor = descriptor,
                enabled = state.featureFlags[descriptor.id] ?: descriptor.defaultEnabled,
                onToggle = { onToggleFeatureFlag(descriptor.id, it) }
            )
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun DevSimButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = PixelPulseColors.SurfaceContainerLow,
        border = BorderStroke(1.dp, PixelPulseColors.Hairline)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelMedium, color = PixelPulseColors.OnAmoled)
        }
    }
}

@Composable
private fun DevProposalCard(
    proposal: AutomationProposal,
    onApprove: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = PixelPulseColors.SurfaceContainerLow,
        border = BorderStroke(1.dp, PixelPulseColors.PulseAmber.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(proposal.proposedAction.label, style = MaterialTheme.typography.titleMedium, color = PixelPulseColors.OnAmoled)
            Text("Why: ${proposal.rationale}", style = MaterialTheme.typography.bodySmall, color = PixelPulseColors.OnAmoledMuted)
            Text("Affected: ${proposal.proposedAction.affectedAppOrData}", style = MaterialTheme.typography.labelSmall, color = PixelPulseColors.PulseCyan)
            Text("API: ${proposal.proposedAction.publicApiContract}", style = MaterialTheme.typography.labelSmall, color = PixelPulseColors.OnAmoledMuted)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onApprove, modifier = Modifier.weight(1f)) { Text("Approve") }
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Dismiss") }
            }
        }
    }
}

@Composable
private fun DevFlagRow(
    descriptor: FeatureDescriptor,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val badgeColor = when (descriptor.status) {
        FeatureStatus.ACTIVE -> PixelPulseColors.PulseMint
        FeatureStatus.SIMULATED -> MaterialTheme.colorScheme.primary
        FeatureStatus.DEFERRED -> PixelPulseColors.OnAmoledMuted
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = PixelPulseColors.SurfaceContainerLow,
        border = BorderStroke(1.dp, PixelPulseColors.Hairline)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "${descriptor.title} (${descriptor.gradleModule ?: descriptor.status.label})",
                    style = MaterialTheme.typography.labelMedium,
                    color = badgeColor
                )
                Text(descriptor.description, style = MaterialTheme.typography.bodySmall, color = PixelPulseColors.OnAmoledMuted)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(checked = enabled, enabled = descriptor.userToggleable, onCheckedChange = onToggle)
        }
    }
}
