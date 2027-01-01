package com.pixelpulse.android.intelligence

enum class DataCategory(
    val label: String,
    val isRestrictedByDefault: Boolean
) {
    GENERAL_PROMPT("General prompt", isRestrictedByDefault = false),
    NOTIFICATION_CONTENT("Notification contents", isRestrictedByDefault = true),
    CLIPBOARD_CONTENT("Clipboard contents", isRestrictedByDefault = true),
    OTP_OR_PASSWORD("OTP or password", isRestrictedByDefault = true),
    PAYMENT_DETAIL("Payment details", isRestrictedByDefault = true),
    PERSONAL_SCREEN_CONTENT("Personal screen content", isRestrictedByDefault = true)
}

data class IntelligenceRequest(
    val requestId: String,
    val prompt: String,
    val declaredCategory: DataCategory = DataCategory.GENERAL_PROMPT,
    val createdAtMillis: Long = System.currentTimeMillis()
)

enum class LocalModelState(val displayName: String) {
    AVAILABLE("Available on-device"),
    DOWNLOADABLE("Supported — model download required"),
    DOWNLOADING("Model downloading via AICore"),
    UNAVAILABLE("Unavailable on this device/runtime"),
    CHECK_FAILED("Availability check failed"),
    NOT_CHECKED("Not yet checked")
}

data class LocalAvailabilityStatus(
    val state: LocalModelState,
    val detail: String,
    val apiName: String = "ML Kit GenAI Prompt API (AICore / Gemini Nano)",
    val checkedAtMillis: Long = System.currentTimeMillis()
)

sealed interface IntelligenceResult {
    data class Success(
        val text: String,
        val providerLabel: String,
        val processedOnDevice: Boolean
    ) : IntelligenceResult

    data class LocalUnavailable(
        val status: LocalAvailabilityStatus,
        val message: String
    ) : IntelligenceResult

    data class CloudDisabled(
        val reason: String
    ) : IntelligenceResult

    data class ConsentRequired(
        val preview: CloudPayloadPreview,
        val reason: String
    ) : IntelligenceResult

    data class Error(
        val providerLabel: String,
        val message: String
    ) : IntelligenceResult
}

interface LocalIntelligenceProvider {
    val providerName: String
    suspend fun checkAvailability(): LocalAvailabilityStatus
    suspend fun generate(request: IntelligenceRequest): IntelligenceResult
    fun close() {}
}

interface GeminiCloudProvider {
    val providerName: String
    suspend fun isConfigured(): Boolean
    suspend fun generateWithApprovedConsent(
        request: IntelligenceRequest,
        ticket: ConsentApprovalTicket
    ): IntelligenceResult
}
