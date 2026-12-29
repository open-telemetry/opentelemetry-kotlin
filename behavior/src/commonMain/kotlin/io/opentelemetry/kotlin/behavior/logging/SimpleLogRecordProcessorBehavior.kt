package io.opentelemetry.kotlin.behavior.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.Behavior
import io.opentelemetry.kotlin.behavior.mergeNode

/**
 * Unbuffered processing for the logger provider's processor: each log record is exported as it is
 * emitted.
 *
 * https://opentelemetry.io/docs/specs/otel/logs/sdk/#simple-processor
 */
@OptIn(ExperimentalApi::class)
data class SimpleLogRecordProcessorBehavior(
    /** Exporter that receives each log record. */
    val exporter: LogRecordExporterBehavior? = null,
) : LogRecordProcessorBehavior, Behavior<SimpleLogRecordProcessorBehavior> {
    override fun mergeWith(higher: SimpleLogRecordProcessorBehavior): SimpleLogRecordProcessorBehavior = copy(
        exporter = mergeNode(exporter, higher.exporter),
    )
}
