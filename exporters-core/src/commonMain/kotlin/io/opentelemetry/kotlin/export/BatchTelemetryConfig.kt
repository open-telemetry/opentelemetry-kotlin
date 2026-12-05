package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.config.validateOrUseDefault
import io.opentelemetry.kotlin.error.SdkErrorHandler
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal class BatchTelemetryConfig(
    maxQueueSize: Int = BatchTelemetryDefaults.MAX_QUEUE_SIZE,
    defaultScheduleDelay: Duration = BatchTelemetryDefaults.SPAN_SCHEDULE_DELAY_MS.milliseconds,
    scheduleDelay: Duration = defaultScheduleDelay,
    exportTimeout: Duration = BatchTelemetryDefaults.EXPORT_TIMEOUT_MS.milliseconds,
    maxExportBatchSize: Int = BatchTelemetryDefaults.MAX_EXPORT_BATCH_SIZE,
    forceFlushTimeout: Duration = BatchTelemetryDefaults.FORCE_FLUSH_TIMEOUT_MS.milliseconds,
    val sdkErrorHandler: SdkErrorHandler,
) {
    /**
     * Maximum number of telemetry items the queue can hold before items are dropped.
     */
    val maxQueueSize: Int = validateOrUseDefault(
        sdkErrorHandler = sdkErrorHandler,
        api = API,
        configParameterName = "maxQueueSize",
        value = maxQueueSize,
        default = BatchTelemetryDefaults.MAX_QUEUE_SIZE,
    ) { it > 0 }

    /**
     * Delay between scheduled flushes.
     */
    val scheduleDelay: Duration = validateOrUseDefault(
        sdkErrorHandler = sdkErrorHandler,
        api = API,
        configParameterName = "scheduleDelay",
        value = scheduleDelay,
        default = defaultScheduleDelay,
    ) { it >= Duration.ZERO }

    /**
     * Timeout for a single export operation.
     * Zero means no limit (infinity).
     */
    val exportTimeout: Duration = validateOrUseDefault(
        sdkErrorHandler = sdkErrorHandler,
        api = API,
        configParameterName = "exportTimeout",
        value = exportTimeout,
        default = BatchTelemetryDefaults.EXPORT_TIMEOUT_MS.milliseconds,
    ) { it >= Duration.ZERO }.let { timeout ->
        if (timeout == Duration.ZERO) {
            Duration.INFINITE
        } else {
            timeout
        }
    }

    /**
     * Maximum number of telemetry items to export per batch. Will be capped at maxQueueSize if it exceeds it.
     */
    val maxExportBatchSize: Int = run {
        val positive = validateOrUseDefault(
            sdkErrorHandler = sdkErrorHandler,
            api = API,
            configParameterName = "maxExportBatchSize",
            value = maxExportBatchSize,
            default = BatchTelemetryDefaults.MAX_EXPORT_BATCH_SIZE,
        ) { it > 0 }
        validateOrUseDefault(
            sdkErrorHandler = sdkErrorHandler,
            api = API,
            configParameterName = "maxExportBatchSize",
            value = positive,
            default = this.maxQueueSize,
        ) { it <= this.maxQueueSize }
    }

    /**
     * Timeout for forceFlush. Unlike [exportTimeout], zero is not "no limit" but out of range,
     * as it was when this was a millisecond count.
     */
    val forceFlushTimeout: Duration = validateOrUseDefault(
        sdkErrorHandler = sdkErrorHandler,
        api = API,
        configParameterName = "forceFlushTimeout",
        value = forceFlushTimeout,
        default = BatchTelemetryDefaults.FORCE_FLUSH_TIMEOUT_MS.milliseconds,
    ) { it > Duration.ZERO }

    private companion object {
        const val API = "BatchTelemetryConfig"
    }
}
