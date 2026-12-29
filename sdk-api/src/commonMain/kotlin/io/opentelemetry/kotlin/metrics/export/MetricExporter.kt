package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.TelemetryCloseable
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.MetricData
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind

/**
 * An interface for exporting metrics to an arbitrary destination.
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

    /**
     * Returns the preferred [AggregationTemporality] for the given [instrumentKind].
     * Defaults to [AggregationTemporality.CUMULATIVE] for all instrument kinds.
     */
    public fun aggregationTemporality(instrumentKind: InstrumentKind): AggregationTemporality =
        AggregationTemporality.CUMULATIVE

    /**
     * Returns the [DefaultAggregation] for the given [instrumentKind].
     * Defaults to [DefaultAggregation.DEFAULT] for all instrument kinds.
     */
    public fun defaultAggregation(instrumentKind: InstrumentKind): DefaultAggregation =
        DefaultAggregation.DEFAULT
}
