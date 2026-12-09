package io.opentelemetry.kotlin.config.envar.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BehaviorSupplier
import io.opentelemetry.kotlin.behavior.logging.LogRecordExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.SimpleLogRecordProcessorBehavior
import io.opentelemetry.kotlin.config.envar.reader.ReportingEnvVarReader

/**
 * Maps `OTEL_LOGS_EXPORTER` onto processor behavior.
 * Unrecognized exporter names are ignored and reported as warnings.
 *
 * The stdout (console) exporter is paired with a simple processor, as the spec recommends.
 *
 * https://opentelemetry.io/docs/specs/otel/configuration/sdk-environment-variables/#exporter-selection
 */
@OptIn(ExperimentalApi::class)
class LogRecordProcessorEnvVars(
    private val reader: ReportingEnvVarReader,
) : BehaviorSupplier<LogRecordProcessorBehavior> {
    override fun toBehavior(): LogRecordProcessorBehavior {
        val batch = BatchLogRecordProcessorEnvVars(reader).toBehavior()
        val console = batch.exporter?.console ?: return LogRecordProcessorBehavior(batch = batch)
        // Console is exported by the simple processor only; the batch processor keeps the other exporters.
        return LogRecordProcessorBehavior(
            simple = SimpleLogRecordProcessorBehavior(exporter = LogRecordExporterBehavior(console = console)),
            batch = batch.copy(
                delegate = batch.delegate.copy(exporter = LogRecordExporterBehavior(http = batch.exporter?.http)),
            ),
        )
    }
}
