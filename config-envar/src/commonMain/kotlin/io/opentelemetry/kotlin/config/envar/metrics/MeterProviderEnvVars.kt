package io.opentelemetry.kotlin.config.envar.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BehaviorSupplier
import io.opentelemetry.kotlin.behavior.metrics.ExemplarFilter
import io.opentelemetry.kotlin.behavior.metrics.MeterProviderBehavior
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Invalid
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadResult.Value
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadWarning
import io.opentelemetry.kotlin.config.envar.reader.ReportingEnvVarReader

/** Maps metrics environment variables onto behavior, leaving absent settings unset. */
@OptIn(ExperimentalApi::class)
internal class MeterProviderEnvVars(
    private val reader: ReportingEnvVarReader,
) : BehaviorSupplier<MeterProviderBehavior> {
    override fun toBehavior(): MeterProviderBehavior = MeterProviderBehavior(
        readers = MetricExporterEnvVars(reader).toBehavior(),
        exemplarFilter = reader.readStringAndTransform(EXEMPLAR_FILTER) { name ->
            ExemplarFilter.entries.find { it.name.equals(name, ignoreCase = true) }
                ?.let { Value(it) }
                ?: Invalid(EnvVarReadWarning(EXEMPLAR_FILTER, "Unknown value '$name'; ignoring"))
        },
    )

    internal companion object {
        const val EXEMPLAR_FILTER = "OTEL_METRICS_EXEMPLAR_FILTER"
    }
}
