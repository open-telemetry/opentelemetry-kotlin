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
import io.opentelemetry.kotlin.config.envar.parseExporters
import io.opentelemetry.kotlin.config.envar.reader.ReportingEnvVarReader

/**
 * Maps `OTEL_METRICS_EXPORTER`, a comma-separated list such as `otlp,console`, onto metric readers.
 * Each implemented exporter gets its own reader, in the order listed: push exporters get a periodic reader
 * and `prometheus` gets a pull reader. Unrecognized exporter names are ignored and reported as warnings.
 * `none` disables exporters unless the list also names an implemented exporter.
 *
 * https://opentelemetry.io/docs/specs/otel/configuration/sdk-environment-variables/#exporter-selection
 */
@OptIn(ExperimentalApi::class)
internal class MetricExporterEnvVars(private val reader: ReportingEnvVarReader) {
    fun toBehavior(): List<MetricReaderBehavior>? {
        val maxExportBatchSize = reader.readNonNegativeInt(MAX_BATCH_SIZE, acceptZero = false)
        val exporters = reader.readStringListAndTransform(METRICS_EXPORTER) { values ->
            parseExporters(METRICS_EXPORTER, values)
        }.orEmpty()
        val readers = exporters.mapNotNull { toReader(it, maxExportBatchSize) }

        return when {
            readers.isNotEmpty() -> readers
            Exporter.NONE in exporters -> emptyList()
            maxExportBatchSize != null -> listOf(periodicReader(maxExportBatchSize, exporter = null))
            else -> null
        }
    }

    // Known exporters that are not supported yet, such as `logging`, and `none` create no reader.
    private fun toReader(exporter: Exporter, maxExportBatchSize: Int?): MetricReaderBehavior? =
        when (exporter) {
            Exporter.OTLP -> periodicReader(
                maxExportBatchSize,
                PushMetricExporterBehavior(http = OtlpHttpMetricExporterEnvVars(reader).toBehavior()),
            )
            Exporter.CONSOLE -> periodicReader(
                maxExportBatchSize,
                PushMetricExporterBehavior(console = ConsoleExporterBehavior()),
            )
            Exporter.PROMETHEUS -> MetricReaderBehavior(
                pull = PullMetricReaderBehavior(
                    exporter = PullMetricExporterBehavior(prometheus = PrometheusMetricExporterBehavior()),
                ),
            )
            else -> null
        }

    private fun periodicReader(maxExportBatchSize: Int?, exporter: PushMetricExporterBehavior?) =
        MetricReaderBehavior(
            periodic = PeriodicMetricReaderBehavior(
                maxExportBatchSize = maxExportBatchSize,
                exporter = exporter,
            ),
        )

    internal companion object {
        const val METRICS_EXPORTER = "OTEL_METRICS_EXPORTER"
        const val MAX_BATCH_SIZE = "OTEL_METRIC_EXPORT_MAX_BATCH_SIZE"
    }
}
