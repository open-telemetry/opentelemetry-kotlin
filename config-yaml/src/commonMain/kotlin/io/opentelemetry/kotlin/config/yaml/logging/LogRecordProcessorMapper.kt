package io.opentelemetry.kotlin.config.yaml.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.logging.LogRecordProcessorBehavior
import io.opentelemetry.kotlin.config.schema.model.LogRecordProcessor
import io.opentelemetry.kotlin.config.yaml.reportUnsupported
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps`logger_provider.processors` onto processor behavior. Only the first `batch` or `simple` processor is used; the
 * rest, and processors the SDK does not support, are dropped and reported to [sdkErrorHandler].
 */
@OptIn(ExperimentalApi::class)
fun List<LogRecordProcessor>.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): LogRecordProcessorBehavior {
    // TODO: Add support to multiple exporters being in use simultaneously once we have the LogRecordProcessor
    //  fully implemented.
    var behavior: LogRecordProcessorBehavior? = null
    for (processor in this) {
        processor.eventToSpanEventBridgeDevelopment?.let {
            sdkErrorHandler.reportUnsupported(PROCESSORS_SECTION, "event_to_span_event_bridge/development")
        }
        val (batch, simple) = processor
        when {
            batch == null && simple == null -> Unit
            behavior != null -> sdkErrorHandler.reportUnsupported(PROCESSORS_SECTION, EXTRA_PROCESSOR)
            batch != null -> behavior = LogRecordProcessorBehavior(batch = batch.toBehavior(sdkErrorHandler))
            else -> behavior = LogRecordProcessorBehavior(simple = simple?.toBehavior(sdkErrorHandler))
        }
    }
    return behavior ?: LogRecordProcessorBehavior()
}

private const val PROCESSORS_SECTION = "logger_provider.processors"
private const val EXTRA_PROCESSOR = "More than one log record processor"
