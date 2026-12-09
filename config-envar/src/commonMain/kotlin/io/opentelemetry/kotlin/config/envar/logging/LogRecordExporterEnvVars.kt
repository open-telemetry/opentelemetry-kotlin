package io.opentelemetry.kotlin.config.envar.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BehaviorSupplier
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordExporterBehavior
import io.opentelemetry.kotlin.config.envar.Exporter
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Invalid
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Value
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadWarning
import io.opentelemetry.kotlin.config.envar.reader.ReportingEnvVarReader

/**
 * Maps `OTEL_LOGS_EXPORTER` onto exporter behavior. The value may be a comma-separated list.
 * Unrecognized exporter names are ignored and reported as warnings.
 */
@OptIn(ExperimentalApi::class)
class LogRecordExporterEnvVars(
    private val reader: ReportingEnvVarReader
) : BehaviorSupplier<LogRecordExporterBehavior> {
    override fun toBehavior(): LogRecordExporterBehavior {
        return reader.readStringAndTransform(LOGS_EXPORTER) { value ->
            val names = value.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            val console = if (Exporter.CONSOLE.value in names) ConsoleExporterBehavior() else null
            val http = if (Exporter.OTLP.value in names) {
                OtlpHttpLogRecordExporterEnvVars(reader).toBehavior()
            } else {
                null
            }
            val unknown = names.firstOrNull { Exporter.fromValue(it) == null }
            val warning = unknown?.let { EnvVarReadWarning(LOGS_EXPORTER, "Unknown value '$it'; ignoring") }
            when {
                console != null || http != null ->
                    Value(LogRecordExporterBehavior(console = console, http = http), warning)
                warning != null -> Invalid(warning)
                else -> Value(null) // Only known exporters that are not yet supported.
            }
        } ?: LogRecordExporterBehavior()
    }

    internal companion object {
        const val LOGS_EXPORTER = "OTEL_LOGS_EXPORTER"
    }
}
