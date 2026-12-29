package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.metrics.data.MetricData

/**
 * A metric exporter that stores telemetry in memory. This is intended for development/testing
 * rather than production use.
 */
@ExperimentalApi
public interface InMemoryMetricExporter : MetricExporter {
    /**
     * A snapshot of metrics that have been exported since the last [reset].
     */
    public val exportedMetrics: List<MetricData>

    /**
     * Clears exported metrics, leaving previously returned snapshots unchanged.
     * This does not shut down the exporter or reactivate it after shutdown.
     */
    public fun reset()
}
