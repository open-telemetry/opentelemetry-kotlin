package io.opentelemetry.kotlin.config.envar.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BehaviorSupplier
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordExporterBehavior
import io.opentelemetry.kotlin.config.envar.Exporter
import io.opentelemetry.kotlin.config.envar.parseExporters
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Invalid
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Unset
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Value
import io.opentelemetry.kotlin.config.envar.reader.ReportingEnvVarReader

/**
 * Maps `OTEL_LOGS_EXPORTER`, a comma-separated list such as `otlp,console`, onto exporter behavior.
 * Unrecognized exporter names are ignored and reported as warnings.
 *
 * https://opentelemetry.io/docs/specs/otel/configuration/sdk-environment-variables/#exporter-selection
 */
@OptIn(ExperimentalApi::class)
class LogRecordExporterEnvVars(
    private val reader: ReportingEnvVarReader
) : BehaviorSupplier<LogRecordExporterBehavior> {
    override fun toBehavior(): LogRecordExporterBehavior =
        reader.readStringListAndTransform<LogRecordExporterBehavior>(LOGS_EXPORTER) { values ->
            when (val result = parseExporters(LOGS_EXPORTER, values, notForThisSignal = setOf(Exporter.PROMETHEUS))) {
                is Value -> Value(fromExporters(result.value), result.warning)
                is Invalid -> result
                Unset -> Unset
            }
        } ?: LogRecordExporterBehavior()

    // Known exporters that are not supported yet, such as `none` or `logging`, are left unset.
    private fun fromExporters(exporters: Set<Exporter>) = LogRecordExporterBehavior(
        console = ConsoleExporterBehavior().takeIf { Exporter.CONSOLE in exporters },
        http = OtlpHttpLogRecordExporterEnvVars(reader).takeIf { Exporter.OTLP in exporters }?.toBehavior(),
    )

    internal companion object {
        const val LOGS_EXPORTER = "OTEL_LOGS_EXPORTER"
    }
}
