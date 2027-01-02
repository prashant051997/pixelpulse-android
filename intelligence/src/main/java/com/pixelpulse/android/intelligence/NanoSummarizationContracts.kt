package com.pixelpulse.android.intelligence

import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex

/**
 * Authoritative user-facing runtime availability states for on-device Gemini Nano summarization.
 * Never reports [READY] before ML Kit / AICore confirms availability at runtime.
 *
 * [PROCESSING] is retained strictly for backwards compatibility with existing unit tests;
 * active inference progress is tracked separately via [NanoOperationStatus].
 */
enum class NanoCapabilityState(val label: String) {
    UNKNOWN("Unknown"),
    CHECKING("Checking availability"),
    READY("Ready"),
    DOWNLOAD_REQUIRED("Download required"),
    DOWNLOADING("Downloading model"),
    UNSUPPORTED("Unsupported"),
    TEMPORARILY_UNAVAILABLE("Temporarily unavailable"),
    ERROR("Error"),
    PROCESSING("Processing")
}

/**
 * Active on-device AI operation status, kept separate from last-known availability state
 * so verified [NanoCapabilityState.READY] stays visible during refresh or summarization.
 */
enum class NanoOperationStatus(val label: String) {
    IDLE("Idle"),
    CHECKING("Checking Gemini Nano availability…"),
    DOWNLOADING("Downloading model…"),
    SUMMARIZING("Summarizing on-device…")
}

/**
 * Lifecycle state of the underlying ML Kit `Summarizer` handle.
 */
enum class NanoLifecycleState(val label: String) {
    UNINITIALIZED("Uninitialized"),
    ACTIVE("Active"),
    RETIRED_RETRYABLE("Retired (will recreate on next request)"),
    CLOSED("Closed")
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
 * Privacy-safe diagnostics snapshot for Gemini Nano / ML Kit GenAI Summarization.
 * Never contains notification text, summaries, prompts, or any user content.
 */
data class GeminiNanoDiagnostics(
    val mlKitVersion: String = MLKIT_SUMMARIZATION_VERSION,
    val androidSdkInt: Int = 0,
    val availabilityState: NanoCapabilityState = NanoCapabilityState.UNKNOWN,
    val lastKnownVerifiedState: NanoCapabilityState = NanoCapabilityState.UNKNOWN,
    val operationStatus: NanoOperationStatus = NanoOperationStatus.IDLE,
    val lifecycleState: NanoLifecycleState = NanoLifecycleState.UNINITIALIZED,
    val lastRefreshError: String? = null,
    val lastExceptionClass: String? = null,
    val lastExceptionCode: Int? = null,
    val lastExceptionMessage: String? = null,
    val lastStackTrace: String? = null,
    val checkedAtMillis: Long = 0L
) {
    fun formatPlainText(): String = buildString {
        appendLine("PixelPulse Gemini Nano Diagnostics")
        appendLine("==================================")
        appendLine("- ML Kit dependency: $mlKitVersion")
        appendLine("- Android SDK: $androidSdkInt")
        appendLine("- Availability state: ${availabilityState.name}")
        appendLine("- Last-known verified state: ${lastKnownVerifiedState.name}")
        appendLine("- Operation status: ${operationStatus.name}")
        appendLine("- Summarizer lifecycle: ${lifecycleState.name}")
        appendLine("- Last refresh error: ${lastRefreshError ?: "none"}")
        appendLine("- Last exception class: ${lastExceptionClass ?: "none"}")
        appendLine("- Last exception code: ${lastExceptionCode?.toString() ?: "none"}")
        appendLine("- Last exception message: ${lastExceptionMessage ?: "none"}")
        if (!lastStackTrace.isNullOrBlank()) {
            appendLine("- Stack trace (truncated):")
            appendLine(lastStackTrace)
        }
    }.trimEnd()

    companion object {
        const val MLKIT_SUMMARIZATION_VERSION = "com.google.mlkit:genai-summarization:1.0.0-beta1"
    }
}

/**
 * Single authoritative mapping from [NanoCapabilityStatus] to legacy [LocalAvailabilityStatus].
 */
fun NanoCapabilityStatus.toLocalAvailabilityStatus(): LocalAvailabilityStatus {
    val mapped = when (state) {
        NanoCapabilityState.READY, NanoCapabilityState.PROCESSING -> LocalModelState.AVAILABLE
        NanoCapabilityState.DOWNLOAD_REQUIRED -> LocalModelState.DOWNLOADABLE
        NanoCapabilityState.DOWNLOADING -> LocalModelState.DOWNLOADING
        NanoCapabilityState.UNSUPPORTED -> LocalModelState.UNAVAILABLE
        NanoCapabilityState.TEMPORARILY_UNAVAILABLE, NanoCapabilityState.ERROR -> LocalModelState.CHECK_FAILED
        NanoCapabilityState.UNKNOWN, NanoCapabilityState.CHECKING -> LocalModelState.NOT_CHECKED
    }
    return LocalAvailabilityStatus(
        state = mapped,
        detail = detail,
        apiName = apiName,
        checkedAtMillis = checkedAtMillis
    )
}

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
    val diagnostics: StateFlow<GeminiNanoDiagnostics>
        get() = MutableStateFlow(GeminiNanoDiagnostics(availabilityState = capability.value.state)).asStateFlow()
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
 * - Preserves last-known verified state separately from [lastRefreshError].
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

    private val _lastRefreshError = MutableStateFlow<String?>(null)
    val lastRefreshError: StateFlow<String?> = _lastRefreshError.asStateFlow()

    suspend fun check(force: Boolean): NanoCapabilityStatus? {
        if (!force && lastCompletedAtMillis > 0L) {
            val elapsed = nowMillis() - lastCompletedAtMillis
            if (elapsed in 0 until debounceMillis) {
                return null
            }
        }
        if (!mutex.tryLock()) return null

        val previous = _status.value
        _isChecking.value = true
        return try {
            val fresh = engine.checkAvailability()
            if (fresh.state == NanoCapabilityState.ERROR || fresh.state == NanoCapabilityState.TEMPORARILY_UNAVAILABLE) {
                _lastRefreshError.value = fresh.detail
            } else {
                _lastRefreshError.value = null
            }
            _status.value = fresh
            lastCompletedAtMillis = nowMillis()
            fresh
        } catch (ce: CancellationException) {
            _status.value = previous
            throw ce
        } catch (t: Throwable) {
            val errorMessage = "Couldn't check on-device AI right now (${t.javaClass.simpleName}). Try again."
            _lastRefreshError.value = errorMessage
            val hasVerifiedPrevious = previous.state == NanoCapabilityState.READY ||
                previous.state == NanoCapabilityState.DOWNLOAD_REQUIRED ||
                previous.state == NanoCapabilityState.DOWNLOADING ||
                previous.state == NanoCapabilityState.UNSUPPORTED
            val result = if (hasVerifiedPrevious) {
                previous
            } else {
                NanoCapabilityStatus(
                    state = NanoCapabilityState.TEMPORARILY_UNAVAILABLE,
                    detail = errorMessage,
                    checkedAtMillis = nowMillis()
                )
            }
            _status.value = result
            lastCompletedAtMillis = 0L
            if (hasVerifiedPrevious) {
                // Also report honest transient failure in return value when caller had no verified state.
                result
            } else {
                result
            }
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
