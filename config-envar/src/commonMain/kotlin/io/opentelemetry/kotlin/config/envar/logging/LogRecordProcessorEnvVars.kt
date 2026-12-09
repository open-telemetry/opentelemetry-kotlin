package io.opentelemetry.kotlin.config.envar.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BehaviorSupplier
import io.opentelemetry.kotlin.behavior.logging.LogRecordExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.SimpleLogRecordProcessorBehavior
import io.opentelemetry.kotlin.config.envar.reader.ReportingEnvVarReader

/**
 * Maps `OTEL_LOGS_EXPORTER` onto processor behavior. The `console` exporter is paired with a simple processor,
 * as the stdout exporter spec recommends; other exporters use the batch processor.
 * Unrecognized exporter names are ignored and reported as warnings.
 *
 * https://opentelemetry.io/docs/specs/otel/configuration/sdk-environment-variables/#exporter-selection
 * https://opentelemetry.io/docs/specs/otel/logs/sdk_exporters/stdout/
 */
@OptIn(ExperimentalApi::class)
class LogRecordProcessorEnvVars(
    private val reader: ReportingEnvVarReader,
) : BehaviorSupplier<LogRecordProcessorBehavior> {
    override fun toBehavior(): LogRecordProcessorBehavior {
        val exporter = LogRecordExporterEnvVars(reader).toBehavior()
        return LogRecordProcessorBehavior(
            simple = exporter.console?.let { SimpleLogRecordProcessorBehavior(LogRecordExporterBehavior(console = it)) },
            batch = BatchLogRecordProcessorEnvVars(reader, LogRecordExporterBehavior(http = exporter.http)).toBehavior(),
        )
    }
}
