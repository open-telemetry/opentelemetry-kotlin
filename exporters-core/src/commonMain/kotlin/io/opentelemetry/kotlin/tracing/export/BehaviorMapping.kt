package io.opentelemetry.kotlin.tracing.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.InternalApi
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanProcessorBehavior

/**
 * Returns behavior for processors constructed from supported SDK built-ins.
 */
@OptIn(ExperimentalApi::class)
@InternalApi
public fun SpanProcessor.toSpanProcessorBehaviors(): List<SpanProcessorBehavior> {
    return when (this) {
        is SimpleSpanProcessor -> { listOf(behavior) }
        is BatchSpanProcessorImpl -> { listOf(behavior) }
        is CompositeSpanProcessor -> {
            val behaviors = mutableListOf<SpanProcessorBehavior>()
            for (processor in processors) {
                behaviors += processor.toSpanProcessorBehaviors()
            }
            behaviors
        }
        else -> { emptyList() }
    }
}

/**
 * Returns behavior for exporters constructed from supported SDK built-ins or `null`.
 */
@OptIn(ExperimentalApi::class)
@InternalApi
public fun SpanExporter.toSpanExporterBehaviorOrNull(): SpanExporterBehavior? =
    if (this is StdoutSpanExporter) {
        SpanExporterBehavior(console = ConsoleExporterBehavior())
    } else {
        null
    }
