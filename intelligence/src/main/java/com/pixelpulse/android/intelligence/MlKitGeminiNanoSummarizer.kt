package com.pixelpulse.android.intelligence

import android.content.Context
import com.google.common.util.concurrent.ListenableFuture
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.summarization.Summarization
import com.google.mlkit.genai.summarization.SummarizationRequest
import com.google.mlkit.genai.summarization.SummarizationResult
import com.google.mlkit.genai.summarization.Summarizer
import com.google.mlkit.genai.summarization.SummarizerOptions
import com.pixelpulse.android.core.logging.PrivacyLogger
import java.util.concurrent.atomic.AtomicBoolean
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
 * Thin lifecycle wrapper around ML Kit's [Summarizer] so unit tests can exercise the real
 * reference-counting, eviction, cancellation, and closed-instance protection logic inside
 * [MlKitGeminiNanoSummarizer] without requiring AICore hardware.
 */
internal interface SummarizerClient {
    fun checkFeatureStatus(): ListenableFuture<Int>
    fun downloadFeature(callback: DownloadCallback): ListenableFuture<Void>
    fun runInference(request: SummarizationRequest): ListenableFuture<SummarizationResult>
    fun close()
}

private class MlKitSummarizerClient(
    private val delegate: Summarizer
) : SummarizerClient {
    override fun checkFeatureStatus(): ListenableFuture<Int> = delegate.checkFeatureStatus()
    override fun downloadFeature(callback: DownloadCallback): ListenableFuture<Void> = delegate.downloadFeature(callback)
    override fun runInference(request: SummarizationRequest): ListenableFuture<SummarizationResult> =
        delegate.runInference(request)
    override fun close() = delegate.close()
}

/**
 * Reference-counted handle preventing a [SummarizerClient] from being closed while another
 * coroutine is actively executing `checkFeatureStatus`, `downloadFeature`, or `runInference`,
 * and preventing reuse once marked retired/closed.
 */
private class ManagedSummarizerHandle(
    val client: SummarizerClient
) {
    private var activeUses: Int = 0
    private var retired: Boolean = false
    private var closed: Boolean = false

    fun tryAcquire(): Boolean = synchronized(this) {
        if (retired || closed) return@synchronized false
        activeUses += 1
        true
    }

    /** Returns `true` if the caller should invoke `client.close()` outside locks. */
    fun release(): Boolean = synchronized(this) {
        if (activeUses > 0) activeUses -= 1
        if (retired && activeUses == 0 && !closed) {
            closed = true
            true
        } else {
            false
        }
    }

    /** Returns `true` if the caller should invoke `client.close()` immediately outside locks. */
    fun retire(): Boolean = synchronized(this) {
        retired = true
        if (activeUses == 0 && !closed) {
            closed = true
            true
        } else {
            false
        }
    }
}

/**
 * On-device Gemini Nano summarization engine backed strictly by Google's official
 * ML Kit GenAI Summarization API (`com.google.mlkit:genai-summarization:1.0.0-beta1`)
 * and Android AICore.
 *
 * Lifecycle & safety guarantees:
 * - Zero API keys, zero login, zero Firebase, zero cloud fallback.
 * - Never logs notification message content or generated summaries.
 * - Always runs availability checks and inference off the main thread.
 * - Reference-counted handles ensure a [Summarizer] is NEVER closed while in use and NEVER
 *   reused after closure or eviction.
 * - Calling methods after [close] returns an honest unavailable status instead of crashing.
 */
