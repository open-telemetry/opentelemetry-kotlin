package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ThreadSafe
import io.opentelemetry.kotlin.tracing.SpanContext

/**
 * A sampled measurement associated with a metric point.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/data-model/#exemplars
 */
@ExperimentalApi
@ThreadSafe
public sealed interface ExemplarData {

    /** Measurement attributes excluded from the associated metric point. */
    public val filteredAttributes: Map<String, Any>

    /** Time the measurement was recorded as Unix epoch nanoseconds. */
    public val epochNanos: Long

    /** Span context at measurement time, or [SpanContext.invalid] when unavailable. */
    public val spanContext: SpanContext
}
