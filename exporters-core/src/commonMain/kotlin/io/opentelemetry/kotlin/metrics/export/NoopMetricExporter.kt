package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.metrics.data.MetricData

internal object NoopMetricExporter : MetricExporter {
    override suspend fun export(telemetry: List<MetricData>): OperationResultCode = OperationResultCode.Failure
    override suspend fun forceFlush(): OperationResultCode = OperationResultCode.Success
    override suspend fun shutdown(): OperationResultCode = OperationResultCode.Success
}
