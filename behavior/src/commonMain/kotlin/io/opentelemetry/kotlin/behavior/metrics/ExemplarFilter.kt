package io.opentelemetry.kotlin.behavior.metrics

/**
 * Determines which measurements are eligible to become exemplars.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#exemplarfilter
 */
enum class ExemplarFilter {
    /** All measurements are eligible. */
    ALWAYS_ON,

    /** No measurements are eligible. */
    ALWAYS_OFF,

    /** Measurements recorded within a sampled span are eligible. */
    TRACE_BASED,
}
