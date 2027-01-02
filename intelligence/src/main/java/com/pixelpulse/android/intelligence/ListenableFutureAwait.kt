package com.pixelpulse.android.intelligence

import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val DIRECT_EXECUTOR = Executor { command -> command.run() }

/**
 * Minimal, cancellation-safe coroutine bridge for Guava [ListenableFuture] returned by
 * ML Kit GenAI Summarization APIs — avoids pulling `kotlinx-coroutines-guava`.
 */
internal suspend fun <T> ListenableFuture<T>.awaitCancellable(): T {
    if (isDone) {
        return try {
            get()
        } catch (ee: ExecutionException) {
            throw ee.cause ?: ee
        }
    }
    return suspendCancellableCoroutine { cont ->
        // Avoid sending Thread.interrupt() into ML Kit / AICore binder worker threads.
        cont.invokeOnCancellation { cancel(false) }
        addListener(
            {
                if (!cont.isActive) return@addListener
                try {
                    cont.resume(get())
                } catch (ee: ExecutionException) {
                    cont.resumeWithException(ee.cause ?: ee)
                } catch (t: Throwable) {
                    cont.resumeWithException(t)
                }
            },
            DIRECT_EXECUTOR
        )
    }
}
