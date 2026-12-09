package io.opentelemetry.kotlin.config.envar.tracing

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.BatchSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.OtlpHttpSpanExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SimpleSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanProcessorBehavior
import io.opentelemetry.kotlin.config.envar.Exporter
import io.opentelemetry.kotlin.config.envar.reader.reportingEnvVarReader
import kotlin.test.Test
import kotlin.test.assertEquals

internal class SpanProcessorEnvVarsTest {
    @Test
    fun `should leave unset env vars unset`() {
        assertEquals(
            SpanProcessorBehavior(batch = BatchSpanProcessorBehavior(exporter = SpanExporterBehavior())),
            toBehavior { null }
        )
    }

    @Test
    fun `maps span processor fields`() {
        val env = mapOf(
            BatchSpanProcessorEnvVars.SCHEDULE_DELAY to "100",
            BatchSpanProcessorEnvVars.EXPORT_TIMEOUT to "0",
            BatchSpanProcessorEnvVars.MAX_QUEUE_SIZE to "40",
            BatchSpanProcessorEnvVars.MAX_EXPORT_BATCH_SIZE to "20",
            SpanExporterEnvVars.TRACES_EXPORTER to Exporter.OTLP.value,
        )
        assertEquals(
            SpanProcessorBehavior(
                batch = BatchSpanProcessorBehavior(
                    scheduleDelay = 100,
                    exportTimeout = 0,
                    maxQueueSize = 40,
                    requestedQueueSize = 20,
                    SpanExporterBehavior(
                        http = OtlpHttpSpanExporterBehavior()
                    )
                )
            ),
            toBehavior(env::get)
        )
    }

    @Test
    fun `pairs the console exporter with a simple processor`() {
        val env = mapOf(SpanExporterEnvVars.TRACES_EXPORTER to Exporter.CONSOLE.value)
        assertEquals(
            SpanProcessorBehavior(
                simple = SimpleSpanProcessorBehavior(SpanExporterBehavior(console = ConsoleExporterBehavior())),
                batch = BatchSpanProcessorBehavior(exporter = SpanExporterBehavior()),
            ),
            toBehavior(env::get)
        )
    }

    @Test
    fun `splits an exporter list between the simple and batch processors`() {
        val env = mapOf(SpanExporterEnvVars.TRACES_EXPORTER to "otlp,console")
        assertEquals(
            SpanProcessorBehavior(
                simple = SimpleSpanProcessorBehavior(SpanExporterBehavior(console = ConsoleExporterBehavior())),
                batch = BatchSpanProcessorBehavior(exporter = SpanExporterBehavior(http = OtlpHttpSpanExporterBehavior())),
            ),
            toBehavior(env::get)
        )
    }

    private fun toBehavior(getEnvVar: (String) -> String?) =
        SpanProcessorEnvVars(reportingEnvVarReader(getEnvVar)).toBehavior()
}
