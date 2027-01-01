package com.pixelpulse.android.intelligence

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for Bug 1: Gemini Nano availability check stopping after initial setup.
 */
class NanoAvailabilityCoordinatorTest {

    private class FakeEngine(
        private val onCheck: suspend (Int) -> NanoCapabilityStatus
    ) : OnDeviceSummarizationEngine {
        val checkCount = AtomicInteger(0)
        val downloadCount = AtomicInteger(0)
        private val _capability = MutableStateFlow(
            NanoCapabilityStatus(NanoCapabilityState.CHECKING, "Initial")
        )
        override val capability: StateFlow<NanoCapabilityStatus> = _capability

        override suspend fun checkAvailability(): NanoCapabilityStatus {
            val attempt = checkCount.incrementAndGet()
            val status = onCheck(attempt)
            _capability.value = status
            return status
        }

        override suspend fun downloadModel(): NanoCapabilityStatus {
            downloadCount.incrementAndGet()
            return NanoCapabilityStatus(NanoCapabilityState.READY, "Downloaded")
        }

        override suspend fun summarize(request: NotificationSummaryRequest): NotificationSummaryResult =
            NotificationSummaryResult.EmptyInput
    }

    @Test
    fun repeatedExplicitChecksAlwaysRunAndNeverAutoDownload() = runTest {
        val engine = FakeEngine { attempt ->
            when (attempt) {
                1 -> NanoCapabilityStatus(NanoCapabilityState.DOWNLOAD_REQUIRED, "Download needed")
                2 -> NanoCapabilityStatus(NanoCapabilityState.DOWNLOADING, "Downloading")
                3 -> NanoCapabilityStatus(NanoCapabilityState.UNSUPPORTED, "Unsupported")
                else -> NanoCapabilityStatus(NanoCapabilityState.READY, "Ready")
            }
        }
        val coordinator = NanoAvailabilityCoordinator(engine, debounceMillis = 60_000L, nowMillis = { 1_000L })

        assertEquals(NanoCapabilityState.DOWNLOAD_REQUIRED, coordinator.check(force = true)?.state)
        assertEquals(NanoCapabilityState.DOWNLOADING, coordinator.check(force = true)?.state)
        assertEquals(NanoCapabilityState.UNSUPPORTED, coordinator.check(force = true)?.state)
        assertEquals(NanoCapabilityState.READY, coordinator.check(force = true)?.state)

        assertEquals(4, engine.checkCount.get())
        assertEquals(0, engine.downloadCount.get())
        assertFalse(coordinator.isChecking.value)
    }

    @Test
    fun homeRevisitDebouncesRecentAutoChecksAndRefreshesWhenStale() = runTest {
        var clock = 10_000L
        val engine = FakeEngine { attempt ->
            NanoCapabilityStatus(
                state = if (attempt == 1) NanoCapabilityState.DOWNLOAD_REQUIRED else NanoCapabilityState.READY,
                detail = "Attempt $attempt"
            )
        }
        val coordinator = NanoAvailabilityCoordinator(
            engine = engine,
            debounceMillis = 10_000L,
            nowMillis = { clock }
        )

        // Initial Home entry.
        val first = coordinator.check(force = false)
        assertEquals(NanoCapabilityState.DOWNLOAD_REQUIRED, first?.state)
        assertEquals(1, engine.checkCount.get())

        // Navigating away and immediately back to Home within debounce window skips duplicate check.
        clock = 15_000L
        assertNull(coordinator.check(force = false))
        assertEquals(1, engine.checkCount.get())

        // Revisiting Home after debounce window refreshes automatically.
        clock = 25_000L
        val refreshed = coordinator.check(force = false)
        assertEquals(NanoCapabilityState.READY, refreshed?.state)
        assertEquals(2, engine.checkCount.get())
    }

    @Test
    fun failedCheckRestoresLoadingStateAndAllowsRetry() = runTest {
        val engine = FakeEngine { attempt ->
            if (attempt == 1) {
                throw IllegalStateException("AICore binder died")
            }
            NanoCapabilityStatus(NanoCapabilityState.READY, "Recovered")
        }
        val coordinator = NanoAvailabilityCoordinator(engine, debounceMillis = 10_000L, nowMillis = { 5_000L })

        val failure = coordinator.check(force = true)
        assertNotNull(failure)
        assertEquals(NanoCapabilityState.TEMPORARILY_UNAVAILABLE, failure!!.state)
        assertTrue(failure.detail.contains("IllegalStateException"))
        assertFalse("isChecking must never remain stuck after failure", coordinator.isChecking.value)

        // Even non-forced retry after failure is allowed immediately (no failure debounce lockout).
        val retry = coordinator.check(force = false)
        assertEquals(NanoCapabilityState.READY, retry?.state)
        assertFalse(coordinator.isChecking.value)
        assertEquals(2, engine.checkCount.get())
    }

    @Test
    fun concurrentDuplicateChecksAreRejectedWithoutStuckState() = runTest {
        val gate = CompletableDeferred<Unit>()
        val engine = FakeEngine {
            gate.await()
            NanoCapabilityStatus(NanoCapabilityState.READY, "Ready")
        }
        val coordinator = NanoAvailabilityCoordinator(engine, nowMillis = { 1_000L })

        val first = async { coordinator.check(force = true) }
        delay(20)
        assertTrue(coordinator.isChecking.value)

        val duplicate = coordinator.check(force = true)
        assertNull("Concurrent duplicate check must be skipped", duplicate)
        assertEquals(1, engine.checkCount.get())

        gate.complete(Unit)
        assertEquals(NanoCapabilityState.READY, first.await()?.state)
        assertFalse(coordinator.isChecking.value)
    }

    @Test
    fun cancelledCheckRestoresIsCheckingSoFutureChecksWork() = runTest {
        val started = CompletableDeferred<Unit>()
        val neverCompletes = CompletableDeferred<Unit>()
        val engine = FakeEngine { attempt ->
            if (attempt == 1) {
                started.complete(Unit)
                neverCompletes.await()
            }
            NanoCapabilityStatus(NanoCapabilityState.READY, "Back online")
        }
        val coordinator = NanoAvailabilityCoordinator(engine, nowMillis = { 1_000L })

        val job = launch { coordinator.check(force = true) }
        started.await()
        assertTrue(coordinator.isChecking.value)
        job.cancel()
        job.join()

        assertFalse("isChecking must reset after cancellation", coordinator.isChecking.value)
        val next = coordinator.check(force = true)
        assertEquals(NanoCapabilityState.READY, next?.state)
        assertEquals(2, engine.checkCount.get())
    }
}
