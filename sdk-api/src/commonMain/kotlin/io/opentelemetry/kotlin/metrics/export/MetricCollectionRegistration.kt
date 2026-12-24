package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ThreadSafe
import io.opentelemetry.kotlin.metrics.data.MetricData

/**
 * The SDK supplies a separate collection callback to each [MetricReader] through [MetricReader.register].
 */
@ExperimentalApi
@ThreadSafe
public fun interface MetricCollectionRegistration {

    /**
     * Collects metrics for this reader across all meters in the provider.
     * The reader must stop requesting collections when it shuts down.
     */
    public suspend fun collectAllMetrics(): List<MetricData>
}
