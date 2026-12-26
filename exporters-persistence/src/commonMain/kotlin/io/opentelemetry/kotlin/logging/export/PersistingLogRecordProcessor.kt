package io.opentelemetry.kotlin.logging.export

import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guard
import io.opentelemetry.kotlin.error.guardOrDefaultSuspend
import io.opentelemetry.kotlin.export.CompositeTelemetryCloseable
import io.opentelemetry.kotlin.export.MutableShutdownState
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.OperationResultCode.Failure
import io.opentelemetry.kotlin.export.OperationResultCode.Success
import io.opentelemetry.kotlin.export.PersistedTelemetryConfig
import io.opentelemetry.kotlin.export.PersistedTelemetryType
import io.opentelemetry.kotlin.export.TelemetryCloseable
import io.opentelemetry.kotlin.export.TelemetryFileSystem
import io.opentelemetry.kotlin.export.TelemetryRepositoryImpl
import io.opentelemetry.kotlin.export.TimeoutTelemetryCloseable
import io.opentelemetry.kotlin.export.runWithTimeout
import io.opentelemetry.kotlin.export.telemetryExceptionHandler
import io.opentelemetry.kotlin.init.ExportConfigDsl
import io.opentelemetry.kotlin.ioDispatcher
import io.opentelemetry.kotlin.logging.SeverityNumber
import io.opentelemetry.kotlin.logging.data.LogRecordData
import io.opentelemetry.kotlin.logging.model.ReadWriteLogRecord
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.milliseconds

/**
 * Creates a processor that persists telemetry before exporting it. This effectively glues
 * together an existing processor/exporter chain so that a log record is always:
 *
 * 1. Mutated with any existing processors
 * 2. Batched into a suitable number of telemetry items
 * 3. The batch is written to disk by [PersistingLogRecordExporter]
 * 4. A periodic flush loop reads persisted records and exports them via the real exporter,
 *    deleting each record only after a successful export. Records from previous process launches
 *    are picked up automatically on the next flush.
 */
internal class PersistingLogRecordProcessor(
    processor: LogRecordProcessor,
    private val exporter: LogRecordExporter,
    fileSystem: TelemetryFileSystem,
    dsl: ExportConfigDsl,
    config: PersistedTelemetryConfig,
    serializer: (List<LogRecordData>) -> ByteArray,
    deserializer: (ByteArray) -> List<LogRecordData>,
    maxQueueSize: Int,
    private val scheduleDelayMs: Long,
    private val exportTimeoutMs: Long,
    maxExportBatchSize: Int,
    private val sdkErrorHandler: SdkErrorHandler,
    dispatcher: CoroutineDispatcher = ioDispatcher,
) : LogRecordProcessor {

    private val shutdownState: MutableShutdownState = MutableShutdownState()
    private val repository = TelemetryRepositoryImpl(
        type = PersistedTelemetryType.LOGS,
        config = config,
        fileSystem = fileSystem,
        serializer = serializer,
        deserializer = deserializer,
        clock = dsl.clock,
    )

    private val storingExporter = PersistingLogRecordExporter(exporter, repository)

    private val batchingProcessor = dsl.batchLogRecordProcessorWithDispatcher(
        storingExporter,
        maxQueueSize,
        scheduleDelayMs.milliseconds,
        exportTimeoutMs.milliseconds,
        maxExportBatchSize,
        dispatcher,
    )

    private val composite = dsl.compositeLogRecordProcessor(processor, batchingProcessor)
    // close the batching processor first, so queued telemetry reaches disk even if [processor] is slow
    private val telemetryCloseable: TelemetryCloseable = TimeoutTelemetryCloseable(
        CompositeTelemetryCloseable(listOf(batchingProcessor, processor), sdkErrorHandler)
    )

    private val flushMutex = Mutex()
    private val flushScope = CoroutineScope(
        SupervisorJob() + dispatcher + telemetryExceptionHandler("Persisting log record processor", sdkErrorHandler)
    )

    init {
        flushScope.launch {
            while (!shutdownState.isShutdown) {
                delay(scheduleDelayMs)
                flushPersisted()
            }
        }
    }

    override fun onEmit(log: ReadWriteLogRecord, context: Context) {
        shutdownState.execute {
            sdkErrorHandler.guard("LogRecordProcessor.onEmit failed") {
                composite.onEmit(log, context)
            }
        }
    }

    override fun enabled(
        context: Context,
        instrumentationScopeInfo: InstrumentationScopeInfo,
        severityNumber: SeverityNumber?,
        eventName: String?,
    ): Boolean = !shutdownState.isShutdown

    override suspend fun forceFlush(): OperationResultCode {
        if (shutdownState.isShutdown) {
            return Success
        }
        val result = telemetryCloseable.forceFlush()
        flushPersisted()
        return result
    }

    override suspend fun shutdown(): OperationResultCode =
        shutdownState.shutdown {
            flushScope.cancel()
            // draining and the final export share a deadline, leaving time to shut down the exporter
            val result = runWithTimeout(FINAL_EXPORT_TIMEOUT_MS) {
                val drainResult = telemetryCloseable.shutdown()
                flushPersisted(confirmDelivery = true)
                drainResult
            }
            val exporterResult = sdkErrorHandler.guardOrDefaultSuspend(Failure, "Exporter shutdown failed") {
                exporter.shutdown()
            }
            if (result == Success) exporterResult else result
        }

    /**
     * Exports persisted telemetry. [confirmDelivery] flushes the exporter before deleting a record,
     * for exporters that return success once telemetry is only queued in memory.
     */
    private suspend fun flushPersisted(confirmDelivery: Boolean = false) {
        flushMutex.withLock {
            repository.listAll().forEach { record ->
                // an inner timeout can swallow the cancellation of the shutdown deadline
                currentCoroutineContext().ensureActive()
                val telemetry = repository.read(record)

                // delete bad data
                if (telemetry == null) {
                    repository.delete(record)
                    return@forEach
                }
                val result = sdkErrorHandler.guardOrDefaultSuspend(
                    Failure,
                    "Persisted export failed",
                ) {
                    runWithTimeout(exportTimeoutMs) {
                        val exportResult = exporter.export(telemetry)
                        if (confirmDelivery && exportResult == Success) exporter.forceFlush() else exportResult
                    }
                }
                if (result == Success) {
                    repository.delete(record)
                }
            }
        }
    }

    private companion object {
        const val FINAL_EXPORT_TIMEOUT_MS: Long = MutableShutdownState.DEFAULT_TIMEOUT_MS - 1000
    }
}
