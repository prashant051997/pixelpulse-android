package com.pixelpulse.android.intelligence

/**
 * Adapter exposing [OnDeviceSummarizationEngine] through the existing [LocalIntelligenceProvider]
 * contract so `IntelligenceRouter` stays decoupled from ML Kit beta classes and extensible
 * for future task-specific or Prompt API providers.
 *
 * Uses NO Prompt API dependency, NO API key, and NO cloud fallback.
 */
class MlKitGeminiNanoProvider(
    private val summarizationEngine: OnDeviceSummarizationEngine
) : LocalIntelligenceProvider {

    override val providerName: String = "ML Kit GenAI Summarization (Gemini Nano)"

    override suspend fun checkAvailability(): LocalAvailabilityStatus =
        summarizationEngine.checkAvailability().toLocalAvailabilityStatus()

    override suspend fun generate(request: IntelligenceRequest): IntelligenceResult {
        val summaryResult = summarizationEngine.summarize(
            NotificationSummaryRequest(
                conversationKey = request.requestId,
                appName = "PixelPulse",
                turns = listOf(ConversationTurn(sender = "Message", message = request.prompt)),
                maxBullets = 1
            )
        )
        return when (summaryResult) {
            is NotificationSummaryResult.Success -> IntelligenceResult.Success(
                text = summaryResult.summaryText,
                providerLabel = summaryResult.providerLabel,
                processedOnDevice = true
            )

            is NotificationSummaryResult.EmptyInput -> IntelligenceResult.Error(
                providerLabel = providerName,
                message = "No text provided to summarize."
            )

            is NotificationSummaryResult.UnsupportedLanguage -> IntelligenceResult.Error(
                providerLabel = providerName,
                message = "Language '${summaryResult.languageTag}' isn't supported yet for on-device summarization."
            )

            is NotificationSummaryResult.InputTooLong -> IntelligenceResult.Error(
                providerLabel = providerName,
                message = "Input exceeds the on-device summarization limit."
            )

            is NotificationSummaryResult.Unavailable -> IntelligenceResult.LocalUnavailable(
                status = summaryResult.capability.toLocalAvailabilityStatus(),
                message = summaryResult.reason
            )

            is NotificationSummaryResult.Error -> IntelligenceResult.Error(
                providerLabel = providerName,
                message = summaryResult.reason
            )
        }
    }

    override fun close() {
        summarizationEngine.close()
    }
}
