package io.opentelemetry.kotlin.logging.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.export.MutableShutdownState
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.OperationResultCode.Success
import io.opentelemetry.kotlin.export.TelemetryRepository
import io.opentelemetry.kotlin.logging.data.LogRecordData

@OptIn(ExperimentalApi::class)
internal class PersistingLogRecordExporter(
    private val exporter: LogRecordExporter,
    private val repository: TelemetryRepository<LogRecordData>,
) : LogRecordExporter {

    private val shutdownState = MutableShutdownState()

    override suspend fun export(telemetry: List<LogRecordData>): OperationResultCode =
        shutdownState.ifActive {
            // if persistence failed attempt immediate export as a best-effort fallback
            repository.store(telemetry) ?: return exporter.export(telemetry)
            return Success
        }

    override suspend fun forceFlush(): OperationResultCode = Success

    // the processor shuts down the delegate once persisted telemetry has been exported
    override suspend fun shutdown(): OperationResultCode =
        shutdownState.shutdown { Success }
}
