package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefaultSuspend
import io.opentelemetry.kotlin.error.sdkGuardOrDefaultSuspend
import io.opentelemetry.kotlin.export.OperationResultCode.Failure
import io.opentelemetry.kotlin.export.OperationResultCode.Success
import io.opentelemetry.kotlin.export.OperationResultCode.Timeout
import io.opentelemetry.kotlin.ioDispatcher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

private const val DRAIN_TIMEOUT_MS = 5000L
private const val CANCELLATION_TIMEOUT_MS = 500L

// Includes both pending and in-flight entries; each entry holds one List<T>.
internal const val MAX_QUEUE_ENTRIES = 2048
private const val MAX_JITTER_MS = 100L

private data class EndpointRetryState(
    var blockedUntil: ComparableTimeMark? = null,
    var epoch: Long = 0,
    var nextBackoffMs: Long,
    var isBackedOff: Boolean = false
)

private enum class QueuedTelemetryState {
    Pending,
    InFlight
}

private class QueuedTelemetry<T>(
    val telemetry: List<T>,
    val sequence: Long,
    // When the export() call for this entry gives up. Null means no limit.
    val deadline: ComparableTimeMark?,
    var attempts: Int = 0,
    var state: QueuedTelemetryState = QueuedTelemetryState.Pending
) {
    // Completed with whether the entry was delivered when it leaves the queue.
    val result = CompletableDeferred<Boolean>()

    // Set once the export() call stops waiting, so that the entry isn't retried.
    var abandoned = false

    // Set when the entry fails because of its deadline, so that export() reports a timeout.
    var timedOut = false
}

/**
 * An in-progress forceFlush call that waits for every entry with a sequence below [endSequence].
 */
private class FlushWaiter(val endSequence: Long) {
    val result = CompletableDeferred<Boolean>()
    var failed = false
}

private sealed interface WorkerAction<out T> {
    data class Export<T>(
        val entry: QueuedTelemetry<T>,
        val epoch: Long,
        val applyJitter: Boolean,
    ) : WorkerAction<T>

    data class WaitUntil(
        val deadline: ComparableTimeMark,
    ) : WorkerAction<Nothing>

    data object WaitForWorkAvailable : WorkerAction<Nothing>
    data object Shutdown : WorkerAction<Nothing>
}

