package com.pixelpulse.android.intelligence

import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CloudPayloadPreview(
    val previewId: String,
    val requestId: String,
    val payloadText: String,
    val payloadSha256: String,
    val payloadBytes: Int,
    val destinationHost: String,
    val detectedCategories: Set<DataCategory>,
    val requiresExplicitSensitiveConsent: Boolean,
    val createdAtMillis: Long
)

data class ConsentApprovalTicket(
    val ticketId: String,
    val previewId: String,
    val requestId: String,
    val payloadSha256: String,
    val sensitiveOverrideConfirmed: Boolean,
    val approvedAtMillis: Long
)

data class CloudConsentState(
    val cloudAiEnabled: Boolean = false,
    val pendingPreview: CloudPayloadPreview? = null,
    val lastDecisionSummary: String = "Cloud AI is disabled. Local processing is the default."
)

/**
 * Lightweight, zero-upload local detector that flags likely sensitive user data
 * before any cloud consent preview is shown.
 */
object SensitiveContentDetector {
    private val otpHintRegex = Regex("""(?i)\b(otp|one[- ]time|verification code|2fa|passcode|pin)\b""")
    private val passwordHintRegex = Regex("""(?i)\b(password|passphrase|secret key|private key|api[_ -]?key|AIza[0-9A-Za-z\-_]{10,})\b""")
    private val paymentHintRegex = Regex("""(?i)\b(cvv|cvc|iban|routing number|card number|expir(y|ation)|credit card|debit card|upi)\b""")
    private val cardNumberRegex = Regex("""\b(?:\d[ -]*?){13,19}\b""")
    private val codeDigitRegex = Regex("""\b\d{4,8}\b""")

    fun detectCategories(
        text: String,
        declaredCategory: DataCategory
    ): Set<DataCategory> = buildSet {
        if (declaredCategory != DataCategory.GENERAL_PROMPT) {
            add(declaredCategory)
        }
        val hasOtpHint = otpHintRegex.containsMatchIn(text) && codeDigitRegex.containsMatchIn(text)
        if (hasOtpHint || passwordHintRegex.containsMatchIn(text)) {
            add(DataCategory.OTP_OR_PASSWORD)
        }
        if (paymentHintRegex.containsMatchIn(text) || looksLikeCardNumber(text)) {
            add(DataCategory.PAYMENT_DETAIL)
        }
        if (isEmpty()) {
            add(DataCategory.GENERAL_PROMPT)
        }
    }

    private fun looksLikeCardNumber(text: String): Boolean {
        return cardNumberRegex.findAll(text).any { match ->
            val digits = match.value.filter(Char::isDigit)
            digits.length in 13..19
        }
    }
}

sealed interface ConsentDecisionResult {
    data class Approved(val ticket: ConsentApprovalTicket) : ConsentDecisionResult
    data class Rejected(val reason: String) : ConsentDecisionResult
}

/**
 * Enforces non-negotiable cloud AI consent policy:
 * 1. Cloud AI is disabled by default until explicitly enabled by the user.
 * 2. Every cloud call requires inspecting a payload preview and approving it.
 * 3. Restricted categories (notifications, clipboard, OTPs/passwords, payment,
 *    personal screen content) require explicit per-operation acknowledgement.
 * 4. Approval tickets are single-use and bound to the exact SHA-256 payload digest.
 */
