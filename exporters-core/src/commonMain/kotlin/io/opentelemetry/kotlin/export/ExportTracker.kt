package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.ReentrantReadWriteLock
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException

/**
 * Tracks in-flight export jobs for simple telemetry processors as children of a dedicated
 * [SupervisorJob]. The job is deliberately not parented to the caller's [Job] so
 * runTest-style scopes are not blocked by long-lived tracking; parent completion is
 * propagated via [invokeOnCompletion][Job.invokeOnCompletion] instead. Admission and
 * closure are serialized by a lock so an admitted export is always visible to [drain]'s
 * children snapshot.
 */
internal class ExportTracker(
    parentContext: CoroutineContext,
    private val sdkErrorHandler: SdkErrorHandler,
) {

    val job = SupervisorJob()
    private val scope = CoroutineScope(parentContext + job)
    private val lock = ReentrantReadWriteLock()
    private var closed = false

    init {
        // Propagate parent completion/cancellation without making job a child of the parent's
        // Job: a child Job would be reported as an uncompleted child coroutine by
        // runTest-style scopes that never complete until the test ends.
        parentContext[Job]?.invokeOnCompletion { job.cancel() }
    }

    /** Admits [block] as a tracked export child, or returns false once [close] ran. */
    fun launch(block: suspend CoroutineScope.() -> OperationResultCode): Boolean = lock.write {
        if (closed) {
            false
        } else {
            scope.async(block = block)
            true
        }
    }

    /**
     * Awaits a snapshot of admitted export children and folds their results, so a failed or
     * cancelled export is reflected in the drain outcome instead of being discarded.
     */
    suspend fun drain(): OperationResultCode {
        var result: OperationResultCode = OperationResultCode.Success
        for (child in job.children.toList()) {
            val childResult = try {
                (child as Deferred<*>).await() as? OperationResultCode
                    ?: OperationResultCode.Success
            } catch (e: CancellationException) {
                if (kotlin.coroutines.coroutineContext[Job]?.isActive == false) {
                    throw e
                }
                OperationResultCode.Failure
            } catch (e: Throwable) {
                sdkErrorHandler.reportError(
                    SdkError.UserCodeError(e, "Export failed", SdkErrorSeverity.WARNING)
                )
                OperationResultCode.Failure
            }
            result = result and childResult
        }
        return result
    }

    /** Rejects all future [launch] calls. */
    fun close() {
        lock.write { closed = true }
    }

    /** Cancels admitted exports that have not completed yet. */
    fun cancelRemaining() {
        job.cancelChildren()
    }

    /** Cancels the tracker job itself once all admitted exports are done. */
    fun terminate() {
        job.cancel()
    }
}
