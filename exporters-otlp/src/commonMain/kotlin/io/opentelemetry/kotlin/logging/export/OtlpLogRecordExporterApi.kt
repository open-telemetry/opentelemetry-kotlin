package io.opentelemetry.kotlin.logging.export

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
 * Creates a log record exporter that sends telemetry over OTLP HTTP.
 */
@ExperimentalApi
public fun ExportConfigDsl.otlpHttpLogRecordExporter(
    block: (OtlpHttpExporterConfigDsl.() -> Unit)? = null,
): LogRecordExporter {
    val config = buildOtlpHttpConfig(sdkErrorHandler, OtlpEndpoint.Logs, block = block)
    val client = createOtlpHttpClient(sdkErrorHandler, config)
    return OtlpHttpLogRecordExporter(
        client,
        config.exporterSettings.maxConcurrentRequests,
        EXPORT_INITIAL_DELAY_MS,
        EXPORT_MAX_ATTEMPT_INTERVAL_MS,
        EXPORT_MAX_ATTEMPTS,
        sdkErrorHandler,
    )
}

/**
 * Creates an experimental log record exporter that writes each log record as OTLP JSON to stdout,
 * a sink, or a file.
 */
@ExperimentalApi
public fun ExportConfigDsl.otlpFileLogRecordExporter(
    block: (OtlpFileExporterConfigDsl.() -> Unit)? = null,
): LogRecordExporter =
    OtlpFileLogRecordExporter(
        fileExporter = createOtlpFileExporter(block),
        initialDelayMs = EXPORT_INITIAL_DELAY_MS,
        maxAttemptIntervalMs = EXPORT_MAX_ATTEMPT_INTERVAL_MS,
        maxAttempts = EXPORT_MAX_ATTEMPTS,
        sdkErrorHandler = sdkErrorHandler
    )
