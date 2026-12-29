package io.opentelemetry.kotlin.behavior.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.Behavior
import io.opentelemetry.kotlin.metrics.ExemplarFilter

/**
 * Behavior of metrics.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#meterprovider
 */
@OptIn(ExperimentalApi::class)
data class MeterProviderBehavior(
    /**
     * Readers that collect metrics from the SDK.
     *
     * A non-null list replaces the lower layer's list. An empty list means this layer configured
     * no readers.
     */
    val readers: List<MetricReaderBehavior>? = null,

    /**
     * Which measurements are eligible to become exemplars. Null defers to a lower layer or SDK default.
     */
    val exemplarFilter: ExemplarFilter? = null,
) : Behavior<MeterProviderBehavior> {
    override fun mergeWith(higher: MeterProviderBehavior): MeterProviderBehavior = copy(
        readers = higher.readers ?: readers,
        exemplarFilter = higher.exemplarFilter ?: exemplarFilter,
    )
}
