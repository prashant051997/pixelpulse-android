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

    override suspend fun checkAvailability(): LocalAvailabilityStatus {
        val status = summarizationEngine.checkAvailability()
        val mapped = when (status.state) {
            NanoCapabilityState.READY, NanoCapabilityState.PROCESSING -> LocalModelState.AVAILABLE
            NanoCapabilityState.DOWNLOAD_REQUIRED -> LocalModelState.DOWNLOADABLE
            NanoCapabilityState.DOWNLOADING -> LocalModelState.DOWNLOADING
            NanoCapabilityState.UNSUPPORTED -> LocalModelState.UNAVAILABLE
            NanoCapabilityState.TEMPORARILY_UNAVAILABLE -> LocalModelState.CHECK_FAILED
            NanoCapabilityState.CHECKING -> LocalModelState.NOT_CHECKED
        }
        return LocalAvailabilityStatus(
            state = mapped,
            detail = status.detail,
            apiName = status.apiName,
            checkedAtMillis = status.checkedAtMillis
        )
    }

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

            is NotificationSummaryResult.Unavailable -> {
                val mapped = checkAvailability()
                IntelligenceResult.LocalUnavailable(
                    status = mapped,
                    message = summaryResult.reason
                )
            }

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
