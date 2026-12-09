package io.opentelemetry.kotlin.config.yaml.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.logging.BatchLogRecordProcessorBehavior
import io.opentelemetry.kotlin.config.schema.model.BatchLogRecordProcessor
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps `logger_provider.processors.batch` onto batch log record processor behavior.
 */
@OptIn(ExperimentalApi::class)
fun BatchLogRecordProcessor.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): BatchLogRecordProcessorBehavior {
    val scheduleDelay = scheduleDelay?.takeIf { value -> value >= 0 }
    val exportTimeout = exportTimeout?.takeIf { value -> value >= 0 }
    val maxQueueSize = maxQueueSize?.takeIf { value -> value in 1..Int.MAX_VALUE.toLong() }?.toInt()
    val requestedBatchSize = maxExportBatchSize?.takeIf { value -> value in 1..Int.MAX_VALUE.toLong() }?.toInt()

    return BatchLogRecordProcessorBehavior(
        scheduleDelay = scheduleDelay,
        exportTimeout = exportTimeout,
        maxQueueSize = maxQueueSize,
        requestedQueueSize = requestedBatchSize,
        exporter = exporter.toBehavior(sdkErrorHandler),
    )
}
