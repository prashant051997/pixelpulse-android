package com.pixelpulse.android.intelligence

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests covering Gemini Nano summarization contracts, language guards,
 * conversation formatting/truncation limits, and MlKitGeminiNanoProvider delegation.
 */
class NanoSummarizationTest {

    private class FakeSummarizationEngine(
        initialCapability: NanoCapabilityStatus,
        private val downloadOutcome: NanoCapabilityStatus = initialCapability,
        private val summaryHandler: (NotificationSummaryRequest) -> NotificationSummaryResult = { req ->
            NotificationSummaryResult.Success(
                summaryText = "Summary for ${req.turns.size} turns",
                bulletCount = req.maxBullets.coerceIn(1, 3),
                inputTurnCount = req.turns.size,
                truncated = false
            )
        }
    ) : OnDeviceSummarizationEngine {
        var closed: Boolean = false
        var lastRequest: NotificationSummaryRequest? = null

        private val _capability = MutableStateFlow(initialCapability)
        override val capability: StateFlow<NanoCapabilityStatus> = _capability

        override suspend fun checkAvailability(): NanoCapabilityStatus = _capability.value

        override suspend fun downloadModel(): NanoCapabilityStatus {
            _capability.value = downloadOutcome
            return downloadOutcome
        }

        override suspend fun summarize(request: NotificationSummaryRequest): NotificationSummaryResult {
            lastRequest = request
            return summaryHandler(request)
        }

        override fun close() {
            closed = true
        }
    }

    @Test
    fun nanoCapabilityStatesHaveDistinctUserFacingLabels() {
        val labels = NanoCapabilityState.entries.map { it.label }
        assertEquals(NanoCapabilityState.entries.size, labels.distinct().size)
        assertEquals("Checking availability", NanoCapabilityState.CHECKING.label)
        assertEquals("Download required", NanoCapabilityState.DOWNLOAD_REQUIRED.label)
        assertEquals("Downloading model", NanoCapabilityState.DOWNLOADING.label)
        assertEquals("Ready", NanoCapabilityState.READY.label)
        assertEquals("Temporarily unavailable", NanoCapabilityState.TEMPORARILY_UNAVAILABLE.label)
        assertEquals("Unsupported", NanoCapabilityState.UNSUPPORTED.label)
        assertEquals("Processing", NanoCapabilityState.PROCESSING.label)
    }

    @Test
    fun supportedSummaryLanguageAcceptsEnJaKoAndRejectsOthers() {
        assertEquals(SupportedSummaryLanguage.ENGLISH, SupportedSummaryLanguage.fromLanguageTag("en"))
        assertEquals(SupportedSummaryLanguage.ENGLISH, SupportedSummaryLanguage.fromLanguageTag("en-US"))
        assertEquals(SupportedSummaryLanguage.ENGLISH, SupportedSummaryLanguage.fromLanguageTag("EN_IN"))
        assertEquals(SupportedSummaryLanguage.JAPANESE, SupportedSummaryLanguage.fromLanguageTag("ja-JP"))
        assertEquals(SupportedSummaryLanguage.KOREAN, SupportedSummaryLanguage.fromLanguageTag("ko-KR"))

        assertNull(SupportedSummaryLanguage.fromLanguageTag("fr-FR"))
        assertNull(SupportedSummaryLanguage.fromLanguageTag("hi-IN"))
        assertNull(SupportedSummaryLanguage.fromLanguageTag("es"))
        assertNull(SupportedSummaryLanguage.fromLanguageTag(""))
        assertNull(SupportedSummaryLanguage.fromLanguageTag("   "))
        assertNull(SupportedSummaryLanguage.fromLanguageTag(null))
    }

    @Test
    fun conversationInputFormatterRejectsEmptyOrWhitespaceTurns() {
        assertNull(ConversationInputFormatter.prepare(emptyList()))
        assertNull(
            ConversationInputFormatter.prepare(
                listOf(
                    ConversationTurn(sender = "Alex", message = "   "),
                    ConversationTurn(sender = "Sam", message = "")
                )
            )
        )
    }

    @Test
    fun conversationInputFormatterFormatsSenderColonMessage() {
        val prepared = ConversationInputFormatter.prepare(
            listOf(
                ConversationTurn(sender = "Alex", message = "Meeting moved to 3 PM"),
                ConversationTurn(sender = " ", message = "Got it, thanks!")
            )
        )
        assertNotNull(prepared)
        assertEquals(
            "Alex: Meeting moved to 3 PM\nUnknown: Got it, thanks!",
            prepared!!.formattedText
        )
        assertEquals(2, prepared.includedTurnCount)
        assertFalse(prepared.truncated)
    }

    @Test
    fun conversationInputFormatterKeepsNewestTurnsWhenTruncating() {
        val turns = listOf(
            ConversationTurn("A", "Oldest message that should be dropped first"),
            ConversationTurn("B", "Middle message context"),
            ConversationTurn("C", "Latest urgent update")
        )
        val prepared = ConversationInputFormatter.prepare(
            turns = turns,
            maxChars = 52,
            allowTruncation = true
        )
        assertNotNull(prepared)
        assertTrue(prepared!!.truncated)
        assertTrue(prepared.formattedText.contains("C: Latest urgent update"))
        assertFalse(prepared.formattedText.contains("Oldest message"))
        assertTrue(prepared.formattedText.length <= 52)
    }

