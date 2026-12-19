package io.opentelemetry.kotlin.config.yaml.tracing

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.BatchSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.OtlpHttpSpanExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import io.opentelemetry.kotlin.config.schema.model.BatchSpanProcessor
import io.opentelemetry.kotlin.config.schema.model.ConsoleExporter
import io.opentelemetry.kotlin.config.schema.model.NameStringValuePair
import io.opentelemetry.kotlin.config.schema.model.OtlpHttpExporter
import io.opentelemetry.kotlin.config.schema.model.SpanExporter
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class BatchSpanProcessorMapperTest {

    @Test
    fun everyFieldStartsWithDefaultValue() {
        val behavior = BatchSpanProcessor(exporter = SpanExporter()).toBehavior()
        assertEquals(
            BatchSpanProcessorBehavior(exporter = SpanExporterBehavior()),
            behavior
        )
    }

    @Test
    fun mapsFields() {
        val behavior = BatchSpanProcessor(
            scheduleDelay = 100,
            exportTimeout = 200,
            maxQueueSize = 400,
            maxExportBatchSize = 300,
            exporter = SpanExporter()
        ).toBehavior()
        assertEquals(
            BatchSpanProcessorBehavior(
                scheduleDelay = 100,
                exportTimeout = 200,
                maxQueueSize = 400,
                requestedQueueSize = 300,
                exporter = SpanExporterBehavior()
            ),
            behavior
        )
    }

    @Test
    fun invalidFieldValuesFallbackToDefault() {
        val handler = FakeSdkErrorHandler()
        val behavior = BatchSpanProcessor(
            scheduleDelay = -1,
            exportTimeout = -1,
            maxQueueSize = 0,
            maxExportBatchSize = 0,
            exporter = SpanExporter()
        ).toBehavior(handler)
        assertEquals(
            BatchSpanProcessorBehavior(exporter = SpanExporterBehavior()),
            behavior
        )
        assertEquals(
            listOf("schedule_delay", "export_timeout", "max_queue_size", "max_export_batch_size")
                .map { "tracer_provider.processors.batch.$it" },
            handler.apiMisuses.map { it.api },
        )
    }

    @Test
    fun outOfRangeSizesFallbackToDefault() {
        val behavior = BatchSpanProcessor(
            maxQueueSize = Int.MAX_VALUE.toLong() + 1,
            maxExportBatchSize = Int.MAX_VALUE.toLong() + 1,
            exporter = SpanExporter()
        ).toBehavior()
        assertNull(behavior.maxQueueSize)
        assertNull(behavior.maxExportBatchSize)
    }

    @Test
    fun mapsExporter() {
        val behavior = BatchSpanProcessor(
            exporter = SpanExporter(
                console = ConsoleExporter(),
                otlpHttp = OtlpHttpExporter(
                    endpoint = "http://localhost:4317",
                    timeout = 10_000,
                    headersList = "key=value"
                )
            )
        ).toBehavior()
        assertEquals(
            SpanExporterBehavior(
                console = ConsoleExporterBehavior(),
                http = OtlpHttpSpanExporterBehavior(
                    endpoint = "http://localhost:4317",
                    timeout = 10_000,
                    headers = mapOf("key" to "value")
                )
            ),
            behavior.exporter,
        )
    }

    @Test
    fun exporterHeaderHasHigherPriorityThanHeaderList() {
        val behavior = BatchSpanProcessor(
            exporter = SpanExporter(
                otlpHttp = OtlpHttpExporter(
                    headersList = "key=value2",
                    headers = listOf(NameStringValuePair("key", "value"))
                )
            )
        ).toBehavior()
        assertEquals(mapOf("key" to "value"), behavior.exporter?.http?.headers)
    }

    @Test
    fun warnsWhenExplicitBatchSizeIsCapped() {
        for ((queue, requested, effective) in listOf(
            Triple(100L, 200L, 100),
            Triple(null, 4096L, 2048),
        )) {
            val handler = FakeSdkErrorHandler()
            val behavior = BatchSpanProcessor(
                maxQueueSize = queue,
                maxExportBatchSize = requested,
                exporter = SpanExporter(),
            ).toBehavior(handler)

            assertEquals(effective, behavior.maxExportBatchSize)
            val warning = handler.apiMisuses.single()
            assertEquals(SdkErrorSeverity.WARNING, warning.severity)
            assertEquals("tracer_provider.processors.batch.max_export_batch_size", warning.api)
            assertEquals(
                "Value $requested exceeds tracer_provider.processors.batch.max_queue_size ($effective); " +
                    "using $effective instead",
                warning.message,
            )
        }
    }

    @Test
    fun doesNotWarnForValidOrDefaultBatchSize() {
        for ((queue, requested, effective) in listOf(
            Triple(100L, null, 100),
            Triple(100L, 100L, 100),
            Triple(100L, 50L, 50),
            Triple(null, null, null),
        )) {
            val handler = FakeSdkErrorHandler()
            val behavior = BatchSpanProcessor(
                maxQueueSize = queue,
                maxExportBatchSize = requested,
                exporter = SpanExporter(),
            ).toBehavior(handler)

            assertEquals(effective, behavior.maxExportBatchSize)
            assertEquals(emptyList(), handler.errors)
        }
    }
}
