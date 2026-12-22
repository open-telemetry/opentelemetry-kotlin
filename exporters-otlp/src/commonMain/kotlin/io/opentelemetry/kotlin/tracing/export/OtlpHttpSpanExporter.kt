package io.opentelemetry.kotlin.tracing.export

import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.export.EXPORT_REQUEST_TIMEOUT_MS
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.OtlpClient
import io.opentelemetry.kotlin.export.TelemetryExporter
import io.opentelemetry.kotlin.ioDispatcher
import io.opentelemetry.kotlin.tracing.data.SpanData
import kotlin.coroutines.CoroutineContext
import kotlin.time.TimeSource

internal class OtlpHttpSpanExporter(
    private val otlpClient: OtlpClient,
    maxConcurrentRequests: Int,
    initialDelayMs: Long,
    maxAttemptIntervalMs: Long,
    maxAttempts: Int,
    sdkErrorHandler: SdkErrorHandler,
    coroutineContext: CoroutineContext = ioDispatcher,
    timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    exportTimeoutMs: Long = EXPORT_REQUEST_TIMEOUT_MS,
) : SpanExporter {

    private val exporter = TelemetryExporter(
        initialDelayMs,
        maxAttemptIntervalMs,
        maxAttempts,
        sdkErrorHandler,
        coroutineContext,
        timeSource,
        workerCount = maxConcurrentRequests,
        exportTimeoutMs = exportTimeoutMs,
    ) {
        otlpClient.exportTraces(it)
    }

    override suspend fun export(telemetry: List<SpanData>): OperationResultCode {
        return exporter.export(telemetry)
    }

    override suspend fun forceFlush(): OperationResultCode = exporter.forceFlush()

    override suspend fun shutdown(): OperationResultCode = try {
        exporter.shutdown()
    } finally {
        otlpClient.release()
    }
}
