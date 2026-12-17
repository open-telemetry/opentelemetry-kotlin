package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.ExperimentalApi

/**
 * Immutable model of how a [Meter] should behave.
 */
@ExperimentalApi
public interface MeterConfig {

    /**
     * Whether the meter is enabled.
     */
    public val enabled: Boolean
}
