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
    fun `pairs the console exporter with a simple processor`() {
        val configs = mapOf(LogRecordExporterEnvVars.LOGS_EXPORTER to "console")
        assertEquals(
            LogRecordProcessorBehavior(
                simple = SimpleLogRecordProcessorBehavior(LogRecordExporterBehavior(console = ConsoleExporterBehavior())),
                batch = BatchLogRecordProcessorBehavior(exporter = LogRecordExporterBehavior()),
            ),
            toBehavior(configs::get),
        )
    }

    @Test
    fun `splits an exporter list between the simple and batch processors`() {
        val configs = mapOf(LogRecordExporterEnvVars.LOGS_EXPORTER to "otlp,console")
        assertEquals(
            LogRecordProcessorBehavior(
                simple = SimpleLogRecordProcessorBehavior(LogRecordExporterBehavior(console = ConsoleExporterBehavior())),
                batch = BatchLogRecordProcessorBehavior(exporter = LogRecordExporterBehavior(http = OtlpHttpLogsExporterBehavior())),
            ),
            toBehavior(configs::get),
        )
    }

    private fun toBehavior(getEnvVar: (String) -> String?) =
        LogRecordProcessorEnvVars(
            reportingEnvVarReader(getEnvVar)
        ).toBehavior()
}