class MlKitGeminiNanoSummarizer internal constructor(
    private val clientFactory: (SupportedSummaryLanguage, Int, Boolean) -> SummarizerClient
) : OnDeviceSummarizationEngine {

    constructor(context: Context) : this(
        clientFactory = { language, maxBullets, autoTruncate ->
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
            val options = SummarizerOptions.builder(context.applicationContext)
                .setInputType(SummarizerOptions.InputType.CONVERSATION)
                .setOutputType(mlOutputType)
                .setLanguage(mlLanguage)
                .setLongInputAutoTruncationEnabled(autoTruncate)
                .build()
            MlKitSummarizerClient(Summarization.getClient(options))
        }
    )

    private val _capability = MutableStateFlow(
        NanoCapabilityStatus(
            state = NanoCapabilityState.CHECKING,
            detail = "Availability hasn't been checked yet."
        )
    )
    override val capability: StateFlow<NanoCapabilityStatus> = _capability.asStateFlow()

    private val checkMutex = Mutex()
    private val clientsLock = Any()
    private val clients = mutableMapOf<Triple<SupportedSummaryLanguage, Int, Boolean>, ManagedSummarizerHandle>()
    private val engineClosed = AtomicBoolean(false)

    override suspend fun checkAvailability(): NanoCapabilityStatus = withContext(Dispatchers.IO) {
        if (engineClosed.get()) {
            return@withContext closedStatus().also { _capability.value = it }
        }
        checkMutex.withLock {
            if (engineClosed.get()) {
                return@withLock closedStatus().also { _capability.value = it }
            }
            val previous = _capability.value
            val key = Triple(SupportedSummaryLanguage.ENGLISH, 1, true)
            var acquiredHandle: ManagedSummarizerHandle? = null
            // Preserve the previous capability result during refresh so the Home screen keeps
            // READY (or last known state) visible alongside the progress indicator.
            val status = try {
                val handle = acquireHandle(key)
                    ?: return@withLock closedStatus().also { _capability.value = it }
                acquiredHandle = handle
                when (handle.client.checkFeatureStatus().awaitCancellable()) {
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
                // Retire the failed handle so the next check gets a fresh client once released.
                retireHandle(key, acquiredHandle)
                PrivacyLogger.w(TAG, "Summarization status check failed: ${error.javaClass.simpleName}")
                mapThrowableToCapability(error)
            } finally {
                acquiredHandle?.let(::releaseHandle)
            }
            _capability.value = status
            status
        }
    }

    override suspend fun downloadModel(): NanoCapabilityStatus = withContext(Dispatchers.IO) {
        if (engineClosed.get()) {
            return@withContext closedStatus().also { _capability.value = it }
        }
        val current = checkAvailability()
        if (current.state == NanoCapabilityState.READY || current.state == NanoCapabilityState.UNSUPPORTED) {
            return@withContext current
        }

        val key = Triple(SupportedSummaryLanguage.ENGLISH, 1, true)
        val handle = try {
            acquireHandle(key) ?: return@withContext closedStatus().also { _capability.value = it }
        } catch (t: Throwable) {
            val failed = mapThrowableToCapability(t)
            _capability.value = failed
            return@withContext failed
        }

        val result = try {
            suspendCancellableCoroutine<NanoCapabilityStatus> { cont ->
                var expectedBytes = 0L
                val future = handle.client.downloadFeature(object : DownloadCallback {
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
                cont.invokeOnCancellation { future.cancel(false) }
            }
        } catch (ce: CancellationException) {
            _capability.value = current
            throw ce
        } catch (t: Throwable) {
            retireHandle(key, handle)
            mapThrowableToCapability(t)
        } finally {
            releaseHandle(handle)
        }
        _capability.value = result
        result
    }

    override suspend fun summarize(request: NotificationSummaryRequest): NotificationSummaryResult =
        withContext(Dispatchers.IO) {
            if (engineClosed.get()) {
                val status = closedStatus()
                _capability.value = status
                return@withContext NotificationSummaryResult.Unavailable(status, status.detail)
            }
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

            val key = Triple(language, bullets, request.allowTruncation)
            var acquiredHandle: ManagedSummarizerHandle? = null
            try {
                val handle = acquireHandle(key)
                    ?: return@withContext NotificationSummaryResult.Unavailable(
                        closedStatus(),
                        closedStatus().detail
                    )
                acquiredHandle = handle
                val mlRequest = SummarizationRequest.builder(prepared.formattedText).build()
                val summary = handle.client.runInference(mlRequest).awaitCancellable().summary.trim()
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
                retireHandle(key, acquiredHandle)
                PrivacyLogger.w(TAG, "On-device summarization failed: ${t.javaClass.simpleName}")
                val mapped = mapThrowableToCapability(t)
                _capability.value = mapped
                NotificationSummaryResult.Error(
                    reason = mapped.detail,
                    recoverable = mapped.state == NanoCapabilityState.TEMPORARILY_UNAVAILABLE
                )
            } finally {
                acquiredHandle?.let(::releaseHandle)
            }
        }

    override fun close() {
        if (!engineClosed.compareAndSet(false, true)) return
        val handles = synchronized(clientsLock) {
            clients.values.toList().also { clients.clear() }
        }
        handles.forEach { handle ->
            if (handle.retire()) {
                safeCloseClient(handle.client)
            }
        }
        _capability.value = closedStatus()
    }

    private fun acquireHandle(key: Triple<SupportedSummaryLanguage, Int, Boolean>): ManagedSummarizerHandle? {
        while (true) {
            if (engineClosed.get()) return null
            val existing = synchronized(clientsLock) { clients[key] }
            if (existing != null) {
                if (existing.tryAcquire()) return existing
                // Handle was retired concurrently; drop it and create a fresh client.
                synchronized(clientsLock) {
                    if (clients[key] === existing) clients.remove(key)
                }
                continue
            }
            val created = ManagedSummarizerHandle(clientFactory(key.first, key.second, key.third))
            val winner = synchronized(clientsLock) {
                if (engineClosed.get()) {
                    null
                } else {
                    val prev = clients[key]
                    if (prev != null) prev else {
                        clients[key] = created
                        created
                    }
                }
            }
            if (winner == null) {
                if (created.retire()) safeCloseClient(created.client)
                return null
            }
            if (winner !== created && created.retire()) {
                safeCloseClient(created.client)
            }
            if (winner.tryAcquire()) return winner
        }
    }

    private fun retireHandle(
        key: Triple<SupportedSummaryLanguage, Int, Boolean>,
        handle: ManagedSummarizerHandle?
    ) {
        if (handle == null) return
        synchronized(clientsLock) {
            if (clients[key] === handle) {
                clients.remove(key)
            }
        }
        if (handle.retire()) {
            safeCloseClient(handle.client)
        }
    }

    private fun releaseHandle(handle: ManagedSummarizerHandle) {
        if (handle.release()) {
            safeCloseClient(handle.client)
        }
    }

    private fun safeCloseClient(client: SummarizerClient) {
        runCatching { client.close() }
            .onFailure { PrivacyLogger.w(TAG, "Failed closing summarizer: ${it.javaClass.simpleName}") }
    }

    private fun closedStatus(): NanoCapabilityStatus = NanoCapabilityStatus(
        state = NanoCapabilityState.TEMPORARILY_UNAVAILABLE,
        detail = "On-device AI session was closed. Reopen PixelPulse to check again."
    )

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
