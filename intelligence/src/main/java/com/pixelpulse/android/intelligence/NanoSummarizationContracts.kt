package com.pixelpulse.android.intelligence

import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex

/**
 * Understandable user-facing runtime states for on-device Gemini Nano summarization.
 * Never reports [READY] before AICore confirms availability at runtime.
 */
enum class NanoCapabilityState(val label: String) {
    CHECKING("Checking availability"),
    DOWNLOAD_REQUIRED("Download required"),
    DOWNLOADING("Downloading model"),
    READY("Ready"),
    TEMPORARILY_UNAVAILABLE("Temporarily unavailable"),
    UNSUPPORTED("Unsupported"),
    PROCESSING("Processing")
}

data class NanoCapabilityStatus(
    val state: NanoCapabilityState,
    val detail: String,
    val apiName: String = "ML Kit GenAI Summarization API (AICore / Gemini Nano)",
    val downloadedBytes: Long = 0L,
    val totalBytesToDownload: Long = 0L,
    val checkedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Languages officially supported by ML Kit GenAI Summarization API 1.0.0-beta1.
 */
enum class SupportedSummaryLanguage(val bcp47Prefix: String, val displayName: String) {
    ENGLISH("en", "English"),
    JAPANESE("ja", "Japanese"),
    KOREAN("ko", "Korean");

    companion object {
        fun fromLanguageTag(tag: String?): SupportedSummaryLanguage? {
            if (tag.isNullOrBlank()) return null
            val normalized = tag.trim().lowercase(Locale.ROOT)
            val prefix = normalized.substringBefore('-').substringBefore('_')
            return entries.firstOrNull { it.bcp47Prefix == prefix }
        }
    }
}

data class ConversationTurn(
    val sender: String,
    val message: String,
    val timestampMillis: Long = 0L
)

data class NotificationSummaryRequest(
    val conversationKey: String,
    val appName: String,
    val turns: List<ConversationTurn>,
    val languageTag: String? = "en",
    val maxBullets: Int = 1,
    val maxInputChars: Int = DEFAULT_MAX_INPUT_CHARS,
    val allowTruncation: Boolean = true
) {
    companion object {
        // Conservative character ceiling staying comfortably below Gemini Nano's 4,000-token cap.
        const val DEFAULT_MAX_INPUT_CHARS = 10_000
    }
}

sealed interface NotificationSummaryResult {
    data class Success(
        val summaryText: String,
        val bulletCount: Int,
        val inputTurnCount: Int,
        val truncated: Boolean,
        val isAiGenerated: Boolean = true,
        val providerLabel: String = "Gemini Nano (on-device)"
    ) : NotificationSummaryResult

    data object EmptyInput : NotificationSummaryResult

    data class UnsupportedLanguage(
        val languageTag: String
    ) : NotificationSummaryResult

    data class InputTooLong(
        val actualChars: Int,
        val maxChars: Int
    ) : NotificationSummaryResult

    data class Unavailable(
        val capability: NanoCapabilityStatus,
        val reason: String
    ) : NotificationSummaryResult

    data class Error(
        val reason: String,
        val recoverable: Boolean
    ) : NotificationSummaryResult
}

data class PreparedConversationInput(
    val formattedText: String,
    val includedTurnCount: Int,
    val truncated: Boolean
)

/**
 * Pure Kotlin validation, formatting, and truncation helper matching ML Kit's documented
 * `InputType.CONVERSATION` format: `<name>: <message>`.
 */
object ConversationInputFormatter {
    fun prepare(
        turns: List<ConversationTurn>,
        maxChars: Int = NotificationSummaryRequest.DEFAULT_MAX_INPUT_CHARS,
        allowTruncation: Boolean = true
    ): PreparedConversationInput? {
        val cleanTurns = turns.mapNotNull { turn ->
            val msg = turn.message.trim()
            if (msg.isEmpty()) return@mapNotNull null
            val sender = turn.sender.trim().ifEmpty { "Unknown" }
            "$sender: $msg"
        }
        if (cleanTurns.isEmpty()) return null

        val full = cleanTurns.joinToString(separator = "\n")
        if (full.length <= maxChars) {
            return PreparedConversationInput(
                formattedText = full,
                includedTurnCount = cleanTurns.size,
                truncated = false
            )
        }
        if (!allowTruncation) {
            return PreparedConversationInput(
                formattedText = full,
                includedTurnCount = cleanTurns.size,
                truncated = true
            )
        }

        // Prefer the newest turns so recent conversation context is preserved.
        val keptReversed = mutableListOf<String>()
        var usedChars = 0
        for (line in cleanTurns.asReversed()) {
            val separator = if (keptReversed.isEmpty()) 0 else 1
            if (usedChars + separator + line.length <= maxChars) {
                keptReversed.add(line)
                usedChars += separator + line.length
            } else if (keptReversed.isEmpty()) {
                // Single oversized turn: keep head up to maxChars.
                keptReversed.add(line.take(maxChars))
                break
            } else {
                break
            }
        }
        return PreparedConversationInput(
            formattedText = keptReversed.asReversed().joinToString(separator = "\n"),
            includedTurnCount = keptReversed.size,
            truncated = true
        )
    }
}

/**
 * Clean DI boundary for on-device Gemini Nano summarization.
 * Keeps ML Kit beta APIs isolated inside `:intelligence` and easily testable.
 */
interface OnDeviceSummarizationEngine {
    val capability: StateFlow<NanoCapabilityStatus>
    suspend fun checkAvailability(): NanoCapabilityStatus
    suspend fun downloadModel(): NanoCapabilityStatus
    suspend fun summarize(request: NotificationSummaryRequest): NotificationSummaryResult
    fun close() {}
}

/**
 * Safe coordinator for repeated Gemini Nano availability checks across screens and lifecycle
 * resumes:
 * - Prevents concurrent duplicate checks via non-blocking [Mutex.tryLock].
 * - Debounces automatic resume checks while ALWAYS honoring explicit `force = true` requests.
 * - Always restores [isChecking] to `false` on success, failure, or cancellation.
 * - Never triggers automatic model downloads or cloud fallback.
 */
class NanoAvailabilityCoordinator(
    private val engine: OnDeviceSummarizationEngine,
    private val debounceMillis: Long = DEFAULT_DEBOUNCE_MILLIS,
    private val nowMillis: () -> Long = { System.currentTimeMillis() }
) {
    private val mutex = Mutex()
    @Volatile
    private var lastCompletedAtMillis: Long = 0L

    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    private val _status = MutableStateFlow(engine.capability.value)
    val status: StateFlow<NanoCapabilityStatus> = _status.asStateFlow()

    suspend fun check(force: Boolean): NanoCapabilityStatus? {
        if (!force && lastCompletedAtMillis > 0L) {
            val elapsed = nowMillis() - lastCompletedAtMillis
            if (elapsed in 0 until debounceMillis) {
                return null
            }
        }
        if (!mutex.tryLock()) return null

        _isChecking.value = true
        return try {
            val fresh = engine.checkAvailability()
            _status.value = fresh
            lastCompletedAtMillis = nowMillis()
            fresh
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val failed = NanoCapabilityStatus(
                state = NanoCapabilityState.TEMPORARILY_UNAVAILABLE,
                detail = "Couldn't check on-device AI right now (${t.javaClass.simpleName}). Try again.",
                checkedAtMillis = nowMillis()
            )
            _status.value = failed
            lastCompletedAtMillis = 0L
            failed
        } finally {
            _isChecking.value = false
            mutex.unlock()
        }
    }

    fun syncFromEngine(status: NanoCapabilityStatus) {
        _status.value = status
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MILLIS = 10_000L
    }
}
