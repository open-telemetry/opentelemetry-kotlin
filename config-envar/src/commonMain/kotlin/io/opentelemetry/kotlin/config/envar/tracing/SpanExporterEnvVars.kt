package io.opentelemetry.kotlin.config.envar.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BehaviorSupplier
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.OtlpHttpSpanExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import io.opentelemetry.kotlin.config.envar.Exporter
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Invalid
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Value
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadWarning
import io.opentelemetry.kotlin.config.envar.reader.ReportingEnvVarReader

/**
 * Maps `OTEL_TRACES_EXPORTER` onto exporter behavior. The value may be a comma-separated list.
 * Unrecognized exporter names are ignored and reported as warnings.
 *
 * https://opentelemetry.io/docs/specs/otel/configuration/sdk-environment-variables/#exporter-selection
 */
@OptIn(ExperimentalApi::class)
class SpanExporterEnvVars(
    private val reader: ReportingEnvVarReader,
) : BehaviorSupplier<SpanExporterBehavior> {
    override fun toBehavior(): SpanExporterBehavior = reader.readStringAndTransform(TRACES_EXPORTER) { value ->
        val names = value.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val console = if (Exporter.CONSOLE.value in names) ConsoleExporterBehavior() else null
        val http = if (Exporter.OTLP.value in names) OtlpHttpSpanExporterEnvVars(reader).toBehavior() else null
        val unknown = names.firstOrNull { Exporter.fromValue(it) == null }
        val warning = unknown?.let { EnvVarReadWarning(TRACES_EXPORTER, "Unknown value '$it'; ignoring") }
        when {
            console != null || http != null -> Value(SpanExporterBehavior(console = console, http = http), warning)
            warning != null -> Invalid(warning)
            else -> Value(null) // Only known exporters that are not yet supported.
        }
    } ?: SpanExporterBehavior()

    internal companion object {
        const val TRACES_EXPORTER = "OTEL_TRACES_EXPORTER"
        const val OTLP_TRACES_ENDPOINT = "OTEL_EXPORTER_OTLP_TRACES_ENDPOINT"
        const val OTLP_TRACES_TIMEOUT = "OTEL_EXPORTER_OTLP_TRACES_TIMEOUT"
        const val OTLP_TRACES_HEADERS = "OTEL_EXPORTER_OTLP_TRACES_HEADERS"
    }
}