internal class TelemetryExporter<T>(
    private val initialDelayMs: Long,
    private val maxAttemptIntervalMs: Long,
    private val maxAttempts: Int,
    private val sdkErrorHandler: SdkErrorHandler,
    coroutineContext: CoroutineContext = ioDispatcher,
    private val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    private val random: Random = Random.Default,
    private val workerCount: Int = DEFAULT_OTLP_HTTP_MAX_CONCURRENT_REQUESTS,
    // Covers every attempt of one export() call and the waits between them. Zero means no limit.
    private val exportTimeoutMs: Long = EXPORT_REQUEST_TIMEOUT_MS,
    private val exportAction: suspend (telemetry: List<T>) -> OtlpResponse,
) : TelemetryCloseable {

    private val shutdownState: MutableShutdownState = MutableShutdownState()

    // Parent job used to await or cancel all export workers.
    private val exportJob = SupervisorJob()
    private val scope: CoroutineScope =
        CoroutineScope(ioDispatcher + coroutineContext + exportJob + telemetryExceptionHandler("OTLP exporter", sdkErrorHandler))

    // Callers wait for the deadline on the exporter's dispatcher, so it follows the same clock as the workers.
    private val deadlineContext: CoroutineContext = (ioDispatcher + coroutineContext).minusKey(Job)

    // Shared endpoint backoff state.
    private val state: EndpointRetryState = EndpointRetryState(nextBackoffMs = initialDelayMs)

    // Retains entries until success, terminal failure, or retry exhaustion.
    private val queue = mutableListOf<QueuedTelemetry<T>>()

    // Sequence assigned to the next enqueued entry.
    private var nextSequence = 0L

    // forceFlush calls waiting for earlier entries to finish.
    private val flushWaiters = mutableListOf<FlushWaiter>()

    // Limits queued entries, including those currently in flight.
    private val semaphore = Semaphore(MAX_QUEUE_ENTRIES)

    // Wakes idle workers; redundant signals are skipped when the buffer is full.
    private val workAvailable = Channel<Unit>(workerCount)

    // Protects queue mutations, sequence numbering, flush waiters, endpoint state, and shutdown transitions.
    private val mutex = Mutex()

    init {
        repeat(workerCount) {
            scope.launch {
                // Guard each iteration so that an unexpected failure is reported without stopping the worker.
                // Wait before the next iteration after a failure, so a failure that keeps recurring cannot
                // spin the worker or flood the error handler.
                var running = true
                while (running && isActive) {
                    running = sdkErrorHandler.sdkGuardOrDefaultSuspend(null, "OTLP export worker failed") {
                        runWorkerIteration()
                    } ?: run {
                        delay(initialDelayMs)
                        true
                    }
                }
            }
        }
    }

    /**
     * Performs one unit of worker work. Returns false once the worker should exit.
     */
    private suspend fun runWorkerIteration(): Boolean = when (val action = nextAction()) {
        is WorkerAction.Export<T> -> {
            attemptExportEntry(action)
            true
        }

        is WorkerAction.WaitUntil -> {
            // Another request may extend the endpoint cooldown while this worker sleeps.
            // Recheck the endpoint state on the next iteration.
            withTimeoutOrNull(action.deadline - timeSource.markNow()) { workAvailable.receiveCatching() }
            true
        }

        WorkerAction.WaitForWorkAvailable -> {
            !workAvailable.receiveCatching().isClosed
        }

        WorkerAction.Shutdown -> {
            false
        }
    }

    private suspend fun nextAction(): WorkerAction<T> {
        mutex.withLock {
            if (shutdownState.isShutdown && queue.isEmpty()) {
                // The queue has drained during shutdown. Close the channel so waiting workers can exit too.
                workAvailable.close()
                return WorkerAction.Shutdown
            }

            val nextPending = queue.find { it.state == QueuedTelemetryState.Pending }
            if (nextPending == null) {
                return WorkerAction.WaitForWorkAvailable
            }

            val blockedUntil = state.blockedUntil
            if (blockedUntil != null && blockedUntil.hasNotPassedNow()) {
                return WorkerAction.WaitUntil(blockedUntil)
            }

            // Reserve the entry and capture the retry state atomically.
            // Other workers skip in-flight entries, so the export can run outside the mutex.
            nextPending.state = QueuedTelemetryState.InFlight
            return WorkerAction.Export(nextPending, state.epoch, state.isBackedOff)
        }
    }

    private suspend fun attemptExportEntry(action: WorkerAction.Export<T>) {
        val entry = action.entry
        val epoch = action.epoch
        var resultHandled = false
        try {
            // Spread requests out after an endpoint backoff.
            if (action.applyJitter) {
                delay(random.nextLong(0, MAX_JITTER_MS))
            }

            mutex.withLock {
                entry.attempts++
            }

            // Null means the export() call's deadline passed before the request finished.
            val response = withDeadline(entry.deadline) {
                sdkErrorHandler.guardOrDefaultSuspend(
                    OtlpResponse.Unknown,
                    "OTLP export failed"
                ) {
                    exportAction(entry.telemetry)
                }
            }
            when (response) {
                // The caller's deadline cut the request short, so don't back off the endpoint for other entries.
                null -> {
                    entry.timedOut = true
                    onExportComplete(entry, epoch, delivered = false)
                }

                is OtlpResponse.Success -> {
                    onExportComplete(entry, epoch, delivered = true)
                }

                // The server accepted the request; retrying would only re-send the rejected
                // portion, so treat a partial success as terminal.
                is OtlpResponse.PartialSuccess -> {
                    onExportComplete(entry, epoch, delivered = true)
                }

                is OtlpResponse.UnretryableError -> {
                    onExportComplete(entry, epoch, delivered = false)
                }

                is OtlpResponse.RetryableError -> {
                    onExportError(entry, epoch, response.retryAfterMs?.coerceAtMost(maxAttemptIntervalMs))
                }

                is OtlpResponse.Unknown -> {
                    onExportError(entry, epoch, null)
                }
            }
            resultHandled = true
        } finally {
            if (!resultHandled) {
                // Cancellation may interrupt jitter, export, or result handling.
                // Restore or remove the reserved entry so it cannot remain in flight indefinitely.
                withContext(NonCancellable) {
                    mutex.withLock {
                        val item = queue.find { it == entry }
                        if (item != null && item.state == QueuedTelemetryState.InFlight) {
                            if (item.attempts < maxAttempts && !item.abandoned) {
                                item.state = QueuedTelemetryState.Pending
                                workAvailable.trySend(Unit)
                            } else {
                                removeEntry(item, delivered = false)
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Completes an entry. A delivered entry from the current backoff epoch also resets the endpoint backoff.
     */
    private suspend fun onExportComplete(telemetry: QueuedTelemetry<T>, epoch: Long, delivered: Boolean) {
        mutex.withLock {
            if (delivered && epoch == state.epoch) {
                state.nextBackoffMs = initialDelayMs
                state.isBackedOff = false
            }
            removeEntry(telemetry, delivered)
        }
    }

    /**
     * Removes [entry] if it is still queued, and does nothing otherwise.
     * If the entry wasn't [delivered], every waiter tracking it is marked as failed. Waiters whose
     * [FlushWaiter.endSequence] is at or below the oldest queued sequence are then completed.
     */
    private fun removeEntry(entry: QueuedTelemetry<T>, delivered: Boolean) {
        if (!queue.remove(entry)) {
            return
        }
        semaphore.release()
        entry.result.complete(delivered)
        if (!delivered) {
            flushWaiters.forEach { waiter ->
                if (entry.sequence < waiter.endSequence) {
                    waiter.failed = true
                }
            }
        }
        val oldestSequence = queue.firstOrNull()?.sequence ?: nextSequence
        flushWaiters.forEach { waiter ->
            if (oldestSequence >= waiter.endSequence) {
                waiter.result.complete(!waiter.failed)
            }
        }
    }

    private fun jitteredBackoffMs(backoffMs: Long): Long {
        if (backoffMs < 2) {
            return backoffMs
        }
        return random.nextLong(backoffMs / 2, backoffMs + 1)
    }

    private suspend fun onExportError(telemetry: QueuedTelemetry<T>, epoch: Long, retryAfterMs: Long?) {
        mutex.withLock {
            if (epoch == state.epoch) {
                // Only the first failure from the current epoch advances the backoff and epoch.
                // Use the server's Retry-After when present; otherwise use the current backoff, randomised.
                val candidate = timeSource.markNow() +
                    (retryAfterMs ?: jitteredBackoffMs(state.nextBackoffMs)).milliseconds
                // Never shorten an existing endpoint cooldown.
                state.blockedUntil = state.blockedUntil?.let { maxOf(it, candidate) } ?: candidate
                state.nextBackoffMs = (state.nextBackoffMs * 2).coerceAtMost(maxAttemptIntervalMs)
                state.isBackedOff = true
                state.epoch++
            } else {
                // A response from an older epoch may still extend the cooldown via Retry-After.
                retryAfterMs?.let { retryAfterMs ->
                    val candidate = timeSource.markNow() + retryAfterMs.milliseconds
                    state.blockedUntil = state.blockedUntil?.let { maxOf(it, candidate) } ?: candidate
                    state.isBackedOff = true
                }
            }
            if (telemetry.attempts >= maxAttempts || !canRetryBeforeDeadline(telemetry)) {
                removeEntry(telemetry, delivered = false)
                return
            }
            telemetry.state = QueuedTelemetryState.Pending
            workAvailable.trySend(Unit)
        }
    }

    /**
     * Returns false if [entry] was abandoned, or if the endpoint is backed off until after its deadline,
     * since another attempt could not finish in time.
     */
    private fun canRetryBeforeDeadline(entry: QueuedTelemetry<T>): Boolean {
        if (entry.abandoned) {
            return false
        }
        val deadline = entry.deadline ?: return true
        val blockedUntil = state.blockedUntil ?: return true
        return (blockedUntil < deadline).also { entry.timedOut = !it }
    }

    /** Runs [action] until [deadline] and returns null if the deadline passes first. */
    private suspend fun <R : Any> withDeadline(deadline: ComparableTimeMark?, action: suspend () -> R): R? {
        if (deadline == null) {
            return action()
        }
        return withTimeoutOrNull(deadline - timeSource.markNow()) {
            action()
        }
    }

    /**
     * Exports telemetry and waits for the result.
     *
     * Returns [Success] once the telemetry is delivered (partial success counts as delivered), [Timeout] if it isn't
     * delivered within the export timeout, which covers every attempt and the waits between them, and [Failure] if
     * it is rejected, runs out of retries or is discarded at shutdown.
     */
    suspend fun export(telemetry: List<T>): OperationResultCode {
        if (shutdownState.isShutdown) {
            return Failure
        }
        if (telemetry.isEmpty()) {
            return Success
        }
        val deadline = if (exportTimeoutMs > 0) {
            timeSource.markNow() + exportTimeoutMs.milliseconds
        } else {
            null
        }
        // No attempt could finish in time while the endpoint is backed off past the deadline.
        if (deadline != null && mutex.withLock { state.blockedUntil?.let { it >= deadline } == true }) {
            return Timeout
        }
        val entry = enqueue(telemetry, deadline) ?: return Failure
        return when {
            awaitResult(entry) -> Success
            entry.timedOut -> Timeout
            else -> Failure
        }
    }

    /** Adds [telemetry] to the queue. Returns null if the queue is full or the exporter is shut down. */
    private suspend fun enqueue(telemetry: List<T>, deadline: ComparableTimeMark?): QueuedTelemetry<T>? {
        // Drop rather than wait when the queue is full: waiting would stall the caller
        // (e.g. the batch worker) while the endpoint is backed off.
        if (!semaphore.tryAcquire()) {
            return null
        }
        var entry: QueuedTelemetry<T>? = null
        try {
            mutex.withLock {
                if (!shutdownState.isShutdown) {
                    entry = QueuedTelemetry(telemetry, nextSequence++, deadline).also { queue.add(it) }
                    workAvailable.trySend(Unit)
                }
            }
        } finally {
            if (entry == null) {
                semaphore.release()
            }
        }
        return entry
    }

    /**
     * Waits until [entry] leaves the queue and returns whether it was delivered. If the deadline passes
     * or the caller is cancelled first, a pending entry is dropped and an in-flight one is not retried.
     */
    private suspend fun awaitResult(entry: QueuedTelemetry<T>): Boolean {
        try {
            return withContext(deadlineContext) {
                withDeadline(entry.deadline) {
                    entry.result.await()
                }
            } ?: false.also { entry.timedOut = true }
        } finally {
            if (!entry.result.isCompleted) {
                withContext(NonCancellable) {
                    mutex.withLock {
                        entry.abandoned = true
                        if (entry.state == QueuedTelemetryState.Pending) {
                            removeEntry(entry, delivered = false)
                            workAvailable.trySend(Unit)
                        }
                    }
                }
            }
        }
    }

    /**
     * Waits until every entry enqueued before this call is delivered, rejected with an unretryable error,
     * out of retries, or discarded at shutdown.
     *
     * Returns [Failure] if any of those entries was not delivered, or if they don't finish within
     * [DRAIN_TIMEOUT_MS]. Returns [Failure] immediately if the endpoint is backed off past that deadline
     * while an entry is still waiting to be sent. Partial success counts as delivered.
     */
    override suspend fun forceFlush(): OperationResultCode {
        val deadline = timeSource.markNow() + DRAIN_TIMEOUT_MS.milliseconds
        val waiter = mutex.withLock {
            if (queue.isEmpty()) {
                return Success
            }
            // pending entries can't be sent before the deadline while the endpoint is blocked
            val blockedUntil = state.blockedUntil
            if (blockedUntil != null && blockedUntil >= deadline &&
                queue.any { it.state == QueuedTelemetryState.Pending }
            ) {
                return Failure
            }
            FlushWaiter(nextSequence).also { flushWaiters.add(it) }
        }
        try {
            val delivered = withTimeoutOrNull(deadline - timeSource.markNow()) {
                waiter.result.await()
            } ?: false
            return if (delivered) {
                Success
            } else {
                Failure
            }
        } finally {
            withContext(NonCancellable) {
                mutex.withLock {
                    flushWaiters.remove(waiter)
                }
            }
        }
    }

    override suspend fun shutdown(): OperationResultCode {
        val deadline = timeSource.markNow() + DRAIN_TIMEOUT_MS.milliseconds
        val canDrain = withContext(NonCancellable) {
            mutex.withLock {
                shutdownState.shutdownNow()
                if (queue.isEmpty()) {
                    // If the queue is already empty, close the channel to wake idle workers so they can exit.
                    workAvailable.close()
                }
                canDrainBefore(deadline)
            }
        }
        var drained = false
        try {
            exportJob.complete()
            if (canDrain) {
                drained = withTimeoutOrNull(deadline - timeSource.markNow()) {
                    exportJob.join()
                    mutex.withLock { queue.isEmpty() }
                } ?: false
            }
        } finally {
            if (!drained) {
                withContext(NonCancellable) {
                    cancelWorkersAndClearQueue()
                }
            }
        }
        return if (drained) {
            Success
        } else {
            Failure
        }
    }

    private fun canDrainBefore(deadline: ComparableTimeMark): Boolean {
        val blockedUntil = state.blockedUntil ?: return true
        val anyInFlight = queue.any { it.state == QueuedTelemetryState.InFlight }
        return queue.isEmpty() || anyInFlight || blockedUntil < deadline
    }

    private suspend fun cancelWorkersAndClearQueue() {
        exportJob.cancel()
        val cancelled = withTimeoutOrNull(CANCELLATION_TIMEOUT_MS) {
            exportJob.join()
            true
        } ?: false
        mutex.withLock {
            // Release export() callers even if a worker didn't stop in time, so none waits forever.
            queue.forEach { entry ->
                entry.result.complete(false)
            }
            // Clear retained entries only after all workers have stopped accessing the queue.
            if (cancelled) {
                queue.clear()
                flushWaiters.forEach { waiter ->
                    waiter.result.complete(false)
                }
            }
        }
    }
}
