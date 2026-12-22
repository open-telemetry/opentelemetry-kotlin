package io.opentelemetry.kotlin.config.envar.tracing

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.BatchSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import io.opentelemetry.kotlin.config.envar.Exporter
import io.opentelemetry.kotlin.config.envar.reader.EnvVarReadWarning
import io.opentelemetry.kotlin.config.envar.reader.reportingEnvVarReader
import kotlin.test.Test
import kotlin.test.assertEquals

internal class BatchSpanProcessorEnvVarsTest {

    @Test
    fun readsBatchSettings() {
        val env = mapOf(
            BatchSpanProcessorEnvVars.SCHEDULE_DELAY to "100",
            BatchSpanProcessorEnvVars.EXPORT_TIMEOUT to "0",
            BatchSpanProcessorEnvVars.MAX_QUEUE_SIZE to "40",
            BatchSpanProcessorEnvVars.MAX_EXPORT_BATCH_SIZE to "20",
            SpanExporterEnvVars.TRACES_EXPORTER to Exporter.CONSOLE.toString(),
        )
        assertEquals(
            BatchSpanProcessorBehavior(
                scheduleDelay = 100,
                exportTimeout = 0,
                maxQueueSize = 40,
                requestedQueueSize = 20,
                SpanExporterBehavior(
                    console = ConsoleExporterBehavior()
                )
            ),
            BatchSpanProcessorEnvVars(reportingEnvVarReader(env::get)).toBehavior(),
        )
    }

    @Test
    fun ignoresInvalidSizes() {
        val warnings = mutableListOf<EnvVarReadWarning>()
        val reader = reportingEnvVarReader({ "0" }, warnings::add)
        assertEquals(
            BatchSpanProcessorBehavior(
                scheduleDelay = 0,
                exportTimeout = 0,
                exporter = SpanExporterBehavior()
            ),
            BatchSpanProcessorEnvVars(reader).toBehavior(),
        )
        assertEquals(3, warnings.size)
    }

    @Test
    fun leavesUnsetBatchSettingsUnset() {
        assertEquals(
            BatchSpanProcessorBehavior(
                exporter = SpanExporterBehavior(),
            ),
            BatchSpanProcessorEnvVars(reportingEnvVarReader({ null })).toBehavior()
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
                "OTEL_BSP_MAX_QUEUE_SIZE" to queue,
                "OTEL_BSP_MAX_EXPORT_BATCH_SIZE" to requested,
            )
            val behavior = BatchSpanProcessorEnvVars(reportingEnvVarReader(env::get, warnings::add)).toBehavior()

            assertEquals(effective, behavior.maxExportBatchSize)
            assertEquals(
                listOf(
                    EnvVarReadWarning(
                        "OTEL_BSP_MAX_EXPORT_BATCH_SIZE",
                        "Value $requested exceeds OTEL_BSP_MAX_QUEUE_SIZE ($effective); using $effective instead",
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
                "OTEL_BSP_MAX_QUEUE_SIZE" to queue,
                "OTEL_BSP_MAX_EXPORT_BATCH_SIZE" to requested,
            )
            val behavior = BatchSpanProcessorEnvVars(reportingEnvVarReader(env::get, warnings::add)).toBehavior()

            assertEquals(effective, behavior.maxExportBatchSize)
            assertEquals(emptyList(), warnings)
        }
    }
}
