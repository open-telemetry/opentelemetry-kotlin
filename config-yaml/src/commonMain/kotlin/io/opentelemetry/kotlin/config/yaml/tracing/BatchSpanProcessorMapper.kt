package io.opentelemetry.kotlin.config.yaml.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.tracing.BatchSpanProcessorBehavior
import io.opentelemetry.kotlin.config.schema.model.BatchSpanProcessor
import io.opentelemetry.kotlin.config.yaml.nonNegativeOrWarn
import io.opentelemetry.kotlin.config.yaml.positiveIntOrWarn
import io.opentelemetry.kotlin.config.yaml.warnIfBatchSizeCapped
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps `tracer_provider.processors.batch` onto batch span processor behavior. Values the spec disallows are
 * left unset and reported to [sdkErrorHandler].
 */
@OptIn(ExperimentalApi::class)
fun BatchSpanProcessor.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): BatchSpanProcessorBehavior = with(sdkErrorHandler) {
    BatchSpanProcessorBehavior(
        scheduleDelay = nonNegativeOrWarn("$KEY.schedule_delay", scheduleDelay),
        exportTimeout = nonNegativeOrWarn("$KEY.export_timeout", exportTimeout),
        maxQueueSize = positiveIntOrWarn("$KEY.max_queue_size", maxQueueSize),
        requestedQueueSize = positiveIntOrWarn("$KEY.max_export_batch_size", maxExportBatchSize),
        exporter = exporter.toBehavior(sdkErrorHandler),
    ).also {
        warnIfBatchSizeCapped(it, "$KEY.max_export_batch_size", "$KEY.max_queue_size")
    }
}

private const val KEY = "tracer_provider.processors.batch"
