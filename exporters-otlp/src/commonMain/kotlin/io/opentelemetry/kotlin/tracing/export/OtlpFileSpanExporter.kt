package io.opentelemetry.kotlin.tracing.export

import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.sdkGuardOrDefault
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
        fileExporter.flush()
        return result
    }

    override suspend fun shutdown(): OperationResultCode {
        val result = exporter.shutdown()
        fileExporter.close()
        return result
    }
}
