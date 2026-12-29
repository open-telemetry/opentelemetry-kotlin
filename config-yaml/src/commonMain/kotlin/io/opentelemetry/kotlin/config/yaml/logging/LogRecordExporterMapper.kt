package io.opentelemetry.kotlin.config.yaml.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordExporterBehavior
import io.opentelemetry.kotlin.config.schema.model.LogRecordExporter
import io.opentelemetry.kotlin.config.yaml.reportUnsupported
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps `logger_provider.processors.exporter` onto its behavior. Exporters the SDK does not support,
 * such as `otlp_grpc`, are dropped and reported to [sdkErrorHandler].
 */
@OptIn(ExperimentalApi::class)
fun LogRecordExporter.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): LogRecordExporterBehavior {
    otlpGrpc?.let { sdkErrorHandler.reportUnsupported(EXPORTER_SECTION, "otlp_grpc") }
    otlpFileDevelopment?.let { sdkErrorHandler.reportUnsupported(EXPORTER_SECTION, "otlp_file/development") }
    return LogRecordExporterBehavior(
        console = console?.let { ConsoleExporterBehavior() },
        http = otlpHttp?.toBehavior()
    )
}

private const val EXPORTER_SECTION = "logger_provider.processors.exporter"
