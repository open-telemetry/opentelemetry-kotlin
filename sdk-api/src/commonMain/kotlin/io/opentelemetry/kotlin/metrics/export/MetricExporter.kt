package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.TelemetryCloseable
import io.opentelemetry.kotlin.metrics.data.MetricData

/**
 * An interface for exporting metrics to an arbitrary destination.
 *
 * Temporality and aggregation are chosen by the metric reader that the exporter is paired with,
 * so they are not part of this interface.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#metricexporter
 */
@ExperimentalApi
public interface MetricExporter : TelemetryCloseable {

    /**
     * Exports a batch of metrics. This operation is considered successful if the implementation
     * returns [OperationResultCode.Success]. If the export operation fails the batch must be dropped.
     *
     * Callers should not invoke this function concurrently on the same instance. After
     * [shutdown] has been called, this function should return [OperationResultCode.Failure].
     */
    public suspend fun export(telemetry: List<MetricData>): OperationResultCode
}
