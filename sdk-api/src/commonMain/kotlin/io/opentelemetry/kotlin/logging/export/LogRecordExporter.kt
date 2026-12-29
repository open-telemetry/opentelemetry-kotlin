package io.opentelemetry.kotlin.logging.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.TelemetryCloseable
import io.opentelemetry.kotlin.logging.data.LogRecordData

/**
 * An interface for exporting logs to an arbitrary destination.
 *
 * https://opentelemetry.io/docs/specs/otel/logs/sdk/#logrecordexporter
 */
@ExperimentalApi
public interface LogRecordExporter : TelemetryCloseable {

    /**
     * Exports a batch of logs. This operation is considered successful if the implementation
     * returns [OperationResultCode.Success]. If the export operation fails the batch must be dropped.
     *
     * Callers should not invoke this function concurrently on the same instance. After
     * [shutdown] has been called, this function should return [OperationResultCode.Failure].
     */
    public suspend fun export(telemetry: List<LogRecordData>): OperationResultCode
}
