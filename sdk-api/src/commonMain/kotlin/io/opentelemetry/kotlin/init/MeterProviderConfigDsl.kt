package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.metrics.ExemplarFilter
import io.opentelemetry.kotlin.metrics.MeterConfigurator
import io.opentelemetry.kotlin.metrics.export.MetricReader

/**
 * Defines configuration for the [io.opentelemetry.kotlin.metrics.MeterProvider].
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
@ConfigDsl
public interface MeterProviderConfigDsl : ResourceConfigDsl {

    /** Controls whether meters are enabled for each instrumentation scope. Enabled by default. */
    public fun meterConfigurator(configurator: MeterConfigurator)

    /** Which measurements are eligible to become exemplars. Defaults to [ExemplarFilter.TRACE_BASED]. */
    public var exemplarFilter: ExemplarFilter

    /**
     * Adds a [MetricReader] to this provider. The Kotlin SDK runs each [action] once, in
     * declaration order, when it builds the provider. A disabled SDK skips these actions.
     * Return a separate reader instance for each provider.
     */
    public fun metricReader(action: ExportConfigDsl.() -> MetricReader)
}
