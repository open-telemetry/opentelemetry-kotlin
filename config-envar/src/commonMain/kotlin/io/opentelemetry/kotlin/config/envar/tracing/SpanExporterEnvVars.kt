package io.opentelemetry.kotlin.config.envar.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BehaviorSupplier
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import io.opentelemetry.kotlin.config.envar.Exporter
import io.opentelemetry.kotlin.config.envar.parseExporters
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Invalid
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Unset
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Value
import io.opentelemetry.kotlin.config.envar.reader.ReportingEnvVarReader

/**
 * Maps `OTEL_TRACES_EXPORTER`, a comma-separated list such as `otlp,console`, onto exporter behavior.
 * Unrecognized exporter names are ignored and reported as warnings.
 *
 * https://opentelemetry.io/docs/specs/otel/configuration/sdk-environment-variables/#exporter-selection
 */
@OptIn(ExperimentalApi::class)
class SpanExporterEnvVars(
    private val reader: ReportingEnvVarReader,
) : BehaviorSupplier<SpanExporterBehavior> {
    override fun toBehavior(): SpanExporterBehavior =
        reader.readStringListAndTransform<SpanExporterBehavior>(TRACES_EXPORTER) { values ->
            when (val result = parseExporters(TRACES_EXPORTER, values, notForThisSignal = setOf(Exporter.PROMETHEUS))) {
                is Value -> Value(fromExporters(result.value), result.warning)
                is Invalid -> result
                Unset -> Unset
            }
        } ?: SpanExporterBehavior()

    // Known exporters that are not supported yet, such as `none` or `logging`, are left unset.
    private fun fromExporters(exporters: Set<Exporter>) = SpanExporterBehavior(
        console = ConsoleExporterBehavior().takeIf { Exporter.CONSOLE in exporters },
        http = OtlpHttpSpanExporterEnvVars(reader).takeIf { Exporter.OTLP in exporters }?.toBehavior(),
    )

    internal companion object {
        const val TRACES_EXPORTER = "OTEL_TRACES_EXPORTER"
        const val OTLP_TRACES_ENDPOINT = "OTEL_EXPORTER_OTLP_TRACES_ENDPOINT"
        const val OTLP_TRACES_TIMEOUT = "OTEL_EXPORTER_OTLP_TRACES_TIMEOUT"
        const val OTLP_TRACES_HEADERS = "OTEL_EXPORTER_OTLP_TRACES_HEADERS"
    }
}