    @Test
    fun conversationInputFormatterMarksOversizedWhenTruncationDisabled() {
        val turns = listOf(
            ConversationTurn("A", "1234567890"),
            ConversationTurn("B", "1234567890")
        )
        val prepared = ConversationInputFormatter.prepare(
            turns = turns,
            maxChars = 15,
            allowTruncation = false
        )
        assertNotNull(prepared)
        assertTrue(prepared!!.truncated)
        assertEquals(2, prepared.includedTurnCount)
    }

    @Test
    fun providerMapsAvailabilityStatesAccurately() = runTest {
        val ready = MlKitGeminiNanoProvider(
            FakeSummarizationEngine(NanoCapabilityStatus(NanoCapabilityState.READY, "Ready"))
        )
        assertEquals(LocalModelState.AVAILABLE, ready.checkAvailability().state)

        val downloadable = MlKitGeminiNanoProvider(
            FakeSummarizationEngine(NanoCapabilityStatus(NanoCapabilityState.DOWNLOAD_REQUIRED, "Need download"))
        )
        assertEquals(LocalModelState.DOWNLOADABLE, downloadable.checkAvailability().state)

        val downloading = MlKitGeminiNanoProvider(
            FakeSummarizationEngine(NanoCapabilityStatus(NanoCapabilityState.DOWNLOADING, "Downloading"))
        )
        assertEquals(LocalModelState.DOWNLOADING, downloading.checkAvailability().state)

        val unsupported = MlKitGeminiNanoProvider(
            FakeSummarizationEngine(NanoCapabilityStatus(NanoCapabilityState.UNSUPPORTED, "Unsupported"))
        )
        assertEquals(LocalModelState.UNAVAILABLE, unsupported.checkAvailability().state)

        val tempUnavailable = MlKitGeminiNanoProvider(
            FakeSummarizationEngine(NanoCapabilityStatus(NanoCapabilityState.TEMPORARILY_UNAVAILABLE, "Busy"))
        )
        assertEquals(LocalModelState.CHECK_FAILED, tempUnavailable.checkAvailability().state)
    }

    @Test
    fun providerDelegatesGenerationAndErrorsWithoutCloudFallback() = runTest {
        val successEngine = FakeSummarizationEngine(
            initialCapability = NanoCapabilityStatus(NanoCapabilityState.READY, "Ready")
        )
        val successProvider = MlKitGeminiNanoProvider(successEngine)
        val ok = successProvider.generate(IntelligenceRequest("r1", "Flight delayed 30 mins"))
        assertTrue(ok is IntelligenceResult.Success)
        assertTrue((ok as IntelligenceResult.Success).processedOnDevice)
        assertEquals("r1", successEngine.lastRequest?.conversationKey)

        val emptyProvider = MlKitGeminiNanoProvider(
            FakeSummarizationEngine(
                NanoCapabilityStatus(NanoCapabilityState.READY, "Ready"),
                summaryHandler = { NotificationSummaryResult.EmptyInput }
            )
        )
        assertTrue(emptyProvider.generate(IntelligenceRequest("r2", "")) is IntelligenceResult.Error)

        val langProvider = MlKitGeminiNanoProvider(
            FakeSummarizationEngine(
                NanoCapabilityStatus(NanoCapabilityState.READY, "Ready"),
                summaryHandler = { NotificationSummaryResult.UnsupportedLanguage("fr-FR") }
            )
        )
        val langRes = langProvider.generate(IntelligenceRequest("r3", "Bonjour"))
        assertTrue(langRes is IntelligenceResult.Error)
        assertTrue((langRes as IntelligenceResult.Error).message.contains("fr-FR"))

        val longProvider = MlKitGeminiNanoProvider(
            FakeSummarizationEngine(
                NanoCapabilityStatus(NanoCapabilityState.READY, "Ready"),
                summaryHandler = { NotificationSummaryResult.InputTooLong(12000, 10000) }
            )
        )
        assertTrue(longProvider.generate(IntelligenceRequest("r4", "long")) is IntelligenceResult.Error)

        val unavailProvider = MlKitGeminiNanoProvider(
            FakeSummarizationEngine(
                NanoCapabilityStatus(NanoCapabilityState.DOWNLOAD_REQUIRED, "Download first"),
                summaryHandler = {
                    NotificationSummaryResult.Unavailable(
                        NanoCapabilityStatus(NanoCapabilityState.DOWNLOAD_REQUIRED, "Download first"),
                        "Download first"
                    )
                }
            )
        )
        val unavailRes = unavailProvider.generate(IntelligenceRequest("r5", "Hello"))
        assertTrue(unavailRes is IntelligenceResult.LocalUnavailable)
        assertEquals(LocalModelState.DOWNLOADABLE, (unavailRes as IntelligenceResult.LocalUnavailable).status.state)

        val errorProvider = MlKitGeminiNanoProvider(
            FakeSummarizationEngine(
                NanoCapabilityStatus(NanoCapabilityState.TEMPORARILY_UNAVAILABLE, "AICore busy"),
                summaryHandler = { NotificationSummaryResult.Error("AICore busy", recoverable = true) }
            )
        )
        assertTrue(errorProvider.generate(IntelligenceRequest("r6", "Hi")) is IntelligenceResult.Error)

        successProvider.close()
        assertTrue(successEngine.closed)
    }
}
