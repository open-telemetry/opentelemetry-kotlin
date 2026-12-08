package io.opentelemetry.kotlin.config.yaml.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.logging.LogRecordProcessorBehavior
import io.opentelemetry.kotlin.config.schema.model.LogRecordProcessor
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps`logger_provider.processors` onto processor behavior.
 */
@OptIn(ExperimentalApi::class)
fun List<LogRecordProcessor>.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): LogRecordProcessorBehavior {
    // TODO: Add support to multiple exporters being in use simultaneously once we have the LogRecordProcessor
    //  fully implemented.
    for ((batch, simple) in this) {
        when {
            batch != null -> return LogRecordProcessorBehavior(
                batch = batch.toBehavior(sdkErrorHandler)
            )
            simple != null -> return LogRecordProcessorBehavior(
                simple = simple.toBehavior()
            )
        }
    }
    return LogRecordProcessorBehavior()
}
