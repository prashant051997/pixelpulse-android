package com.pixelpulse.android.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import com.pixelpulse.android.core.theme.PixelPulseThemeDefaults
import com.pixelpulse.android.intelligence.CloudPayloadPreview

@Composable
fun CloudConsentPreviewDialog(
    preview: CloudPayloadPreview,
    cloudAiEnabled: Boolean,
    onApprove: (sensitiveConfirmed: Boolean) -> Unit,
    onDeny: () -> Unit
) {
    val semantic = PixelPulseThemeDefaults.semanticColors
    var sensitiveConfirmed by remember(preview.previewId) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDeny,
        title = { Text(text = "Cloud AI consent preview") },
        text = {
            Column {
                Text(
                    text = "Destination: ${preview.destinationHost}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Payload: ${preview.payloadBytes} bytes • SHA-256: ${preview.payloadSha256.take(12)}…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    Text(
                        text = preview.payloadText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Detected categories: ${preview.detectedCategories.joinToString { it.label }}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (preview.requiresExplicitSensitiveConsent) {
                        semantic.warning
                    } else {
                        semantic.positive
                    }
                )
                if (preview.requiresExplicitSensitiveConsent) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = sensitiveConfirmed,
                            onCheckedChange = { sensitiveConfirmed = it }
                        )
                        Text(
                            text = "I understand this contains restricted data and approve this single operation only.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (!cloudAiEnabled) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Cloud AI is currently disabled in Settings. Approval is blocked until you enable it explicitly.",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.critical
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApprove(sensitiveConfirmed) },
                enabled = cloudAiEnabled && (!preview.requiresExplicitSensitiveConsent || sensitiveConfirmed)
            ) {
                Text("Approve once")
            }
        },
        dismissButton = {
            TextButton(onClick = onDeny) {
                Text("Keep local")
            }
        }
    )
}
