package io.opentelemetry.kotlin.config.envar.logging

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.BatchLogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordExporterBehavior
import io.opentelemetry.kotlin.config.envar.Exporter
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadWarning
import io.opentelemetry.kotlin.config.envar.reader.reportingEnvVarReader
import kotlin.test.Test
import kotlin.test.assertEquals

internal class BatchLogRecordProcessorEnvVarsTest {
    @Test
    fun readBatchSettings() {
        val env = mapOf(
            "OTEL_BLRP_SCHEDULE_DELAY" to "100",
            "OTEL_BLRP_EXPORT_TIMEOUT" to "0",
            "OTEL_BLRP_MAX_QUEUE_SIZE" to "40",
            "OTEL_BLRP_MAX_EXPORT_BATCH_SIZE" to "20",
            "OTEL_LOGS_EXPORTER" to Exporter.CONSOLE.toString(),
        )
        assertEquals(
            BatchLogRecordProcessorBehavior(
                scheduleDelay = 100,
                exportTimeout = 0,
                maxQueueSize = 40,
                requestedQueueSize = 20,
                exporter = LogRecordExporterBehavior(
                    console = ConsoleExporterBehavior(),
                ),
            ),
            BatchLogRecordProcessorEnvVars(reportingEnvVarReader(env::get)).toBehavior(),
        )
    }

    @Test
    fun ignoresInvalidSizes() {
        val warnings = mutableListOf<EnvVarReadWarning>()
        val reader = reportingEnvVarReader({ "0" }, warnings::add)
        assertEquals(
            BatchLogRecordProcessorBehavior(
                scheduleDelay = 0,
                exportTimeout = 0,
                maxQueueSize = null,
                requestedQueueSize = null,
                exporter = LogRecordExporterBehavior(),
            ),
            BatchLogRecordProcessorEnvVars(reader).toBehavior(),
        )
        assertEquals(3, warnings.size)
    }

    @Test
    fun leavesUnsetBatchSettingsUnset() {
        assertEquals(
            BatchLogRecordProcessorBehavior(
                exporter = LogRecordExporterBehavior(),
            ),
            BatchLogRecordProcessorEnvVars(reportingEnvVarReader({ null })).toBehavior()
        )
    }

    @Test
    fun ignoresBatchSpanProcessorSettings() {
        val env = mapOf(
            "OTEL_BSP_SCHEDULE_DELAY" to "100",
            "OTEL_BSP_EXPORT_TIMEOUT" to "200",
            "OTEL_BSP_MAX_QUEUE_SIZE" to "40",
            "OTEL_BSP_MAX_EXPORT_BATCH_SIZE" to "20",
        )
        assertEquals(
            BatchLogRecordProcessorBehavior(
                exporter = LogRecordExporterBehavior()
            ),
            BatchLogRecordProcessorEnvVars(reportingEnvVarReader(env::get)).toBehavior()
        )
    }

    @Test
    fun warnsWhenExplicitBatchSizeIsCapped() {
        for ((queue, requested, effective) in listOf(
            Triple("100", "200", 100),
            Triple(null, "4096", 2048),
        )) {
            val warnings = mutableListOf<EnvVarReadWarning>()
            val env = mapOf(
                "OTEL_BLRP_MAX_QUEUE_SIZE" to queue,
                "OTEL_BLRP_MAX_EXPORT_BATCH_SIZE" to requested,
            )
            val behavior = BatchLogRecordProcessorEnvVars(reportingEnvVarReader(env::get, warnings::add)).toBehavior()

            assertEquals(effective, behavior.maxExportBatchSize)
            assertEquals(
                listOf(
                    EnvVarReadWarning(
                        "OTEL_BLRP_MAX_EXPORT_BATCH_SIZE",
                        "Value $requested exceeds OTEL_BLRP_MAX_QUEUE_SIZE ($effective); using $effective instead",
                    ),
                ),
                warnings,
            )
        }
    }

    @Test
    fun doesNotWarnForValidOrDefaultBatchSize() {
        for ((queue, requested, effective) in listOf(
            Triple("100", null, 100),
            Triple("100", "100", 100),
            Triple("100", "50", 50),
            Triple(null, null, null),
        )) {
            val warnings = mutableListOf<EnvVarReadWarning>()
            val env = mapOf(
                "OTEL_BLRP_MAX_QUEUE_SIZE" to queue,
                "OTEL_BLRP_MAX_EXPORT_BATCH_SIZE" to requested,
            )
            val behavior = BatchLogRecordProcessorEnvVars(reportingEnvVarReader(env::get, warnings::add)).toBehavior()

            assertEquals(effective, behavior.maxExportBatchSize)
            assertEquals(emptyList(), warnings)
        }
    }
}
