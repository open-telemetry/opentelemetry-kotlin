package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.ExperimentalApi

/**
 * Default aggregation strategy for a metric instrument.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#default-aggregation
 */
@ExperimentalApi
public enum class DefaultAggregation {
    DEFAULT,
    DROP,
    SUM,
    LAST_VALUE,
    EXPLICIT_BUCKET_HISTOGRAM,
    BASE2_EXPONENTIAL_BUCKET_HISTOGRAM,
}
