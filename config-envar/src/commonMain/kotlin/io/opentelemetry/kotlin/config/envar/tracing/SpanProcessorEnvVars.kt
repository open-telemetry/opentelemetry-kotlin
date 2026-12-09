package io.opentelemetry.kotlin.config.envar.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BehaviorSupplier
import io.opentelemetry.kotlin.behavior.tracing.SimpleSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanProcessorBehavior
import io.opentelemetry.kotlin.config.envar.reader.ReportingEnvVarReader

/**
 * Maps `OTEL_TRACES_EXPORTER` onto processor behavior.
 * Unrecognized exporter names are ignored and reported as warnings.
 *
 * The stdout (console) exporter is paired with a simple processor, as the spec recommends.
 *
 * https://opentelemetry.io/docs/specs/otel/configuration/sdk-environment-variables/#exporter-selection
 */
@OptIn(ExperimentalApi::class)
class SpanProcessorEnvVars(
    private val reader: ReportingEnvVarReader,
) : BehaviorSupplier<SpanProcessorBehavior> {
    override fun toBehavior(): SpanProcessorBehavior {
        val batch = BatchSpanProcessorEnvVars(reader).toBehavior()
        val console = batch.exporter?.console ?: return SpanProcessorBehavior(batch = batch)
        // Console is exported by the simple processor only; the batch processor keeps the other exporters.
        return SpanProcessorBehavior(
            simple = SimpleSpanProcessorBehavior(exporter = SpanExporterBehavior(console = console)),
            batch = batch.copy(
                delegate = batch.delegate.copy(exporter = SpanExporterBehavior(http = batch.exporter?.http)),
            ),
        )
    }
}
