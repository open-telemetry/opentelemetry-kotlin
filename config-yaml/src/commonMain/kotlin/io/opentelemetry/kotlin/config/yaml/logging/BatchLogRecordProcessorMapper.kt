package io.opentelemetry.kotlin.config.yaml.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.logging.BatchLogRecordProcessorBehavior
import io.opentelemetry.kotlin.config.schema.model.BatchLogRecordProcessor
import io.opentelemetry.kotlin.config.yaml.nonNegativeOrWarn
import io.opentelemetry.kotlin.config.yaml.positiveIntOrWarn
import io.opentelemetry.kotlin.config.yaml.warnIfBatchSizeCapped
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps `logger_provider.processors.batch` onto batch log record processor behavior. Values the spec disallows are
 * left unset and reported to [sdkErrorHandler].
 */
@OptIn(ExperimentalApi::class)
fun BatchLogRecordProcessor.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): BatchLogRecordProcessorBehavior = with(sdkErrorHandler) {
    BatchLogRecordProcessorBehavior(
        scheduleDelay = nonNegativeOrWarn("$KEY.schedule_delay", scheduleDelay),
        exportTimeout = nonNegativeOrWarn("$KEY.export_timeout", exportTimeout),
        maxQueueSize = positiveIntOrWarn("$KEY.max_queue_size", maxQueueSize),
        requestedQueueSize = positiveIntOrWarn("$KEY.max_export_batch_size", maxExportBatchSize),
        exporter = exporter.toBehavior(sdkErrorHandler),
    ).also {
        warnIfBatchSizeCapped(it, "$KEY.max_export_batch_size", "$KEY.max_queue_size")
    }
}

private const val KEY = "logger_provider.processors.batch"
