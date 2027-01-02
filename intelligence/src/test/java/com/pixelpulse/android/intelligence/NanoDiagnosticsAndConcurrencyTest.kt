package com.pixelpulse.android.intelligence

import com.google.common.util.concurrent.ListenableFuture
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.summarization.SummarizationRequest
import com.google.mlkit.genai.summarization.SummarizationResult
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NanoDiagnosticsAndConcurrencyTest {

    private class ControllableFuture<T> : ListenableFuture<T> {
        private val listeners = CopyOnWriteArrayList<Pair<Runnable, Executor>>()
        private var done = false
        private var cancelled = false
        private var value: T? = null
        private var error: Throwable? = null

        fun complete(v: T) {
            synchronized(this) {
                if (done) return
                value = v
                done = true
            }
            listeners.forEach { (r, e) -> e.execute(r) }
            listeners.clear()
        }

        fun fail(t: Throwable) {
            synchronized(this) {
                if (done) return
                error = t
                done = true
            }
            listeners.forEach { (r, e) -> e.execute(r) }
            listeners.clear()
        }

        override fun cancel(mayInterruptIfRunning: Boolean): Boolean {
            synchronized(this) {
                if (done) return false
                cancelled = true
                done = true
            }
            listeners.forEach { (r, e) -> e.execute(r) }
            listeners.clear()
            return true
        }

        override fun isCancelled(): Boolean = synchronized(this) { cancelled }
        override fun isDone(): Boolean = synchronized(this) { done }

        override fun get(): T = synchronized(this) {
            if (cancelled) throw java.util.concurrent.CancellationException("cancelled")
            error?.let { throw ExecutionException(it) }
            @Suppress("UNCHECKED_CAST")
            value as T
        }

        override fun get(timeout: Long, unit: TimeUnit): T = get()

        override fun addListener(listener: Runnable, executor: Executor) {
            val runNow = synchronized(this) {
                if (done) true else {
                    listeners.add(listener to executor)
                    false
                }
            }
            if (runNow) executor.execute(listener)
        }
    }

    private class FakeClient(
        private val checkHandler: () -> ListenableFuture<Int>
    ) : SummarizerClient {
        val checks = AtomicInteger(0)
        override fun checkFeatureStatus(): ListenableFuture<Int> {
            checks.incrementAndGet()
            return checkHandler()
        }
        override fun downloadFeature(callback: DownloadCallback): ListenableFuture<Void> = ControllableFuture()
        override fun runInference(request: SummarizationRequest): ListenableFuture<SummarizationResult> =
            ControllableFuture<SummarizationResult>().apply { fail(IllegalStateException("unused")) }
        override fun close() = Unit
    }

    @Test
    fun authoritativeStateModelContainsAllRequiredStatesAndStartsUnknown() {
        val states = NanoCapabilityState.entries.map { it.name }.toSet()
        listOf(
            "UNKNOWN",
            "CHECKING",
            "READY",
            "DOWNLOAD_REQUIRED",
            "DOWNLOADING",
            "UNSUPPORTED",
            "TEMPORARILY_UNAVAILABLE",
            "ERROR"
        ).forEach { required ->
            assertTrue("Missing authoritative state $required", required in states)
        }

        val engine = MlKitGeminiNanoSummarizer { _, _, _ ->
            FakeClient { ControllableFuture<Int>().apply { complete(FeatureStatus.AVAILABLE) } }
        }
        assertEquals(NanoCapabilityState.UNKNOWN, engine.capability.value.state)
        assertEquals(NanoLifecycleState.UNINITIALIZED, engine.diagnostics.value.lifecycleState)
        assertEquals(NanoOperationStatus.IDLE, engine.diagnostics.value.operationStatus)
    }

    @Test
    fun concurrentRefreshCallsDoNotInvokeCheckFeatureStatusTwice() = runTest {
        val pending = ControllableFuture<Int>()
        val started = CompletableDeferred<Unit>()
        val client = FakeClient {
            started.complete(Unit)
            pending
        }
        val engine = MlKitGeminiNanoSummarizer { _, _, _ -> client }

        val first = async { engine.checkAvailability() }
        started.await()

        // Second concurrent call must return immediately without stacking a second AICore call.
        val second = engine.checkAvailability()
        assertEquals(NanoCapabilityState.UNKNOWN, second.state)
        assertEquals(1, client.checks.get())

        pending.complete(FeatureStatus.AVAILABLE)
        assertEquals(NanoCapabilityState.READY, first.await().state)
        assertEquals(NanoOperationStatus.IDLE, engine.diagnostics.value.operationStatus)
    }

    @Test
    fun refreshFailureAfterReadyPreservesLastKnownVerifiedStateAndCapturesDiagnostics() = runTest {
        val attempt = AtomicInteger(0)
        val engine = MlKitGeminiNanoSummarizer { _, _, _ ->
            FakeClient {
                if (attempt.incrementAndGet() == 1) {
                    ControllableFuture<Int>().apply { complete(FeatureStatus.AVAILABLE) }
                } else {
                    ControllableFuture<Int>().apply { fail(IllegalStateException("AICore service disconnected")) }
                }
            }
        }

        assertEquals(NanoCapabilityState.READY, engine.checkAvailability().state)
        assertEquals(NanoCapabilityState.READY, engine.diagnostics.value.lastKnownVerifiedState)

        val failed = engine.checkAvailability()
        assertEquals(NanoCapabilityState.ERROR, failed.state)

        val diag = engine.diagnostics.value
        assertEquals(NanoCapabilityState.READY, diag.lastKnownVerifiedState)
        assertEquals(NanoCapabilityState.ERROR, diag.availabilityState)
        assertEquals(NanoOperationStatus.IDLE, diag.operationStatus)
        assertEquals(NanoLifecycleState.RETIRED_RETRYABLE, diag.lifecycleState)
        assertEquals("java.lang.IllegalStateException", diag.lastExceptionClass)
        assertNotNull(diag.lastStackTrace)
        val text = diag.formatPlainText()
        assertTrue(text.contains(GeminiNanoDiagnostics.MLKIT_SUMMARIZATION_VERSION))
        assertTrue(text.contains("Last-known verified state: READY"))
        assertTrue(text.contains("java.lang.IllegalStateException"))
        assertTrue(text.contains("Stack trace"))
    }

    @Test
    fun coordinatorPreservesReadyStateWhenEngineThrowsAndRecoversLoadingState() = runTest {
        var shouldThrow = false
        val fakeEngine = object : OnDeviceSummarizationEngine {
            private val _cap = MutableStateFlow(NanoCapabilityStatus(NanoCapabilityState.UNKNOWN, "Initial"))
            override val capability: StateFlow<NanoCapabilityStatus> = _cap.asStateFlow()
            override suspend fun checkAvailability(): NanoCapabilityStatus {
                if (shouldThrow) throw IllegalStateException("Transient crash")
                return NanoCapabilityStatus(NanoCapabilityState.READY, "Ready").also { _cap.value = it }
            }
            override suspend fun downloadModel(): NanoCapabilityStatus = checkAvailability()
            override suspend fun summarize(request: NotificationSummaryRequest): NotificationSummaryResult =
                NotificationSummaryResult.EmptyInput
        }
        val coordinator = NanoAvailabilityCoordinator(fakeEngine, debounceMillis = 0L)

        assertEquals(NanoCapabilityState.READY, coordinator.check(force = true)?.state)
        assertNull(coordinator.lastRefreshError.value)
        assertFalse(coordinator.isChecking.value)

        shouldThrow = true
        val afterThrow = coordinator.check(force = true)
        assertEquals(NanoCapabilityState.READY, afterThrow?.state)
        assertEquals(NanoCapabilityState.READY, coordinator.status.value.state)
        assertNotNull(coordinator.lastRefreshError.value)
        assertFalse(coordinator.isChecking.value)

        // Cancellation also restores isChecking = false and preserves READY.
        val blocker = CompletableDeferred<Unit>()
        val cancellingEngine = object : OnDeviceSummarizationEngine {
            private val _cap = MutableStateFlow(NanoCapabilityStatus(NanoCapabilityState.READY, "Ready"))
            override val capability: StateFlow<NanoCapabilityStatus> = _cap.asStateFlow()
            override suspend fun checkAvailability(): NanoCapabilityStatus {
                blocker.await()
                return _cap.value
            }
            override suspend fun downloadModel(): NanoCapabilityStatus = _cap.value
            override suspend fun summarize(request: NotificationSummaryRequest): NotificationSummaryResult =
                NotificationSummaryResult.EmptyInput
        }
        val c2 = NanoAvailabilityCoordinator(cancellingEngine, debounceMillis = 0L)
        val job = launch {
            try {
                c2.check(force = true)
            } catch (_: CancellationException) {
            }
        }
        testScheduler.runCurrent()
        job.cancel()
        job.join()
        assertFalse(c2.isChecking.value)
        assertEquals(NanoCapabilityState.READY, c2.status.value.state)
    }
}
