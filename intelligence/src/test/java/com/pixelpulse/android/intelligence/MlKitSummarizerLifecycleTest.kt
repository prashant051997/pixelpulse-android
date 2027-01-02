package com.pixelpulse.android.intelligence

import com.google.common.util.concurrent.ListenableFuture
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.summarization.SummarizationRequest
import com.google.mlkit.genai.summarization.SummarizationResult
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MlKitSummarizerLifecycleTest {

    private class ManualListenableFuture<T> : ListenableFuture<T> {
        private val listeners = CopyOnWriteArrayList<Pair<Runnable, Executor>>()
        private var done = false
        private var cancelled = false
        private var result: T? = null
        private var failure: Throwable? = null

        @Volatile
        var lastCancelInterruptFlag: Boolean? = null

        fun complete(value: T) {
            synchronized(this) {
                if (done) return
                result = value
                done = true
            }
            notifyListeners()
        }

        fun fail(error: Throwable) {
            synchronized(this) {
                if (done) return
                failure = error
                done = true
            }
            notifyListeners()
        }

        private fun notifyListeners() {
            listeners.forEach { (r, exec) -> exec.execute(r) }
            listeners.clear()
        }

        override fun cancel(mayInterruptIfRunning: Boolean): Boolean {
            lastCancelInterruptFlag = mayInterruptIfRunning
            synchronized(this) {
                if (done) return false
                cancelled = true
                done = true
            }
            notifyListeners()
            return true
        }

        override fun isCancelled(): Boolean = synchronized(this) { cancelled }
        override fun isDone(): Boolean = synchronized(this) { done }

        override fun get(): T = synchronized(this) {
            if (cancelled) throw java.util.concurrent.CancellationException("cancelled")
            failure?.let { throw ExecutionException(it) }
            @Suppress("UNCHECKED_CAST")
            result as T
        }

        override fun get(timeout: Long, unit: TimeUnit): T = get()

        override fun addListener(listener: Runnable, executor: Executor) {
            val runNow = synchronized(this) {
                if (done) {
                    true
                } else {
                    listeners.add(listener to executor)
                    false
                }
            }
            if (runNow) executor.execute(listener)
        }
    }

    private class FakeSummarizerClient(
        private val onStatusCheck: () -> ListenableFuture<Int> = {
            ManualListenableFuture<Int>().apply { complete(FeatureStatus.AVAILABLE) }
        },
        private val onClose: () -> Unit = {}
    ) : SummarizerClient {
        val statusChecks = AtomicInteger(0)
        val closeCalls = AtomicInteger(0)
        val closed = AtomicBoolean(false)

        override fun checkFeatureStatus(): ListenableFuture<Int> {
            statusChecks.incrementAndGet()
            check(!closed.get()) { "SummarizerClient reused after close()" }
            return onStatusCheck()
        }

        override fun downloadFeature(callback: DownloadCallback): ListenableFuture<Void> {
            check(!closed.get()) { "SummarizerClient reused after close()" }
            return ManualListenableFuture<Void>()
        }

        override fun runInference(request: SummarizationRequest): ListenableFuture<SummarizationResult> {
            check(!closed.get()) { "SummarizerClient reused after close()" }
            return ManualListenableFuture<SummarizationResult>().apply {
                fail(IllegalStateException("Inference not expected in lifecycle test"))
            }
        }

        override fun close() {
            closeCalls.incrementAndGet()
            closed.set(true)
            onClose()
        }
    }

    @Test
    fun refreshWhileAlreadyReadyPreservesReadyDuringFlightAndUpdatesCleanly() = runTest {
        val pendingRefresh = ManualListenableFuture<Int>()
        val secondStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
        val callCount = AtomicInteger(0)
        val client = FakeSummarizerClient(onStatusCheck = {
            if (callCount.incrementAndGet() == 1) {
                ManualListenableFuture<Int>().apply { complete(FeatureStatus.AVAILABLE) }
            } else {
                secondStarted.complete(Unit)
                pendingRefresh
            }
        })
        val engine = MlKitGeminiNanoSummarizer { _, _, _ -> client }

        val first = engine.checkAvailability()
        assertEquals(NanoCapabilityState.READY, first.state)

        // Start a second check while READY is shown.
        val refreshDeferred = async { engine.checkAvailability() }
        secondStarted.await()
        // Previous READY state MUST remain visible while refreshing.
        assertEquals(NanoCapabilityState.READY, engine.capability.value.state)

        pendingRefresh.complete(FeatureStatus.DOWNLOADABLE)
        val second = refreshDeferred.await()
        assertEquals(NanoCapabilityState.DOWNLOAD_REQUIRED, second.state)
        assertEquals(NanoCapabilityState.DOWNLOAD_REQUIRED, engine.capability.value.state)
    }

    @Test
    fun repeatedRefreshAttemptsReuseHealthyClientWithoutCrashing() = runTest {
        val created = AtomicInteger(0)
        val client = FakeSummarizerClient()
        val engine = MlKitGeminiNanoSummarizer { _, _, _ ->
            created.incrementAndGet()
            client
        }

        repeat(4) {
            val status = engine.checkAvailability()
            assertEquals(NanoCapabilityState.READY, status.state)
        }
        assertEquals(1, created.get())
        assertEquals(4, client.statusChecks.get())
        assertEquals(0, client.closeCalls.get())
    }

    @Test
    fun refreshExceptionRetiresFailedClientAndNextAttemptUsesFreshClient() = runTest {
        val created = AtomicInteger(0)
        val firstClient = FakeSummarizerClient(onStatusCheck = {
            ManualListenableFuture<Int>().apply { fail(IllegalStateException("AICore binder died")) }
        })
        val secondClient = FakeSummarizerClient(onStatusCheck = {
            ManualListenableFuture<Int>().apply { complete(FeatureStatus.AVAILABLE) }
        })
        val engine = MlKitGeminiNanoSummarizer { _, _, _ ->
            if (created.incrementAndGet() == 1) firstClient else secondClient
        }

        val failed = engine.checkAvailability()
        assertEquals(NanoCapabilityState.TEMPORARILY_UNAVAILABLE, failed.state)
        assertEquals(1, firstClient.closeCalls.get())

        val recovered = engine.checkAvailability()
        assertEquals(NanoCapabilityState.READY, recovered.state)
        assertEquals(2, created.get())
        assertEquals(0, secondClient.closeCalls.get())
    }

    @Test
    fun refreshCancellationUsesNonInterruptingCancelAndRestoresPreviousReady() = runTest {
        val pendingFuture = ManualListenableFuture<Int>()
        val secondStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
        val calls = AtomicInteger(0)
        val client = FakeSummarizerClient(onStatusCheck = {
            if (calls.incrementAndGet() == 1) {
                ManualListenableFuture<Int>().apply { complete(FeatureStatus.AVAILABLE) }
            } else {
                secondStarted.complete(Unit)
                pendingFuture
            }
        })
        val engine = MlKitGeminiNanoSummarizer { _, _, _ -> client }

        assertEquals(NanoCapabilityState.READY, engine.checkAvailability().state)

        val job = launch {
            try {
                engine.checkAvailability()
            } catch (_: CancellationException) {
                // Expected cancellation propagation.
            }
        }
        secondStarted.await()
        job.cancel()
        job.join()

        assertEquals(false, pendingFuture.lastCancelInterruptFlag)
        assertEquals(NanoCapabilityState.READY, engine.capability.value.state)
    }

    @Test
    fun inUseClientIsNotClosedUntilActiveCallFinishes() = runTest {
        val pendingFuture = ManualListenableFuture<Int>()
        val started = kotlinx.coroutines.CompletableDeferred<Unit>()
        val client = FakeSummarizerClient(onStatusCheck = {
            started.complete(Unit)
            pendingFuture
        })
        val engine = MlKitGeminiNanoSummarizer { _, _, _ -> client }

        val checkDeferred = async { engine.checkAvailability() }
        started.await()

        // Calling close() while checkFeatureStatus is in flight must defer client.close().
        engine.close()
        assertEquals(0, client.closeCalls.get())

        pendingFuture.complete(FeatureStatus.AVAILABLE)
        val status = checkDeferred.await()
        assertEquals(NanoCapabilityState.READY, status.state)
        assertEquals(1, client.closeCalls.get())
    }

    @Test
    fun closedEngineNeverReusesOrCreatesClientsAndReportsUnavailableHonestly() = runTest {
        val created = AtomicInteger(0)
        val client = FakeSummarizerClient()
        val engine = MlKitGeminiNanoSummarizer { _, _, _ ->
            created.incrementAndGet()
            client
        }

        assertEquals(NanoCapabilityState.READY, engine.checkAvailability().state)
        engine.close()
        assertEquals(1, client.closeCalls.get())

        val afterCloseCheck = engine.checkAvailability()
        assertEquals(NanoCapabilityState.TEMPORARILY_UNAVAILABLE, afterCloseCheck.state)
        val afterCloseDownload = engine.downloadModel()
        assertEquals(NanoCapabilityState.TEMPORARILY_UNAVAILABLE, afterCloseDownload.state)
        val afterCloseSummary = engine.summarize(
            NotificationSummaryRequest(
                conversationKey = "k",
                appName = "Messages",
                turns = listOf(ConversationTurn("Alice", "Hello"))
            )
        )
        assertTrue(afterCloseSummary is NotificationSummaryResult.Unavailable)
        // Must NEVER create a replacement client or invoke the closed one.
        assertEquals(1, created.get())
        assertEquals(1, client.statusChecks.get())
    }

    @Test
    fun distinguishesReadyDownloadRequiredDownloadingAndUnsupported() = runTest {
        val nextStatus = AtomicInteger(FeatureStatus.AVAILABLE)
        val client = FakeSummarizerClient(onStatusCheck = {
            ManualListenableFuture<Int>().apply { complete(nextStatus.get()) }
        })
        val engine = MlKitGeminiNanoSummarizer { _, _, _ -> client }

        nextStatus.set(FeatureStatus.AVAILABLE)
        assertEquals(NanoCapabilityState.READY, engine.checkAvailability().state)

        nextStatus.set(FeatureStatus.DOWNLOADABLE)
        assertEquals(NanoCapabilityState.DOWNLOAD_REQUIRED, engine.checkAvailability().state)

        nextStatus.set(FeatureStatus.DOWNLOADING)
        assertEquals(NanoCapabilityState.DOWNLOADING, engine.checkAvailability().state)

        nextStatus.set(FeatureStatus.UNAVAILABLE)
        assertEquals(NanoCapabilityState.UNSUPPORTED, engine.checkAvailability().state)
    }
}
