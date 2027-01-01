package com.pixelpulse.android.intelligence

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudConsentAndRouterTest {

    private class FakeLocalProvider(
        private val status: LocalAvailabilityStatus,
        private val result: IntelligenceResult = IntelligenceResult.Success(
            text = "Local reply",
            providerLabel = "FakeLocal",
            processedOnDevice = true
        )
    ) : LocalIntelligenceProvider {
        override val providerName: String = "FakeLocal"
        var generateCalls: Int = 0
        override suspend fun checkAvailability(): LocalAvailabilityStatus = status
        override suspend fun generate(request: IntelligenceRequest): IntelligenceResult {
            generateCalls++
            return result
        }
    }

    private class FakeCloudProvider(
        private val configured: Boolean = true
    ) : GeminiCloudProvider {
        override val providerName: String = "FakeGeminiCloud"
        var cloudCalls: Int = 0
        override suspend fun isConfigured(): Boolean = configured
        override suspend fun generateWithApprovedConsent(
            request: IntelligenceRequest,
            ticket: ConsentApprovalTicket
        ): IntelligenceResult {
            cloudCalls++
            return IntelligenceResult.Success(
                text = "Cloud reply",
                providerLabel = providerName,
                processedOnDevice = false
            )
        }
    }

    @Test
    fun cloudAiIsDisabledByDefault() {
        val consent = CloudConsentManager()
        assertFalse(consent.isCloudEnabled())
        assertFalse(consent.state.value.cloudAiEnabled)
    }

    @Test
    fun localFirstRouterNeverSilentlyFallsBackToCloudWhenLocalUnavailable() = runTest {
        val local = FakeLocalProvider(
            status = LocalAvailabilityStatus(
                state = LocalModelState.UNAVAILABLE,
                detail = "No AICore"
            )
        )
        val cloud = FakeCloudProvider(configured = true)
        val consent = CloudConsentManager().apply { setCloudEnabled(true) }
        val router = IntelligenceRouter(local, cloud, consent)

        val result = router.routeLocalFirst(
            IntelligenceRequest(requestId = "r1", prompt = "Hello")
        )

        assertTrue(result is IntelligenceResult.LocalUnavailable)
        assertEquals(0, local.generateCalls)
        assertEquals(0, cloud.cloudCalls)
    }

    @Test
    fun cloudRouteBlockedWhenCloudDisabledEvenWithPreview() = runTest {
        val local = FakeLocalProvider(
            status = LocalAvailabilityStatus(LocalModelState.UNAVAILABLE, "none")
        )
        val cloud = FakeCloudProvider(configured = true)
        val consent = CloudConsentManager()
        val router = IntelligenceRouter(local, cloud, consent)

        val request = IntelligenceRequest(requestId = "r2", prompt = "Draft a note")
        val result = router.routeToCloudWithConsent(request, ticket = null)

        assertTrue(result is IntelligenceResult.CloudDisabled)
        assertEquals(0, cloud.cloudCalls)
    }

    @Test
    fun sensitiveContentDetectorFlagsOtpPasswordPaymentAndDeclaredCategories() {
        val otpCats = SensitiveContentDetector.detectCategories(
            "Your OTP verification code is 482910",
            DataCategory.GENERAL_PROMPT
        )
        assertTrue(otpCats.contains(DataCategory.OTP_OR_PASSWORD))

        val paymentCats = SensitiveContentDetector.detectCategories(
            "Please check card number 4532 0151 1283 0366",
            DataCategory.GENERAL_PROMPT
        )
        assertTrue(paymentCats.contains(DataCategory.PAYMENT_DETAIL))

        val clipboardCats = SensitiveContentDetector.detectCategories(
            "Plain copied text",
            DataCategory.CLIPBOARD_CONTENT
        )
        assertTrue(clipboardCats.contains(DataCategory.CLIPBOARD_CONTENT))
    }

    @Test
    fun sensitivePayloadRequiresExplicitOverrideConfirmation() = runTest {
        val consent = CloudConsentManager().apply { setCloudEnabled(true) }
        val request = IntelligenceRequest(
            requestId = "r3",
            prompt = "Your one-time passcode is 123456",
            declaredCategory = DataCategory.NOTIFICATION_CONTENT
        )
        val preview = consent.preparePreview(request)
        assertTrue(preview.requiresExplicitSensitiveConsent)

        val rejected = consent.approvePreview(preview, sensitiveDataConfirmed = false)
        assertTrue(rejected is ConsentDecisionResult.Rejected)

        val approved = consent.approvePreview(preview, sensitiveDataConfirmed = true)
        assertTrue(approved is ConsentDecisionResult.Approved)
    }

    @Test
    fun approvalTicketIsSingleUseAndHashBound() = runTest {
        val local = FakeLocalProvider(
            status = LocalAvailabilityStatus(LocalModelState.UNAVAILABLE, "none")
        )
        val cloud = FakeCloudProvider(configured = true)
        val consent = CloudConsentManager().apply { setCloudEnabled(true) }
        val router = IntelligenceRouter(local, cloud, consent)

        val original = IntelligenceRequest(requestId = "r4", prompt = "Summarize weather")
        val preview = consent.preparePreview(original)
        val ticket = (consent.approvePreview(preview, sensitiveDataConfirmed = false) as ConsentDecisionResult.Approved).ticket

        // Tampered payload must be rejected and consume the ticket.
        val tampered = original.copy(prompt = "Summarize weather + secret")
        val tamperedResult = router.routeToCloudWithConsent(tampered, ticket)
        assertTrue(tamperedResult is IntelligenceResult.ConsentRequired)
        assertEquals(0, cloud.cloudCalls)

        // Reuse of the consumed ticket must fail.
        val reuseResult = router.routeToCloudWithConsent(original, ticket)
        assertTrue(reuseResult is IntelligenceResult.ConsentRequired)
        assertEquals(0, cloud.cloudCalls)

        // Fresh ticket succeeds exactly once.
        val freshPreview = consent.preparePreview(original)
        val freshTicket = (consent.approvePreview(freshPreview, sensitiveDataConfirmed = false) as ConsentDecisionResult.Approved).ticket
        val firstOk = router.routeToCloudWithConsent(original, freshTicket)
        assertTrue(firstOk is IntelligenceResult.Success)
        assertEquals(1, cloud.cloudCalls)

        val secondUse = router.routeToCloudWithConsent(original, freshTicket)
        assertTrue(secondUse is IntelligenceResult.ConsentRequired)
        assertEquals(1, cloud.cloudCalls)
    }

    @Test
    fun disablingCloudRevokesPendingTickets() {
        val consent = CloudConsentManager().apply { setCloudEnabled(true) }
        val request = IntelligenceRequest(requestId = "r5", prompt = "Hello world")
        val preview = consent.preparePreview(request)
        val ticket = (consent.approvePreview(preview, sensitiveDataConfirmed = false) as ConsentDecisionResult.Approved).ticket

        consent.setCloudEnabled(false)
        assertFalse(consent.consumeTicketFor(request, ticket))
    }
}
