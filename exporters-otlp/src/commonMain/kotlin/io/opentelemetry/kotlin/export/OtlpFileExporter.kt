package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.ReentrantReadWriteLock
import io.opentelemetry.kotlin.export.OperationResultCode.Failure
import io.opentelemetry.kotlin.export.OperationResultCode.Success
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

private const val DEFAULT_LIFECYCLE_TIMEOUT_MS = 5000L

/**
 * Serializes writes to [sink] and ties flushing and closing to the exporter lifecycle.
 *
 * State changes are guarded by short critical sections that are never held while [sink],
 * [flushSink] or [closeSink] run, so [flush] and [close] can wait for a blocked writer with a
 * cancellable deadline instead of blocking on a lock.
 */
internal class OtlpFileExporter(
    private val sink: (String) -> Unit = { line -> print("$line\n") },
    private val flushSink: () -> Unit = {},
    private val closeSink: () -> Unit = {},
    private val lifecycleTimeoutMs: Long = DEFAULT_LIFECYCLE_TIMEOUT_MS,
) {
    private val stateLock = ReentrantReadWriteLock()

    // Serializes sink writes between concurrent exportTelemetry calls.
    private val writerLock = ReentrantReadWriteLock()

    // Held briefly while a writer is admitted, and while flush/close use the sink with no active
    // writer. A blocked writer never holds it, so lifecycle calls never block on it.
    private val gateLock = ReentrantReadWriteLock()

    private var activeWriters = 0
    private var closeRequested = false
    private var closed = false
    private var idleWaiters = mutableListOf<CompletableDeferred<Unit>>()

    fun exportTelemetry(telemetry: List<String>): OtlpResponse {
        var admitted = false
        gateLock.write {
            stateLock.write {
                if (!closeRequested && !closed) {
                    activeWriters++
                    admitted = true
                }
            }
        }
        if (!admitted) {
            return OtlpResponse.Success
        }
        try {
            writerLock.write {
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
     * Flushes the sink once any in-flight write has finished. Returns [Failure] if the writer
     * doesn't finish within the lifecycle timeout.
     */
    suspend fun flush(): OperationResultCode {
        val deadline = TimeSource.Monotonic.markNow() + lifecycleTimeoutMs.milliseconds
        while (true) {
            if (!awaitIdle(deadline)) {
                return Failure
            }
            val flushed = gateLock.write {
                val state = stateLock.write {
                    when {
                        closed || closeRequested -> SinkState.Closed
                        activeWriters == 0 -> SinkState.Idle
                        else -> SinkState.Busy
                    }
                }
                if (state == SinkState.Idle) {
                    flushSink()
                }
                state
            }
            when (flushed) {
                SinkState.Idle, SinkState.Closed -> return Success
                SinkState.Busy -> Unit
            }
        }
    }

    /**
     * Requests that the sink be closed, then closes it once any in-flight write has finished.
     * If the writer doesn't finish within the lifecycle timeout, or this call is cancelled, the
     * close request stays set and the writer flushes and closes the sink when it exits.
     */
    suspend fun close(): OperationResultCode {
        stateLock.write {
            closeRequested = true
        }
        if (!awaitIdle(TimeSource.Monotonic.markNow() + lifecycleTimeoutMs.milliseconds)) {
            return Failure
        }
        gateLock.write {
            closeIfIdle()
        }
        return Success
    }

    /**
     * Requests that the sink be closed without waiting for an in-flight write. Closes the sink
     * immediately if no write is in progress; otherwise the writer closes it when it exits.
     */
    fun requestClose() {
        stateLock.write {
            closeRequested = true
        }
        gateLock.write {
            closeIfIdle()
        }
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
        gateLock.write {
            closeIfIdle()
        }
    }

    // Must be called while holding gateLock.
    private fun closeIfIdle() {
        val shouldClose = stateLock.write {
            if (closeRequested && !closed && activeWriters == 0) {
                closed = true
                true
            } else {
                false
            }
        }
        if (shouldClose) {
            try {
                flushSink()
            } finally {
                closeSink()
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
                val remaining = deadline - TimeSource.Monotonic.markNow()
                remaining.isPositive() && withTimeoutOrNull(remaining) {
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

    private enum class SinkState { Idle, Busy, Closed }
}
