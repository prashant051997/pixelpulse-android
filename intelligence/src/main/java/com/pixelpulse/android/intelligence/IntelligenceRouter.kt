package com.pixelpulse.android.intelligence

/**
 * Local-first intelligence router.
 *
 * Non-negotiable invariant:
 * - [routeLocalFirst] NEVER calls [cloudProvider], even when local AI is unavailable
 *   or fails. It reports the runtime unavailability honestly.
 * - Cloud AI is only reachable via [routeToCloudWithConsent], which requires both
 *   explicitly enabled cloud AI AND a valid single-use [ConsentApprovalTicket].
 */
class IntelligenceRouter(
    private val localProvider: LocalIntelligenceProvider,
    private val cloudProvider: GeminiCloudProvider,
    private val consentManager: CloudConsentManager
) {
    suspend fun inspectLocalAvailability(): LocalAvailabilityStatus =
        localProvider.checkAvailability()

    suspend fun routeLocalFirst(request: IntelligenceRequest): IntelligenceResult {
        val status = localProvider.checkAvailability()
        if (status.state != LocalModelState.AVAILABLE) {
            return IntelligenceResult.LocalUnavailable(
                status = status,
                message = "On-device AI is not ready (${status.state.displayName}). No data was sent to the cloud."
            )
        }
        return localProvider.generate(request)
    }

    fun prepareCloudConsentPreview(request: IntelligenceRequest): CloudPayloadPreview =
        consentManager.preparePreview(request)

    suspend fun routeToCloudWithConsent(
        request: IntelligenceRequest,
        ticket: ConsentApprovalTicket?
    ): IntelligenceResult {
        if (!consentManager.isCloudEnabled()) {
            return IntelligenceResult.CloudDisabled(
                reason = "Cloud AI is disabled by default. Enable it explicitly in Settings first."
            )
        }
        if (ticket == null) {
            val preview = consentManager.preparePreview(request)
            return IntelligenceResult.ConsentRequired(
                preview = preview,
                reason = "Per-operation approval is required before sending any content to Gemini cloud."
            )
        }
        if (!consentManager.consumeTicketFor(request, ticket)) {
            val preview = consentManager.preparePreview(request)
            return IntelligenceResult.ConsentRequired(
                preview = preview,
                reason = "Approval ticket is invalid, expired, already used, or payload changed."
            )
        }
        if (!cloudProvider.isConfigured()) {
            return IntelligenceResult.Error(
                providerLabel = cloudProvider.providerName,
                message = "No user-supplied Gemini API key is configured in Android Keystore."
            )
        }
        return cloudProvider.generateWithApprovedConsent(request, ticket)
    }
}
