package com.pixelpulse.android.core.layout

/**
 * Privacy-safe stage-by-stage tap & expansion diagnostic record for the floating island overlay.
 * Never records notification text, sender names, song titles, or personal content.
 */
data class IslandTapDiagnostics(
    val tapReceived: Boolean,
    val targetResolved: String,
    val actionDispatched: String,
    val actionResult: String,
    val failureReason: String? = null,
    val touchEventStage: String = "TAP",
    val actionDownReceived: Boolean = tapReceived,
    val actionUpReceived: Boolean = tapReceived,
    val tapRecognized: Boolean = tapReceived,
    val callbackInvoked: Boolean = actionResult == "DISPATCHED" || actionResult == "COMPLETED",
    val stateUpdated: Boolean = false,
    val windowManagerUpdated: Boolean = false,
    val islandMode: String = "UNKNOWN",
    val windowAttached: Boolean = false,
    val windowBoundsLabel: String? = null,
    val windowFlagsHex: String? = null,
    val dispatchDownCount: Int = 0,
    val dispatchUpCount: Int = 0,
    val timestampMillis: Long = System.currentTimeMillis()
) {
    fun formatPlainText(): String = buildString {
        appendLine("PixelPulse Island Diagnostics")
        appendLine("=============================")
        appendLine("- Stage: $touchEventStage")
        appendLine("- Island mode: $islandMode")
        appendLine("- Window attached: $windowAttached")
        if (!windowBoundsLabel.isNullOrBlank()) {
            appendLine("- Window bounds: $windowBoundsLabel")
        }
        if (!windowFlagsHex.isNullOrBlank()) {
            appendLine("- Window flags: $windowFlagsHex")
        }
        appendLine("- Tap received: $tapReceived")
        appendLine("- ACTION_DOWN received: $actionDownReceived (count=$dispatchDownCount)")
        appendLine("- ACTION_UP received: $actionUpReceived (count=$dispatchUpCount)")
        appendLine("- Tap recognized: $tapRecognized")
        appendLine("- Target resolved: $targetResolved")
        appendLine("- Action dispatched: $actionDispatched")
        appendLine("- Callback invoked: $callbackInvoked")
        appendLine("- State updated: $stateUpdated")
        appendLine("- WindowManager updated: $windowManagerUpdated")
        appendLine("- Action result: $actionResult")
        appendLine("- Failure reason: ${failureReason ?: "none"}")
    }.trimEnd()
}
