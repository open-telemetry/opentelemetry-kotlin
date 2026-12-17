package io.opentelemetry.kotlin.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.ThreadSafe

/**
 * Dynamically controls how a [Meter] should behave by constructing a [MeterConfig].
 * Implementations must return quickly as this code may be invoked frequently.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#meterconfigurator
 */
@ExperimentalApi
@ThreadSafe
public fun interface MeterConfigurator {

    /**
     * Returns the [MeterConfig] for the given [scope].
     */
    public fun meterConfig(scope: InstrumentationScopeInfo): MeterConfig
}
