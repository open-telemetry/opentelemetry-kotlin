package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.init.ViewAggregation
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind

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

        fun isCompatibleWith(kind: InstrumentKind) =
            when (strategy) {
                ViewAggregation.DEFAULT, ViewAggregation.DROP -> true
                ViewAggregation.SUM -> kind != InstrumentKind.GAUGE && kind != InstrumentKind.OBSERVABLE_GAUGE
                ViewAggregation.LAST_VALUE -> kind == InstrumentKind.GAUGE || kind == InstrumentKind.OBSERVABLE_GAUGE
                ViewAggregation.EXPLICIT_BUCKET_HISTOGRAM, ViewAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM ->
                    kind == InstrumentKind.COUNTER || kind == InstrumentKind.HISTOGRAM
            }
    }
}
