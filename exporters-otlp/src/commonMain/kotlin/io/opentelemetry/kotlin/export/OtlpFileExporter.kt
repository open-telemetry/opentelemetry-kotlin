package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.ReentrantReadWriteLock
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.reportSdkCodeError
import io.opentelemetry.kotlin.export.OperationResultCode.Failure
import io.opentelemetry.kotlin.export.OperationResultCode.Success
import io.opentelemetry.kotlin.ioDispatcher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

private const val DEFAULT_LIFECYCLE_TIMEOUT_MS = 5000L

/**
 * Serializes writes to [sink] and ties flushing and closing to the exporter lifecycle.
 *
 * State changes are guarded by short critical sections that are never held while [sink],
 * [flushSink] or [closeSink] run. Lifecycle flushes and closes run as separate jobs on
 * [lifecycleScope], so [flush] and [close] can bound their whole wait, including the sink I/O,
 * with a cancellable deadline instead of blocking on the sink or on a lock.
 */
internal class OtlpFileExporter(
    private val sink: (String) -> Unit = { line -> print("$line\n") },
    private val flushSink: () -> Unit = {},
    private val closeSink: () -> Unit = {},
    private val lifecycleTimeoutMs: Long = DEFAULT_LIFECYCLE_TIMEOUT_MS,
    coroutineContext: CoroutineContext = ioDispatcher,
) {
    private val stateLock = ReentrantReadWriteLock()

    // Serializes every sink access: writes, batch flushes, lifecycle flushes and the final close.
    private val sinkLock = ReentrantReadWriteLock()

    // Runs lifecycle flush and close jobs, so they never run on the caller's thread.
    private val lifecycleJob = SupervisorJob()
    private var lifecycleContext: CoroutineContext = coroutineContext
    private val lifecycleScope by lazy { CoroutineScope(lifecycleJob + lifecycleContext) }

    private var activeWriters = 0
    private var closeRequested = false
    private var closeStarted = false
    private val closeFinished = CompletableDeferred<OperationResultCode>()
    private var closeResult: OperationResultCode = Failure
    private var inFlightFlush: CompletableDeferred<OperationResultCode>? = null
    private var sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler
    private var idleWaiters = mutableListOf<CompletableDeferred<Unit>>()

    /**
     * Reports lifecycle flush and close failures to [handler], including failures that happen
     * after the caller stopped waiting.
     */
    fun useSdkErrorHandler(handler: SdkErrorHandler) {
        stateLock.write { sdkErrorHandler = handler }
    }

    /**
     * Makes lifecycle flush and close jobs run on [context]. Only has an effect if no lifecycle
     * job has been started yet.
     */
    fun useCoroutineContext(context: CoroutineContext) {
        lifecycleContext = context
    }

    fun exportTelemetry(telemetry: List<String>): OtlpResponse {
        val admitted = stateLock.write {
            if (!closeRequested) {
                activeWriters++
                true
            } else {
                false
            }
        }
        if (!admitted) {
            return OtlpResponse.Success
        }
        try {
            sinkLock.write {
                telemetry.forEach(sink)
                // Flush once per batch so buffered output is visible when the export finishes.
                flushSink()
            }
        } finally {
            writerFinished()
        }
        return OtlpResponse.Success
    }

    /**
     * Flushes the sink once any in-flight write has finished. Returns [Failure] if the writes or
     * the flush don't finish within the lifecycle timeout.
     * Concurrent calls share a single in-flight flush, so a blocked sink can't accumulate jobs.
     */
    suspend fun flush(): OperationResultCode {
        val deadline = TimeSource.Monotonic.markNow() + lifecycleTimeoutMs.milliseconds
        while (true) {
            if (!awaitIdle(deadline)) {
                return Failure
            }
            var start = false
            var closed = false
            val flushed = stateLock.write {
                closed = closeRequested
                if (closed || activeWriters != 0) {
                    null
                } else {
                    inFlightFlush ?: CompletableDeferred<OperationResultCode>().also {
                        inFlightFlush = it
                        start = true
                    }
                }
            }
            // Closing the sink flushes it, so this flush is only done once that close has finished.
            if (closed) {
                return awaitWithin(deadline) { closeFinished.await() } ?: Failure
            }
            if (flushed != null) {
                if (start) {
                    startFlush(flushed)
                }
                return awaitWithin(deadline) { flushed.await() } ?: Failure
            }
            // A write started after the idle check; wait for it and try again.
        }
    }

    private fun startFlush(flushed: CompletableDeferred<OperationResultCode>) {
        val job = lifecycleScope.launch {
            var result: OperationResultCode = Failure
            var waitForClose = false
            try {
                var failure: Throwable? = null
                try {
                    sinkLock.write {
                        // A close that started meanwhile flushes the sink itself.
                        val closing = stateLock.write { closeRequested }
                        if (closing) {
                            waitForClose = true
                        } else {
                            flushSink()
                        }
                    }
                } catch (t: Throwable) {
                    failure = t
                }
                val error = failure
                if (error != null) {
                    reportError(error, "OTLP file flush failed")
                } else if (!waitForClose) {
                    result = Success
                }
            } finally {
                if (waitForClose) {
                    // The close flushes the sink, so report its result instead of assuming success.
                    completeFlushFromClose(flushed)
                } else {
                    finishFlush(flushed, result)
                }
            }
        }
        // If the sink was closed before this job started, the job never runs.
        job.invokeOnCompletion {
            if (!flushed.isCompleted) {
                completeFlushFromClose(flushed)
            }
        }
    }

    /**
     * Completes [flushed] with the result of the close, once the close has finished. Registered
     * outside [sinkLock] and [stateLock], and runs outside them when the close completes.
     */
    private fun completeFlushFromClose(flushed: CompletableDeferred<OperationResultCode>) {
        closeFinished.invokeOnCompletion {
            // closeResult is written before closeFinished is completed.
            finishFlush(flushed, stateLock.read { closeResult })
        }
    }

    private fun finishFlush(flushed: CompletableDeferred<OperationResultCode>, result: OperationResultCode) {
        stateLock.write {
            if (inFlightFlush === flushed) {
                inFlightFlush = null
            }
        }
        // Complete outside stateLock: an unconfined waiter may resume inline.
        flushed.complete(result)
    }

    private fun reportError(error: Throwable, details: String) {
        val handler = stateLock.read { sdkErrorHandler }
        handler.reportSdkCodeError(error, details)
    }

    /**
     * Requests that the sink be closed, then closes it once any in-flight write has finished.
     * Returns [Failure] if the writes or the close don't finish within the lifecycle timeout.
     * If this call times out or is cancelled, the close request stays set and the sink is still
     * flushed and closed once the in-flight work finishes.
     */
    suspend fun close(): OperationResultCode {
        val deadline = TimeSource.Monotonic.markNow() + lifecycleTimeoutMs.milliseconds
        requestClose()
        if (!awaitIdle(deadline)) {
            return Failure
        }
        return awaitWithin(deadline) { closeFinished.await() } ?: Failure
    }

    /**
     * Requests that the sink be closed without waiting for an in-flight write. Starts the close
     * in the background if no write is in progress; otherwise the writer starts it when it exits.
     */
    fun requestClose() {
        stateLock.write {
            closeRequested = true
        }
        startCloseIfReady()
    }

    private fun writerFinished() {
        // Detach the waiters under the lock but complete them outside it: completing a deferred
        // can resume an unconfined waiter inline, and that waiter must not run while this thread
        // still holds stateLock.
        val waiters = stateLock.write {
            activeWriters--
            if (activeWriters == 0) {
                idleWaiters.also { idleWaiters = mutableListOf() }
            } else {
                emptyList()
            }
        }
        waiters.forEach { it.complete(Unit) }
        startCloseIfReady()
    }

    private fun startCloseIfReady() {
        // closeStarted is never reset, so repeated close() and requestClose() calls launch only
        // one close job.
        val start = stateLock.write {
            if (closeRequested && !closeStarted && activeWriters == 0) {
                closeStarted = true
                true
            } else {
                false
            }
        }
        if (!start) {
            return
        }
        lifecycleScope.launch {
            var flushFailure: Throwable? = null
            var closeFailure: Throwable? = null
            var result: OperationResultCode = Failure
            try {
                sinkLock.write {
                    try {
                        flushSink()
                    } catch (t: Throwable) {
                        flushFailure = t
                    } finally {
                        try {
                            closeSink()
                        } catch (t: Throwable) {
                            closeFailure = t
                        }
                    }
                }
            } finally {
                try {
                    val first = flushFailure
                    val second = closeFailure
                    if (first != null) {
                        reportError(first, "OTLP file close failed")
                    }
                    if (second != null) {
                        reportError(second, "OTLP file close failed")
                    }
                    if (first == null && second == null) {
                        result = Success
                    }
                } finally {
                    closeResult = result
                    closeFinished.complete(result)
                    // Nothing else runs on the scope after the sink is closed.
                    lifecycleScope.cancel()
                }
            }
        }
    }

    private suspend fun awaitIdle(deadline: TimeSource.Monotonic.ValueTimeMark): Boolean {
        while (true) {
            val waiter = stateLock.write {
                if (activeWriters == 0) {
                    null
                } else {
                    CompletableDeferred<Unit>().also { idleWaiters.add(it) }
                }
            } ?: return true
            val idle = try {
                awaitWithin(deadline) {
                    waiter.await()
                    true
                } ?: false
            } finally {
                // Also runs when the caller is cancelled, so no waiter is left behind.
                stateLock.write { idleWaiters.remove(waiter) }
            }
            if (!idle) {
                return false
            }
        }
    }

    private suspend fun <T : Any> awaitWithin(
        deadline: TimeSource.Monotonic.ValueTimeMark,
        block: suspend () -> T,
    ): T? {
        val remaining = deadline - TimeSource.Monotonic.markNow()
        if (!remaining.isPositive()) {
            return null
        }
        return withTimeoutOrNull(remaining) { block() }
    }
}
