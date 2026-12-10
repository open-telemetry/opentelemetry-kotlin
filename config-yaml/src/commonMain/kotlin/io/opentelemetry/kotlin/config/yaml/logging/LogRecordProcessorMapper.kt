package io.opentelemetry.kotlin.config.yaml.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.logging.LogRecordProcessorBehavior
import io.opentelemetry.kotlin.config.schema.model.LogRecordProcessor

/**
 * Maps`logger_provider.processors` onto processor behavior.
 */
@OptIn(ExperimentalApi::class)
fun List<LogRecordProcessor>.toBehavior(): List<LogRecordProcessorBehavior> {
    val processors = mutableListOf<LogRecordProcessorBehavior>()
    for ((batch, simple) in this) {
        when {
            batch != null -> processors += LogRecordProcessorBehavior(batch = batch.toBehavior())
            simple != null -> processors += LogRecordProcessorBehavior(simple = simple.toBehavior())
        }
    }
    return processors
}
