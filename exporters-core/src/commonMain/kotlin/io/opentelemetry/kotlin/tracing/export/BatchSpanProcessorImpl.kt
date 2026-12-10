package io.opentelemetry.kotlin.tracing.export

import io.opentelemetry.kotlin.behavior.tracing.BatchSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanProcessorBehavior
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.export.BatchTelemetryConfig
import io.opentelemetry.kotlin.export.BatchTelemetryDefaults
import io.opentelemetry.kotlin.export.BatchTelemetryProcessor
import io.opentelemetry.kotlin.export.MutableShutdownState
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.and
import io.opentelemetry.kotlin.export.guardExporterCode
import io.opentelemetry.kotlin.ioDispatcher
import io.opentelemetry.kotlin.tracing.model.ReadWriteSpan
import io.opentelemetry.kotlin.tracing.model.ReadableSpan
import kotlinx.coroutines.CoroutineDispatcher
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal class BatchSpanProcessorImpl(
    private val exporter: SpanExporter,
    maxQueueSize: Int,
    scheduleDelay: Duration,
    exportTimeout: Duration,
    maxExportBatchSize: Int,
    private val sdkErrorHandler: SdkErrorHandler,
    dispatcher: CoroutineDispatcher = ioDispatcher,
) : SpanProcessor {

    internal val behavior: SpanProcessorBehavior = run {
        val effectiveScheduleDelay = (
            scheduleDelay.takeIf { !it.isNegative() } ?: BatchTelemetryDefaults.SPAN_SCHEDULE_DELAY_MS.milliseconds
            ).inWholeMilliseconds
        val effectiveExportTimeout = when {
            exportTimeout.isNegative() -> BatchTelemetryDefaults.EXPORT_TIMEOUT_MS
            exportTimeout == Duration.ZERO || exportTimeout.isInfinite() -> 0L
            else -> exportTimeout.inWholeMilliseconds.coerceAtLeast(1L)
        }
        val effectiveMaxQueueSize = maxQueueSize.takeIf { it > 0 } ?: BatchTelemetryDefaults.MAX_QUEUE_SIZE
        val effectiveRequestedQueueSize = maxExportBatchSize.takeIf { it > 0 }
            ?: BatchTelemetryDefaults.MAX_EXPORT_BATCH_SIZE
        SpanProcessorBehavior(
            batch = BatchSpanProcessorBehavior(
                scheduleDelay = effectiveScheduleDelay,
                exportTimeout = effectiveExportTimeout,
                maxQueueSize = effectiveMaxQueueSize,
                requestedQueueSize = effectiveRequestedQueueSize,
                exporter = exporter.toSpanExporterBehaviorOrNull(),
            ),
        )
    }

    private val shutdownState: MutableShutdownState = MutableShutdownState()
    private val processor =
        BatchTelemetryProcessor(
            config = BatchTelemetryConfig(
                maxQueueSize = maxQueueSize,
                scheduleDelay = scheduleDelay,
                exportTimeout = exportTimeout,
                maxExportBatchSize = maxExportBatchSize,
                sdkErrorHandler = sdkErrorHandler,
            ),
            dispatcher = dispatcher,
            flushAction = exporter::forceFlush,
            exportAction = exporter::export,
        )

    override fun onEnd(span: ReadableSpan) {
        if (!span.spanContext.traceFlags.isSampled) {
            return
        }
        shutdownState.execute { processor.processTelemetry(span) }
    }

    override fun isStartRequired(): Boolean = false
    override fun isEndRequired(): Boolean = true
    override fun isOnEndingRequired(): Boolean = false

    override fun onStart(
        span: ReadWriteSpan,
        parentContext: Context
    ) {
    }

    override fun onEnding(span: ReadWriteSpan) {
    }

    override suspend fun forceFlush(): OperationResultCode = processor.forceFlush()

    override suspend fun shutdown(): OperationResultCode =
        shutdownState.shutdown(BatchTelemetryDefaults.SHUTDOWN_TIMEOUT_MS) {
            processor.shutdown() and sdkErrorHandler.guardExporterCode("Exporter shutdown failed") {
                exporter.shutdown()
            }
        }
}
