package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.ReentrantReadWriteLock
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
    private var closeFailure: Throwable? = null
    private val closeFinished = CompletableDeferred<Unit>()
    private var idleWaiters = mutableListOf<CompletableDeferred<Unit>>()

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
     */
    suspend fun flush(): OperationResultCode {
        val deadline = TimeSource.Monotonic.markNow() + lifecycleTimeoutMs.milliseconds
        while (true) {
            if (!awaitIdle(deadline)) {
                return Failure
            }
            val state = stateLock.write {
                when {
                    closeRequested -> SinkState.Closed
                    activeWriters == 0 -> SinkState.Idle
                    else -> SinkState.Busy
                }
            }
            when (state) {
                // Closing the sink flushes it, so there's nothing left to do here.
                SinkState.Closed -> {
                    return Success
                }
                SinkState.Busy -> {
                    // A write started after the idle check; wait for it and try again.
                }
                SinkState.Idle -> {
                    val flushed = CompletableDeferred<FlushOutcome>()
                    lifecycleScope.launch {
                        var failure: Throwable? = null
                        try {
                            sinkLock.write {
                                // A close that started meanwhile flushes the sink itself.
                                val closing = stateLock.write { closeRequested }
                                if (!closing) {
                                    flushSink()
                                }
                            }
                        } catch (t: Throwable) {
                            // Kept for the waiting caller; never rethrown here, so a flush that
                            // nobody waits for any more can't crash the scope.
                            failure = t
                        }
                        flushed.complete(FlushOutcome(failure))
                    }
                    val outcome = awaitWithin(deadline) { flushed.await() } ?: return Failure
                    outcome.failure?.let { throw it }
                    return Success
                }
            }
        }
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
        awaitWithin(deadline) { closeFinished.await() } ?: return Failure
        stateLock.write { closeFailure }?.let { throw it }
        return Success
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
            var failure: Throwable? = null
            try {
                sinkLock.write {
                    try {
                        flushSink()
                    } catch (t: Throwable) {
                        failure = t
                    } finally {
                        try {
                            closeSink()
                        } catch (t: Throwable) {
                            if (failure == null) {
                                failure = t
                            }
                        }
                    }
                }
            } finally {
                stateLock.write { closeFailure = failure }
                closeFinished.complete(Unit)
                // Nothing else runs on the scope after the sink is closed.
                lifecycleScope.cancel()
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

    private enum class SinkState { Idle, Busy, Closed }
}

private class FlushOutcome(val failure: Throwable?)
