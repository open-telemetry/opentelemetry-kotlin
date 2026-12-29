package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.ExperimentalApi

/**
 * Determines which measurements are eligible to become exemplars.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#exemplarfilter
 */
@ExperimentalApi
public enum class ExemplarFilter {
    /** All measurements are eligible. */
    ALWAYS_ON,

    /** No measurements are eligible. */
    ALWAYS_OFF,

    /** Measurements recorded within a sampled span are eligible. */
    TRACE_BASED,
}