class CloudConsentManager(
    private val destinationHost: String = "generativelanguage.googleapis.com",
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = { UUID.randomUUID().toString() }
) {
    private val _state = MutableStateFlow(CloudConsentState())
    val state: StateFlow<CloudConsentState> = _state.asStateFlow()

    private val activeTickets = mutableMapOf<String, ConsentApprovalTicket>()

    fun isCloudEnabled(): Boolean = _state.value.cloudAiEnabled

    fun setCloudEnabled(enabled: Boolean) {
        if (!enabled) {
            activeTickets.clear()
        }
        _state.value = CloudConsentState(
            cloudAiEnabled = enabled,
            pendingPreview = if (enabled) _state.value.pendingPreview else null,
            lastDecisionSummary = if (enabled) {
                "Cloud AI enabled by user. Per-operation payload consent is still required."
            } else {
                "Cloud AI disabled. Pending approvals revoked. Local processing only."
            }
        )
    }

    fun preparePreview(request: IntelligenceRequest): CloudPayloadPreview {
        val categories = SensitiveContentDetector.detectCategories(
            text = request.prompt,
            declaredCategory = request.declaredCategory
        )
        val requiresSensitiveConfirm = categories.any { it.isRestrictedByDefault }
        val preview = CloudPayloadPreview(
            previewId = idGenerator(),
            requestId = request.requestId,
            payloadText = request.prompt,
            payloadSha256 = sha256Hex(request.prompt),
            payloadBytes = request.prompt.toByteArray(Charsets.UTF_8).size,
            destinationHost = destinationHost,
            detectedCategories = categories,
            requiresExplicitSensitiveConsent = requiresSensitiveConfirm,
            createdAtMillis = clock()
        )
        _state.value = _state.value.copy(
            pendingPreview = preview,
            lastDecisionSummary = if (requiresSensitiveConfirm) {
                "Preview ready — contains restricted data categories; explicit acknowledgement required."
            } else {
                "Preview ready — waiting for explicit user approval."
            }
        )
        return preview
    }

    fun approvePreview(
        preview: CloudPayloadPreview,
        sensitiveDataConfirmed: Boolean
    ): ConsentDecisionResult {
        if (!_state.value.cloudAiEnabled) {
            return ConsentDecisionResult.Rejected(
                "Cloud AI is disabled. Enable it explicitly in Settings before approving cloud calls."
            )
        }
        if (preview.requiresExplicitSensitiveConsent && !sensitiveDataConfirmed) {
            return ConsentDecisionResult.Rejected(
                "Explicit confirmation is required before sending restricted data categories to the cloud."
            )
        }
        val ticket = ConsentApprovalTicket(
            ticketId = idGenerator(),
            previewId = preview.previewId,
            requestId = preview.requestId,
            payloadSha256 = preview.payloadSha256,
            sensitiveOverrideConfirmed = sensitiveDataConfirmed,
            approvedAtMillis = clock()
        )
        activeTickets[ticket.ticketId] = ticket
        _state.value = _state.value.copy(
            pendingPreview = null,
            lastDecisionSummary = "Single-use cloud approval issued for request ${preview.requestId.take(8)}."
        )
        return ConsentDecisionResult.Approved(ticket)
    }

    fun denyPreview(preview: CloudPayloadPreview) {
        _state.value = _state.value.copy(
            pendingPreview = if (_state.value.pendingPreview?.previewId == preview.previewId) null else _state.value.pendingPreview,
            lastDecisionSummary = "Cloud send denied by user. Nothing was uploaded."
        )
    }

    /**
     * Atomically validates and consumes a single-use approval ticket bound to [request].
     */
    fun consumeTicketFor(
        request: IntelligenceRequest,
        ticket: ConsentApprovalTicket
    ): Boolean {
        if (!_state.value.cloudAiEnabled) return false
        val stored = activeTickets.remove(ticket.ticketId) ?: return false
        if (stored != ticket) return false
        if (stored.requestId != request.requestId) return false
        val requestHash = sha256Hex(request.prompt)
        if (stored.payloadSha256 != requestHash) return false

        val detected = SensitiveContentDetector.detectCategories(
            text = request.prompt,
            declaredCategory = request.declaredCategory
        )
        val requiresSensitive = detected.any { it.isRestrictedByDefault }
        if (requiresSensitive && !stored.sensitiveOverrideConfirmed) {
            return false
        }
        return true
    }

    companion object {
        fun sha256Hex(value: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(value.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
