package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.init.ViewAggregation

/**
 * A decomposable operation and its configuration overrides for converting measurements into
 * metric points.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#aggregation
 */
internal sealed interface Aggregation {
    val name: String

    /** An explicit View choice, including DEFAULT, distinct from an unset reader override. */
    data class Configured(val strategy: ViewAggregation) : Aggregation {
        override val name: String get() = strategy.name
    }
}
