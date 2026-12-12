package io.opentelemetry.kotlin.config.yaml.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.logging.LogRecordProcessorBehavior
import io.opentelemetry.kotlin.config.schema.model.LogRecordProcessor
import io.opentelemetry.kotlin.config.yaml.reportUnsupported
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps`logger_provider.processors` onto processor behaviors.
 * Unsupported processors are dropped and reported to [sdkErrorHandler].
 */
@OptIn(ExperimentalApi::class)
fun List<LogRecordProcessor>.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): List<LogRecordProcessorBehavior> {
    val processors = mutableListOf<LogRecordProcessorBehavior>()
    for ((batch, simple, eventToSpanEventBridgeDevelopment) in this) {
        if (eventToSpanEventBridgeDevelopment != null) {
            sdkErrorHandler.reportUnsupported(
                "logger_provider.processors",
                "event_to_span_event_bridge/development"
            )
        }
        when {
            batch != null -> processors += LogRecordProcessorBehavior(batch = batch.toBehavior(sdkErrorHandler))
            simple != null -> processors += LogRecordProcessorBehavior(simple = simple.toBehavior(sdkErrorHandler))
            else -> Unit
        }
    }
    return processors
}
