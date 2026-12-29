package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.metrics.ExemplarFilter
import io.opentelemetry.kotlin.metrics.export.MetricReader

/**
 * Defines configuration for the [io.opentelemetry.kotlin.metrics.MeterProvider].
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
@ConfigDsl
public interface MeterProviderConfigDsl : ResourceConfigDsl {

    /** Which measurements are eligible to become exemplars. Defaults to [ExemplarFilter.TRACE_BASED]. */
    public var exemplarFilter: ExemplarFilter

    /**
     * Adds a [MetricReader] to this provider. The Kotlin SDK runs each [action] once, in
     * declaration order, when it builds the provider. A disabled SDK skips these actions.
     * Return a separate reader instance for each provider.
     */
    public fun metricReader(action: ExportConfigDsl.() -> MetricReader)

    /**
     * Declares an independent metric View. Each call starts with an empty selector and stream.
     * If [action] throws, the Kotlin SDK reports the error and skips this View.
     */
    public fun view(action: ViewConfigDsl.() -> Unit)
}
