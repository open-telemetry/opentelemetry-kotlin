package io.opentelemetry.kotlin.config.yaml.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.metrics.PushMetricExporterBehavior
import io.opentelemetry.kotlin.config.schema.model.PushMetricExporter
import io.opentelemetry.kotlin.config.yaml.reportUnsupported
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps `meter_provider.readers.periodic.exporter` onto its behavior. Exporters the SDK does not support,
 * such as `otlp_grpc`, are dropped and reported to [sdkErrorHandler].
 */
@OptIn(ExperimentalApi::class)
fun PushMetricExporter.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): PushMetricExporterBehavior {
    otlpGrpc?.let { sdkErrorHandler.reportUnsupported(EXPORTER_SECTION, "otlp_grpc") }
    otlpFileDevelopment?.let { sdkErrorHandler.reportUnsupported(EXPORTER_SECTION, "otlp_file/development") }
    return PushMetricExporterBehavior(
        console = console?.let { ConsoleExporterBehavior() },
        http = otlpHttp?.toBehavior(sdkErrorHandler),
    )
}

private const val EXPORTER_SECTION = "meter_provider.readers.periodic.exporter"
