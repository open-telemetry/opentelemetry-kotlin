package io.opentelemetry.kotlin.config.envar.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.metrics.MetricReaderBehavior
import io.opentelemetry.kotlin.behavior.metrics.PeriodicMetricReaderBehavior
import io.opentelemetry.kotlin.behavior.metrics.PrometheusMetricExporterBehavior
import io.opentelemetry.kotlin.behavior.metrics.PullMetricExporterBehavior
import io.opentelemetry.kotlin.behavior.metrics.PullMetricReaderBehavior
import io.opentelemetry.kotlin.behavior.metrics.PushMetricExporterBehavior
import io.opentelemetry.kotlin.config.envar.Exporter
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Invalid
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Value
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadWarning
import io.opentelemetry.kotlin.config.envar.reader.ReportingEnvVarReader

/**
 * Maps `OTEL_METRICS_EXPORTER` onto periodic or pull reader behavior.
 * Unrecognized exporter names are ignored and reported as warnings.
 *
 * https://opentelemetry.io/docs/specs/otel/configuration/sdk-environment-variables/#exporter-selection
 */
@OptIn(ExperimentalApi::class)
internal class MetricExporterEnvVars(private val reader: ReportingEnvVarReader) {
    fun toBehavior(): List<MetricReaderBehavior>? {
        val maxExportBatchSize = reader.readNonNegativeInt(MAX_BATCH_SIZE, acceptZero = false)
        val exporter = reader.readStringAndTransform(METRICS_EXPORTER) { name ->
            when (val parsed = Exporter.fromValue(name.lowercase())) {
                null -> Invalid(EnvVarReadWarning(METRICS_EXPORTER, "Unknown value '$name'; ignoring"))
                else -> Value(parsed)
            }
        }
        val pushExporter = when (exporter) {
            Exporter.OTLP -> PushMetricExporterBehavior(http = OtlpHttpMetricExporterEnvVars(reader).toBehavior())
            Exporter.CONSOLE -> PushMetricExporterBehavior(console = ConsoleExporterBehavior())
            Exporter.PROMETHEUS -> return listOf(
                MetricReaderBehavior(
                    pull = PullMetricReaderBehavior(
                        exporter = PullMetricExporterBehavior(prometheus = PrometheusMetricExporterBehavior()),
                    ),
                ),
            )
            Exporter.NONE -> return emptyList()
            else -> null
        }
        if (pushExporter == null && maxExportBatchSize == null) {
            return null
        }

        return listOf(
            MetricReaderBehavior(
                periodic = PeriodicMetricReaderBehavior(
                    maxExportBatchSize = maxExportBatchSize,
                    exporter = pushExporter,
                ),
            ),
        )
    }

    internal companion object {
        const val METRICS_EXPORTER = "OTEL_METRICS_EXPORTER"
        const val MAX_BATCH_SIZE = "OTEL_METRIC_EXPORT_MAX_BATCH_SIZE"
    }
}
