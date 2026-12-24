package io.opentelemetry.kotlin.config.envar.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BehaviorSupplier
import io.opentelemetry.kotlin.behavior.OtlpExporter
import io.opentelemetry.kotlin.behavior.metrics.OtlpHttpMetricExporterBehavior
import io.opentelemetry.kotlin.config.envar.OpenTelemetryEnvVars
import io.opentelemetry.kotlin.config.envar.reader.ReportingEnvVarReader

/**
 * Reads OTLP HTTP Metric Exporter-specific environment variables and maps them to the corresponding
 * behavior configuration.
 */
@OptIn(ExperimentalApi::class)
class OtlpHttpMetricExporterEnvVars(
    private val reader: ReportingEnvVarReader
) : BehaviorSupplier<OtlpHttpMetricExporterBehavior> {
    override fun toBehavior(): OtlpHttpMetricExporterBehavior {
        val signalEndpoint = reader.readString(OTLP_METRICS_ENDPOINT)
        val endpoint = reader.readString(OpenTelemetryEnvVars.OTLP_ENDPOINT)
        val timeout = reader.readNonNegativeLong(OTLP_METRICS_TIMEOUT)
            ?: reader.readNonNegativeLong(OpenTelemetryEnvVars.OTLP_TIMEOUT)
        val headers = OtlpExporter.buildHeaderMap(
            reader.readString(OTLP_METRICS_HEADERS)
                ?: reader.readString(OpenTelemetryEnvVars.OTLP_HEADERS)
        )
        return OtlpHttpMetricExporterBehavior(
            endpoint = endpoint,
            signalEndpoint = signalEndpoint,
            timeout = timeout,
            headers = headers,
        )
    }

    internal companion object {
        const val OTLP_METRICS_ENDPOINT = "OTEL_EXPORTER_OTLP_METRICS_ENDPOINT"
        const val OTLP_METRICS_TIMEOUT = "OTEL_EXPORTER_OTLP_METRICS_TIMEOUT"
        const val OTLP_METRICS_HEADERS = "OTEL_EXPORTER_OTLP_METRICS_HEADERS"
    }
}
