package io.opentelemetry.kotlin.export

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Runs [action] within [timeout].
 * Returns [OperationResultCode.Timeout], a kind of [OperationResultCode.Failure], if the timeout
 * elapses before [action] completes. Other results of [action] are returned unchanged.
 */
public suspend fun runWithTimeout(
    timeout: Duration,
    action: suspend () -> OperationResultCode,
): OperationResultCode =
    try {
        withTimeout(timeout) { action() }
    } catch (e: TimeoutCancellationException) {
        OperationResultCode.Timeout
    }

/**
 * Millisecond overload of [runWithTimeout], for the callers that still hold a raw `Long`.
 */
public suspend fun runWithTimeout(
    timeoutMs: Long,
    action: suspend () -> OperationResultCode,
): OperationResultCode = runWithTimeout(timeoutMs.milliseconds, action)
