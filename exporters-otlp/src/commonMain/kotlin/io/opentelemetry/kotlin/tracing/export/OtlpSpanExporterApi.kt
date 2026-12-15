package io.opentelemetry.kotlin.tracing.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.export.EXPORT_INITIAL_DELAY_MS
import io.opentelemetry.kotlin.export.EXPORT_MAX_ATTEMPTS
import io.opentelemetry.kotlin.export.EXPORT_MAX_ATTEMPT_INTERVAL_MS
import io.opentelemetry.kotlin.export.OtlpEndpoint
import io.opentelemetry.kotlin.export.OtlpFileExporterConfigDsl
import io.opentelemetry.kotlin.export.OtlpHttpExporterConfigDsl
import io.opentelemetry.kotlin.export.buildOtlpHttpConfig
import io.opentelemetry.kotlin.export.createOtlpFileExporter
import io.opentelemetry.kotlin.export.createOtlpHttpClient
import io.opentelemetry.kotlin.init.ExportConfigDsl

/**
 * Creates a span exporter that sends telemetry over OTLP HTTP.
 */
@ExperimentalApi
public fun ExportConfigDsl.otlpHttpSpanExporter(
    block: (OtlpHttpExporterConfigDsl.() -> Unit)? = null,
): SpanExporter {
    val config = buildOtlpHttpConfig(sdkErrorHandler, OtlpEndpoint.Traces, block = block)
    val client = createOtlpHttpClient(sdkErrorHandler, config)
    return OtlpHttpSpanExporter(
        client,
        config.exporterSettings.maxConcurrentRequests,
        EXPORT_INITIAL_DELAY_MS,
        EXPORT_MAX_ATTEMPT_INTERVAL_MS,
        EXPORT_MAX_ATTEMPTS,
        sdkErrorHandler,
        exportTimeoutMs = config.httpConfig.timeoutMs,
    )
}

/**
 * Creates a span exporter that writes telemetry to a file.
 */
@OptIn(ExperimentalApi::class)
internal fun ExportConfigDsl.otlpFileSpanExporter(
    block: (OtlpFileExporterConfigDsl.() -> Unit)? = null,
): SpanExporter =
    OtlpFileSpanExporter(
        fileExporter = createOtlpFileExporter(block),
        initialDelayMs = EXPORT_INITIAL_DELAY_MS,
        maxAttemptIntervalMs = EXPORT_MAX_ATTEMPT_INTERVAL_MS,
        maxAttempts = EXPORT_MAX_ATTEMPTS,
        sdkErrorHandler = sdkErrorHandler
    )
