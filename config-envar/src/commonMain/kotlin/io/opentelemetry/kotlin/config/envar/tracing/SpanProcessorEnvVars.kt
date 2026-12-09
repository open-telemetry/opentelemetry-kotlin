package io.opentelemetry.kotlin.config.envar.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BehaviorSupplier
import io.opentelemetry.kotlin.behavior.tracing.SimpleSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanProcessorBehavior
import io.opentelemetry.kotlin.config.envar.reader.ReportingEnvVarReader

/**
 * Maps `OTEL_TRACES_EXPORTER` onto processor behavior. The `console` exporter is paired with a simple processor,
 * as the stdout exporter spec recommends; other exporters use the batch processor.
 * Unrecognized exporter names are ignored and reported as warnings.
 *
 * https://opentelemetry.io/docs/specs/otel/configuration/sdk-environment-variables/#exporter-selection
 * https://opentelemetry.io/docs/specs/otel/trace/sdk_exporters/stdout/
 */
@OptIn(ExperimentalApi::class)
class SpanProcessorEnvVars(
    private val reader: ReportingEnvVarReader,
) : BehaviorSupplier<SpanProcessorBehavior> {
    override fun toBehavior(): SpanProcessorBehavior {
        val exporter = SpanExporterEnvVars(reader).toBehavior()
        return SpanProcessorBehavior(
            simple = exporter.console?.let { SimpleSpanProcessorBehavior(SpanExporterBehavior(console = it)) },
            batch = BatchSpanProcessorEnvVars(reader, SpanExporterBehavior(http = exporter.http)).toBehavior(),
        )
    }
}
