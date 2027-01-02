package com.pixelpulse.android.core.layout

/**
 * Privacy-safe tap diagnostic event for the floating island overlay.
 * Never records notification text, sender names, song titles, or personal content.
 */
data class IslandTapDiagnostics(
    val tapReceived: Boolean,
    val targetResolved: String,
    val actionDispatched: String,
    val actionResult: String,
    val failureReason: String? = null,
    val timestampMillis: Long = System.currentTimeMillis()
) {
    fun formatPlainText(): String = buildString {
        appendLine("PixelPulse Last Island Tap Diagnostics")
        appendLine("======================================")
        appendLine("- Tap received: $tapReceived")
        appendLine("- Target resolved: $targetResolved")
        appendLine("- Action dispatched: $actionDispatched")
        appendLine("- Action result: $actionResult")
        appendLine("- Failure reason: ${failureReason ?: "none"}")
    }.trimEnd()
}
