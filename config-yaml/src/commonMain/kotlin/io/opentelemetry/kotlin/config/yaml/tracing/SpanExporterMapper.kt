package io.opentelemetry.kotlin.config.yaml.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import io.opentelemetry.kotlin.config.schema.model.SpanExporter
import io.opentelemetry.kotlin.config.yaml.reportUnsupported
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps `tracer_provider.processors.exporter` onto its behavior. Exporters the SDK does not support,
 * such as `otlp_grpc`, are dropped and reported to [sdkErrorHandler].
 */
@OptIn(ExperimentalApi::class)
fun SpanExporter.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): SpanExporterBehavior {
    otlpGrpc?.let { sdkErrorHandler.reportUnsupported(EXPORTER_SECTION, "otlp_grpc") }
    otlpFileDevelopment?.let { sdkErrorHandler.reportUnsupported(EXPORTER_SECTION, "otlp_file/development") }
    return SpanExporterBehavior(
        console = console?.let { ConsoleExporterBehavior() },
        http = otlpHttp?.toBehavior()
    )
}

private const val EXPORTER_SECTION = "tracer_provider.processors.exporter"
