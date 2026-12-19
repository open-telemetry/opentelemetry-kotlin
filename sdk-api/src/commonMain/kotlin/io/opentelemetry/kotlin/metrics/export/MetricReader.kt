package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ThreadSafe
import io.opentelemetry.kotlin.export.TelemetryCloseable
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind

/**
 * Decides when to collect metrics, for example on a timer or in response to a scrape.
 * Register a separate reader instance for each [io.opentelemetry.kotlin.metrics.MeterProvider].
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#metricreader
 */
@ExperimentalApi
@ThreadSafe
public interface MetricReader : TelemetryCloseable {

    /**
     * Called by the SDK when the provider is built. Store [registration] to request collections
     * and return true. Implementations must accept only the first registration, even if providers
     * race to register this reader. Return false on later attempts and keep the original registration.
     */
    public fun register(registration: MetricCollectionRegistration): Boolean

    /** Returns the aggregation temporality to use for [instrumentKind]. */
    public fun aggregationTemporality(instrumentKind: InstrumentKind): AggregationTemporality

    /** Returns the aggregation to use for [instrumentKind] unless a view overrides it. */
    public fun defaultAggregation(instrumentKind: InstrumentKind): DefaultAggregation

    /**
     * Returns the cardinality limit for [instrumentKind] unless a View overrides it.
     * Defaults to 2000. Non-positive values or exceptions are reported by the SDK and
     * fall back to 2000.
     */
    public fun defaultCardinalityLimit(instrumentKind: InstrumentKind): Int = 2_000
}
