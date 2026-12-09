package io.opentelemetry.kotlin.config.envar.logging

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.BatchLogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.OtlpHttpLogsExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.SimpleLogRecordProcessorBehavior
import io.opentelemetry.kotlin.config.envar.reader.reportingEnvVarReader
import kotlin.test.Test
import kotlin.test.assertEquals

internal class LogRecordProcessorEnvVarsTest {
    @Test
    fun `should map batch processor`() {
        val configs = mapOf(
            "OTEL_BLRP_SCHEDULE_DELAY" to "1",
            "OTEL_BLRP_EXPORT_TIMEOUT" to "2",
            "OTEL_BLRP_MAX_QUEUE_SIZE" to "3",
            "OTEL_BLRP_MAX_EXPORT_BATCH_SIZE" to "4",
        )
        assertEquals(
            LogRecordProcessorBehavior(
                batch = BatchLogRecordProcessorBehavior(
                    scheduleDelay = 1,
                    exportTimeout = 2,
                    maxQueueSize = 3,
                    requestedQueueSize = 4,
                    exporter = LogRecordExporterBehavior()
                )
            ),
            toBehavior(configs::get),
        )
    }

    @Test
    fun `should pair console with a simple processor and keep otlp in batch`() {
        val configs = mapOf(
            LogRecordExporterEnvVars.LOGS_EXPORTER to "otlp,console",
            OtlpHttpLogRecordExporterEnvVars.OTLP_LOGS_ENDPOINT to "http://localhost:4318/v1/logs",
        )
        assertEquals(
            LogRecordProcessorBehavior(
                simple = SimpleLogRecordProcessorBehavior(
                    exporter = LogRecordExporterBehavior(console = ConsoleExporterBehavior())
                ),
                batch = BatchLogRecordProcessorBehavior(
                    exporter = LogRecordExporterBehavior(
                        http = OtlpHttpLogsExporterBehavior(signalEndpoint = "http://localhost:4318/v1/logs")
                    )
                ),
            ),
            toBehavior(configs::get),
        )
    }

    private fun toBehavior(getEnvVar: (String) -> String?) =
        LogRecordProcessorEnvVars(
            reportingEnvVarReader(getEnvVar)
        ).toBehavior()
}
