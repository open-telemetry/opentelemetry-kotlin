package io.opentelemetry.kotlin.tracing.export

import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.sdkGuard
import io.opentelemetry.kotlin.error.sdkGuardOrDefault
import io.opentelemetry.kotlin.error.sdkGuardOrDefaultSuspend
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.OtlpFileExporter
import io.opentelemetry.kotlin.export.OtlpJsonSpanEncoder
import io.opentelemetry.kotlin.export.OtlpResponse
import io.opentelemetry.kotlin.export.TelemetryExporter
import io.opentelemetry.kotlin.ioDispatcher
import io.opentelemetry.kotlin.tracing.data.SpanData
import kotlin.coroutines.CoroutineContext

/**
 * A [SpanExporter] that outputs span data in JSON format to a file.
 */
internal class OtlpFileSpanExporter(
    private val fileExporter: OtlpFileExporter = OtlpFileExporter(),
    initialDelayMs: Long,
    maxAttemptIntervalMs: Long,
    maxAttempts: Int,
    private val sdkErrorHandler: SdkErrorHandler,
    coroutineContext: CoroutineContext = ioDispatcher
) : SpanExporter {

    private val encoder = OtlpJsonSpanEncoder(sdkErrorHandler)

    init {
        fileExporter.useCoroutineContext(coroutineContext)
        fileExporter.useSdkErrorHandler(sdkErrorHandler)
    }

    private val exporter = TelemetryExporter<SpanData>(
        initialDelayMs,
        maxAttemptIntervalMs,
        maxAttempts,
        sdkErrorHandler,
        coroutineContext
    ) { telemetry ->
        val encodedTelemetry = sdkErrorHandler.sdkGuardOrDefault(null, "OTLP file encoding failed") {
            telemetry.map { encoder.encode(it) }
        }
        if (encodedTelemetry == null) {
            OtlpResponse.EncodingFailed
        } else {
            fileExporter.exportTelemetry(encodedTelemetry)
        }
    }

    override suspend fun export(telemetry: List<SpanData>): OperationResultCode {
        return exporter.export(telemetry)
    }

    override suspend fun forceFlush(): OperationResultCode {
        val result = exporter.forceFlush()
        val flushed = sdkErrorHandler.sdkGuardOrDefaultSuspend(OperationResultCode.Failure, "OTLP file flush failed") {
            fileExporter.flush()
        }
        return if (result == OperationResultCode.Failure || flushed == OperationResultCode.Failure) {
            OperationResultCode.Failure
        } else {
            OperationResultCode.Success
        }
    }

    override suspend fun shutdown(): OperationResultCode {
        var result: OperationResultCode = OperationResultCode.Failure
        var completed = false
        try {
            result = exporter.shutdown()
            completed = true
        } finally {
            if (!completed) {
                // Cancelled or failed while waiting for workers: arrange the close without waiting
                // for an in-flight write, so the caller isn't blocked.
                sdkErrorHandler.sdkGuard("OTLP file close failed") {
                    fileExporter.requestClose()
                }
            }
        }
        val closed = sdkErrorHandler.sdkGuardOrDefaultSuspend(OperationResultCode.Failure, "OTLP file close failed") {
            fileExporter.close()
        }
        return if (result == OperationResultCode.Failure || closed == OperationResultCode.Failure) {
            OperationResultCode.Failure
        } else {
            OperationResultCode.Success
        }
    }
}
