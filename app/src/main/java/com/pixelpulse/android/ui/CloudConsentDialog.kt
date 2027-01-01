package com.pixelpulse.android.ui

import androidx.compose.foundation.BorderStroke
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
import com.pixelpulse.android.core.theme.PixelPulseColors
import com.pixelpulse.android.intelligence.CloudPayloadPreview

@Composable
fun CloudConsentPreviewDialog(
    preview: CloudPayloadPreview,
    cloudAiEnabled: Boolean,
    onApprove: (sensitiveConfirmed: Boolean) -> Unit,
    onDeny: () -> Unit
) {
    var sensitiveConfirmed by remember(preview.previewId) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDeny,
        containerColor = PixelPulseColors.SurfaceContainer,
        title = {
            Text(
                text = "Cloud AI Consent Preview",
                color = PixelPulseColors.OnAmoled
            )
        },
        text = {
            Column {
                Text(
                    text = "Destination: ${preview.destinationHost}",
                    style = MaterialTheme.typography.labelMedium,
                    color = PixelPulseColors.PixelBlue
                )
                Text(
                    text = "Payload: ${preview.payloadBytes} bytes • SHA-256: ${preview.payloadSha256.take(12)}…",
                    style = MaterialTheme.typography.labelSmall,
                    color = PixelPulseColors.OnAmoledMuted
                )
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = PixelPulseColors.AmoledBlack,
                    border = BorderStroke(1.dp, PixelPulseColors.Hairline)
                ) {
                    Text(
                        text = preview.payloadText,
                        style = MaterialTheme.typography.bodySmall,
                        color = PixelPulseColors.OnAmoled,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Detected categories: ${preview.detectedCategories.joinToString { it.label }}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (preview.requiresExplicitSensitiveConsent) {
                        PixelPulseColors.PulseAmber
                    } else {
                        PixelPulseColors.PulseMint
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
                            color = PixelPulseColors.OnAmoled
                        )
                    }
                }
                if (!cloudAiEnabled) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Cloud AI is currently disabled in Settings. Approval is blocked until you enable it explicitly.",
                        style = MaterialTheme.typography.labelSmall,
                        color = PixelPulseColors.PulseCoral
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApprove(sensitiveConfirmed) },
                enabled = cloudAiEnabled && (!preview.requiresExplicitSensitiveConsent || sensitiveConfirmed)
            ) {
                Text("Approve Once")
            }
        },
        dismissButton = {
            TextButton(onClick = onDeny) {
                Text("Deny & Keep Local")
            }
        }
    )
}
