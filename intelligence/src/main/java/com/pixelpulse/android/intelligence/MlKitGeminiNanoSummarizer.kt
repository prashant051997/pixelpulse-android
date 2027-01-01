package com.pixelpulse.android.intelligence

import android.content.Context
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.summarization.Summarization
import com.google.mlkit.genai.summarization.SummarizationRequest
import com.google.mlkit.genai.summarization.Summarizer
import com.google.mlkit.genai.summarization.SummarizerOptions
import com.pixelpulse.android.core.logging.PrivacyLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * On-device Gemini Nano summarization engine backed strictly by Google's official
 * ML Kit GenAI Summarization API (`com.google.mlkit:genai-summarization:1.0.0-beta1`)
 * and Android AICore.
 *
 * Privacy & security guarantees:
 * - Zero API keys, zero login, zero Firebase, zero cloud fallback.
 * - Never logs notification message content or generated summaries.
 * - Always runs availability checks and inference off the main thread.
 * - Properly releases ML Kit [Summarizer] resources via [close].
 */
class MlKitGeminiNanoSummarizer(
    private val context: Context
) : OnDeviceSummarizationEngine {

    private val _capability = MutableStateFlow(
        NanoCapabilityStatus(
            state = NanoCapabilityState.CHECKING,
            detail = "Availability hasn't been checked yet."
        )
    )
    override val capability: StateFlow<NanoCapabilityStatus> = _capability.asStateFlow()

    private val checkMutex = Mutex()
    private val clientsLock = Any()
    private val clients = mutableMapOf<Triple<SupportedSummaryLanguage, Int, Boolean>, Summarizer>()

    override suspend fun checkAvailability(): NanoCapabilityStatus = withContext(Dispatchers.IO) {
        checkMutex.withLock {
            val previous = _capability.value
            val key = Triple(SupportedSummaryLanguage.ENGLISH, 1, true)
            _capability.value = NanoCapabilityStatus(
                state = NanoCapabilityState.CHECKING,
                detail = "Checking on-device Gemini Nano support via AICore."
            )
            val status = try {
                val client = getOrCreateClient(
                    language = key.first,
                    maxBullets = key.second,
                    autoTruncate = key.third
                )
                when (client.checkFeatureStatus().awaitCancellable()) {
                    FeatureStatus.AVAILABLE -> NanoCapabilityStatus(
                        state = NanoCapabilityState.READY,
                        detail = "On-device Gemini Nano summarization is ready."
                    )

                    FeatureStatus.DOWNLOADABLE -> NanoCapabilityStatus(
                        state = NanoCapabilityState.DOWNLOAD_REQUIRED,
                        detail = "Supported on this phone. Download the on-device model to start."
                    )

                    FeatureStatus.DOWNLOADING -> NanoCapabilityStatus(
                        state = NanoCapabilityState.DOWNLOADING,
                        detail = "AICore is downloading the on-device summarization model."
                    )

                    FeatureStatus.UNAVAILABLE -> NanoCapabilityStatus(
                        state = NanoCapabilityState.UNSUPPORTED,
                        detail = "This device or runtime doesn't support on-device summarization."
                    )

                    else -> NanoCapabilityStatus(
                        state = NanoCapabilityState.TEMPORARILY_UNAVAILABLE,
                        detail = "AICore returned an unrecognized status."
                    )
                }
            } catch (ce: CancellationException) {
                // Never leave capability stuck on CHECKING when caller cancels.
                _capability.value = if (previous.state == NanoCapabilityState.CHECKING) {
                    NanoCapabilityStatus(
                        state = NanoCapabilityState.TEMPORARILY_UNAVAILABLE,
                        detail = "Availability check was interrupted. Tap to try again."
                    )
                } else {
                    previous
                }
                throw ce
            } catch (error: Throwable) {
                // Drop cached Summarizer so the next check creates a fresh AICore binding.
                evictClient(key)
                PrivacyLogger.w(TAG, "Summarization status check failed: ${error.javaClass.simpleName}")
                mapThrowableToCapability(error)
            }
            _capability.value = status
            status
        }
    }

    override suspend fun downloadModel(): NanoCapabilityStatus = withContext(Dispatchers.IO) {
        val current = checkAvailability()
        if (current.state == NanoCapabilityState.READY || current.state == NanoCapabilityState.UNSUPPORTED) {
            return@withContext current
        }

        val client = try {
            getOrCreateClient(
                language = SupportedSummaryLanguage.ENGLISH,
                maxBullets = 1,
                autoTruncate = true
            )
        } catch (t: Throwable) {
            val failed = mapThrowableToCapability(t)
            _capability.value = failed
            return@withContext failed
        }

        val result = try {
            suspendCancellableCoroutine<NanoCapabilityStatus> { cont ->
                var expectedBytes = 0L
                val future = client.downloadFeature(object : DownloadCallback {
                    override fun onDownloadStarted(bytesToDownload: Long) {
                        expectedBytes = bytesToDownload
                        _capability.value = NanoCapabilityStatus(
                            state = NanoCapabilityState.DOWNLOADING,
                            detail = "Downloading on-device model via AICore.",
                            totalBytesToDownload = bytesToDownload
                        )
                    }

                    override fun onDownloadProgress(totalBytesDownloaded: Long) {
                        _capability.value = NanoCapabilityStatus(
                            state = NanoCapabilityState.DOWNLOADING,
                            detail = "Downloading on-device model via AICore.",
                            downloadedBytes = totalBytesDownloaded,
                            totalBytesToDownload = expectedBytes
                        )
                    }

                    override fun onDownloadCompleted() {
                        if (cont.isActive) {
                            cont.resume(
                                NanoCapabilityStatus(
                                    state = NanoCapabilityState.READY,
                                    detail = "On-device Gemini Nano summarization is ready."
                                )
                            )
                        }
                    }

                    override fun onDownloadFailed(e: GenAiException) {
                        PrivacyLogger.w(TAG, "Model download failed with code ${e.errorCode}")
                        if (cont.isActive) {
                            cont.resume(mapGenAiErrorCode(e.errorCode))
                        }
                    }
                })
                cont.invokeOnCancellation { future.cancel(true) }
            }
        } catch (ce: CancellationException) {
            _capability.value = current
            throw ce
        }
        _capability.value = result
        result
    }

    override suspend fun summarize(request: NotificationSummaryRequest): NotificationSummaryResult =
        withContext(Dispatchers.IO) {
            val language = SupportedSummaryLanguage.fromLanguageTag(request.languageTag)
                ?: return@withContext NotificationSummaryResult.UnsupportedLanguage(
                    request.languageTag.orEmpty().ifBlank { "unknown" }
                )

            val prepared = ConversationInputFormatter.prepare(
                turns = request.turns,
                maxChars = request.maxInputChars,
                allowTruncation = request.allowTruncation
            ) ?: return@withContext NotificationSummaryResult.EmptyInput

            if (prepared.truncated && !request.allowTruncation) {
                return@withContext NotificationSummaryResult.InputTooLong(
                    actualChars = prepared.formattedText.length,
                    maxChars = request.maxInputChars
                )
            }

            val bullets = request.maxBullets.coerceIn(1, 3)
            val availability = checkAvailability()
            if (availability.state != NanoCapabilityState.READY) {
                return@withContext NotificationSummaryResult.Unavailable(
                    capability = availability,
                    reason = availability.detail
                )
            }

            _capability.value = NanoCapabilityStatus(
                state = NanoCapabilityState.PROCESSING,
                detail = "Summarizing on your phone with Gemini Nano."
            )

            try {
                val client = getOrCreateClient(language, bullets, request.allowTruncation)
                val mlRequest = SummarizationRequest.builder(prepared.formattedText).build()
                val summary = client.runInference(mlRequest).awaitCancellable().summary.trim()
                _capability.value = NanoCapabilityStatus(
                    state = NanoCapabilityState.READY,
                    detail = "On-device Gemini Nano summarization is ready."
                )
                if (summary.isBlank()) {
                    NotificationSummaryResult.Error(
                        reason = "On-device model returned an empty summary.",
                        recoverable = true
                    )
                } else {
                    NotificationSummaryResult.Success(
                        summaryText = summary,
                        bulletCount = bullets,
                        inputTurnCount = prepared.includedTurnCount,
                        truncated = prepared.truncated
                    )
                }
            } catch (ce: CancellationException) {
                _capability.value = NanoCapabilityStatus(
                    state = NanoCapabilityState.READY,
                    detail = "On-device Gemini Nano summarization is ready."
                )
                throw ce
            } catch (t: Throwable) {
                PrivacyLogger.w(TAG, "On-device summarization failed: ${t.javaClass.simpleName}")
                val mapped = mapThrowableToCapability(t)
                _capability.value = mapped
                NotificationSummaryResult.Error(
                    reason = mapped.detail,
                    recoverable = mapped.state == NanoCapabilityState.TEMPORARILY_UNAVAILABLE
                )
            }
        }

    override fun close() {
        val toClose = synchronized(clientsLock) {
            clients.values.toList().also { clients.clear() }
        }
        toClose.forEach { client ->
            runCatching { client.close() }
                .onFailure { PrivacyLogger.w(TAG, "Failed closing summarizer: ${it.javaClass.simpleName}") }
        }
    }

    private fun evictClient(key: Triple<SupportedSummaryLanguage, Int, Boolean>) {
        val stale = synchronized(clientsLock) { clients.remove(key) } ?: return
        runCatching { stale.close() }
            .onFailure { PrivacyLogger.w(TAG, "Failed closing stale summarizer: ${it.javaClass.simpleName}") }
    }

    private fun getOrCreateClient(
        language: SupportedSummaryLanguage,
        maxBullets: Int,
        autoTruncate: Boolean
    ): Summarizer = synchronized(clientsLock) {
        val key = Triple(language, maxBullets, autoTruncate)
        clients[key]?.let { return@synchronized it }

        val mlLanguage = when (language) {
            SupportedSummaryLanguage.ENGLISH -> SummarizerOptions.Language.ENGLISH
            SupportedSummaryLanguage.JAPANESE -> SummarizerOptions.Language.JAPANESE
            SupportedSummaryLanguage.KOREAN -> SummarizerOptions.Language.KOREAN
        }
        val mlOutputType = when (maxBullets.coerceIn(1, 3)) {
            1 -> SummarizerOptions.OutputType.ONE_BULLET
            2 -> SummarizerOptions.OutputType.TWO_BULLETS
            else -> SummarizerOptions.OutputType.THREE_BULLETS
        }
        val options = SummarizerOptions.builder(context)
            .setInputType(SummarizerOptions.InputType.CONVERSATION)
            .setOutputType(mlOutputType)
            .setLanguage(mlLanguage)
            .setLongInputAutoTruncationEnabled(autoTruncate)
            .build()
        Summarization.getClient(options).also { clients[key] = it }
    }

    private fun mapThrowableToCapability(t: Throwable): NanoCapabilityStatus = when (t) {
        is GenAiException -> mapGenAiErrorCode(t.errorCode)
        else -> NanoCapabilityStatus(
            state = NanoCapabilityState.TEMPORARILY_UNAVAILABLE,
            detail = "On-device AI couldn't respond right now (${t.javaClass.simpleName})."
        )
    }

    private fun mapGenAiErrorCode(code: Int): NanoCapabilityStatus = when (code) {
        GenAiException.ErrorCode.NOT_ENOUGH_DISK_SPACE -> NanoCapabilityStatus(
            state = NanoCapabilityState.TEMPORARILY_UNAVAILABLE,
            detail = "Not enough storage space to download or run the on-device model."
        )

        GenAiException.ErrorCode.BUSY,
        GenAiException.ErrorCode.CANCELLED,
        GenAiException.ErrorCode.REQUEST_PROCESSING_ERROR,
        GenAiException.ErrorCode.RESPONSE_PROCESSING_ERROR,
        GenAiException.ErrorCode.RESPONSE_GENERATION_ERROR -> NanoCapabilityStatus(
            state = NanoCapabilityState.TEMPORARILY_UNAVAILABLE,
            detail = "On-device AI is busy or couldn't finish this summary. Try again shortly."
        )

        GenAiException.ErrorCode.AICORE_INCOMPATIBLE,
        GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE,
        GenAiException.ErrorCode.NOT_AVAILABLE,
        ERROR_CODE_FEATURE_NOT_FOUND -> NanoCapabilityStatus(
            state = NanoCapabilityState.UNSUPPORTED,
            detail = "On-device Gemini Nano summarization isn't available on this device/runtime."
        )

        GenAiException.ErrorCode.REQUEST_TOO_LARGE -> NanoCapabilityStatus(
            state = NanoCapabilityState.READY,
            detail = "This conversation is too long to summarize in one pass."
        )

        GenAiException.ErrorCode.REQUEST_TOO_SMALL -> NanoCapabilityStatus(
            state = NanoCapabilityState.READY,
            detail = "This conversation is too short to need a summary."
        )

        else -> NanoCapabilityStatus(
            state = NanoCapabilityState.TEMPORARILY_UNAVAILABLE,
            detail = "AICore reported a temporary error (code $code)."
        )
    }

    private companion object {
        const val TAG = "MlKitNanoSummarizer"
        // AICore FEATURE_NOT_FOUND (e.g., unsupported device configuration or unlocked bootloader).
        const val ERROR_CODE_FEATURE_NOT_FOUND = 606
    }
}
