package io.opentelemetry.kotlin.config.yaml

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BatchProcessor
import io.opentelemetry.kotlin.behavior.limitOrUnset
import io.opentelemetry.kotlin.error.GuardedSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity

/**
 * Returns [value] as a limit, or `null` if it is negative or too large for an [Int]. An invalid
 * value is reported to this handler as a warning naming [key], then left unset so the SDK falls
 * back to its default.
 */
internal fun SdkErrorHandler.limitOrWarn(key: String, value: Long?): Int? {
    val limit = limitOrUnset(value)
    if (value != null && limit == null) {
        reportInvalidValue(key, value, "must be between 0 and ${Int.MAX_VALUE}")
    }
    return limit
}

/**
 * Returns [value] if it is zero or more, or `null` otherwise. An invalid value is reported to
 * this handler as a warning naming [key].
 */
internal fun SdkErrorHandler.nonNegativeOrWarn(key: String, value: Long?): Long? {
    if (value == null || value >= 0) {
        return value
    }
    reportInvalidValue(key, value, "must not be negative")
    return null
}

/**
 * Returns [value] as an [Int] if it is between 1 and [Int.MAX_VALUE], or `null` otherwise. An
 * invalid value is reported to this handler as a warning naming [key].
 */
internal fun SdkErrorHandler.positiveIntOrWarn(key: String, value: Long?): Int? {
    if (value == null) {
        return null
    }
    if (value in 1..Int.MAX_VALUE.toLong()) {
        return value.toInt()
    }
    reportInvalidValue(key, value, "must be between 1 and ${Int.MAX_VALUE}")
    return null
}

/**
 * The report is guarded, so a throwing handler cannot stop the rest of the file from being mapped.
 */
@OptIn(ExperimentalApi::class)
private fun SdkErrorHandler.reportInvalidValue(key: String, value: Long, requirement: String) {
    GuardedSdkErrorHandler(this).onError(
        SdkError.ApiMisuse(
            api = key,
            message = "$requirement, got $value; ignoring value",
            severity = SdkErrorSeverity.WARNING,
        )
    )
}

/**
 * Reports an explicitly configured batch size that was capped by the batch processor.
 * An unset batch size can be capped without warning.
 */
@OptIn(ExperimentalApi::class)
internal fun SdkErrorHandler.warnIfBatchSizeCapped(
    processor: BatchProcessor,
    batchKey: String,
    queueKey: String,
) {
    val requested = processor.requestedQueueSize ?: return
    val effective = processor.maxExportBatchSize ?: return
    if (requested > effective) {
        GuardedSdkErrorHandler(this).onError(
            SdkError.ApiMisuse(
                api = batchKey,
                message = "Value $requested exceeds $queueKey ($effective); using $effective instead",
                severity = SdkErrorSeverity.WARNING,
            )
        )
    }
}
