package io.opentelemetry.kotlin.metrics.aggregation

import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.metrics.instrument.Advice
import io.opentelemetry.kotlin.metrics.instrument.InstrumentDescriptor
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind

/**
 * Resolves the specification's default aggregation for an instrument when no View matches it.
 *
 * The default also applies when a matching View leaves its aggregation unset, as documented in
 * `View.kt` and `Advice.kt`. Calling out that case here helps callers avoid skipping histogram
 * advice for a View that only changes the stream name or attributes.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#default-aggregation
 */
internal object DefaultAggregationResolver : AggregationResolver {

    override fun resolve(instrument: InstrumentDescriptor): Aggregation = when (instrument.kind) {
        InstrumentKind.COUNTER,
        InstrumentKind.OBSERVABLE_COUNTER,
        InstrumentKind.UP_DOWN_COUNTER,
        InstrumentKind.OBSERVABLE_UP_DOWN_COUNTER,
        -> {
            Aggregation.Sum
        }

        InstrumentKind.GAUGE,
        InstrumentKind.OBSERVABLE_GAUGE,
        -> {
            Aggregation.LastValue
        }

        InstrumentKind.HISTOGRAM -> {
            explicitHistogram(instrument.advice as? Advice.Histogram)
        }
    }

    private fun explicitHistogram(advice: Advice.Histogram?): Aggregation {
        val boundaries = advice?.explicitBucketBoundaries
        if (boundaries == null) {
            return Aggregation.ExplicitBucketHistogram()
        }
        return try {
            Aggregation.ExplicitBucketHistogram(boundaries = boundaries)
        } catch (e: IllegalArgumentException) {
            reportError(
                SdkError.ApiMisuse(
                    api = "Advice.Histogram.explicitBucketBoundaries",
                    message = e.message ?: "Invalid histogram bucket boundaries",
                    severity = SdkErrorSeverity.WARNING,
                )
            )
            Aggregation.ExplicitBucketHistogram()
        }
    }
}
