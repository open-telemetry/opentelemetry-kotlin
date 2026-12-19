package io.opentelemetry.kotlin.config.yaml.logging

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.BatchLogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.OtlpHttpLogsExporterBehavior
import io.opentelemetry.kotlin.config.schema.model.BatchLogRecordProcessor
import io.opentelemetry.kotlin.config.schema.model.ConsoleExporter
import io.opentelemetry.kotlin.config.schema.model.LogRecordExporter
import io.opentelemetry.kotlin.config.schema.model.OtlpHttpExporter
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import kotlin.test.Test
import kotlin.test.assertEquals

internal class BatchLogRecordProcessorMapperTest {
    @Test
    fun everyFieldStartsWithDefaultValue() {
        val behavior = BatchLogRecordProcessor(exporter = LogRecordExporter()).toBehavior()
        assertEquals(
            BatchLogRecordProcessorBehavior(exporter = LogRecordExporterBehavior()),
            behavior
        )
    }

    @Test
    fun mapsFields() {
        val behavior = BatchLogRecordProcessor(
            scheduleDelay = 100,
            exportTimeout = 200,
            maxQueueSize = 400,
            maxExportBatchSize = 300,
            exporter = LogRecordExporter(
                console = ConsoleExporter(),
                otlpHttp = OtlpHttpExporter(
                    endpoint = "http://localhost:4318/logs"
                )
            )
        ).toBehavior()
        assertEquals(
            BatchLogRecordProcessorBehavior(
                scheduleDelay = 100,
                exportTimeout = 200,
                maxQueueSize = 400,
                requestedQueueSize = 300,
                exporter = LogRecordExporterBehavior(
                    console = ConsoleExporterBehavior(),
                    http = OtlpHttpLogsExporterBehavior(
                        endpoint = "http://localhost:4318/logs"
                    )
                )
            ),
            behavior
        )
    }

    @Test
    fun invalidFieldValuesFallbackToDefault() {
        val handler = FakeSdkErrorHandler()
        val behavior = BatchLogRecordProcessor(
            scheduleDelay = -1,
            exportTimeout = -1,
            maxQueueSize = 0,
            maxExportBatchSize = 0,
            exporter = LogRecordExporter()
        ).toBehavior(handler)
        assertEquals(
            BatchLogRecordProcessorBehavior(exporter = LogRecordExporterBehavior()),
            behavior
        )
        assertEquals(
            listOf("schedule_delay", "export_timeout", "max_queue_size", "max_export_batch_size")
                .map { "logger_provider.processors.batch.$it" },
            handler.apiMisuses.map { it.api },
        )
    }

    @Test
    fun warnsWhenExplicitBatchSizeIsCapped() {
        for ((queue, requested, effective) in listOf(
            Triple(100L, 200L, 100),
            Triple(null, 4096L, 2048),
        )) {
            val handler = FakeSdkErrorHandler()
            val behavior = BatchLogRecordProcessor(
                maxQueueSize = queue,
                maxExportBatchSize = requested,
                exporter = LogRecordExporter(),
            ).toBehavior(handler)

            assertEquals(effective, behavior.maxExportBatchSize)
            val warning = handler.apiMisuses.single()
            assertEquals(SdkErrorSeverity.WARNING, warning.severity)
            assertEquals("logger_provider.processors.batch.max_export_batch_size", warning.api)
            assertEquals(
                "Value $requested exceeds logger_provider.processors.batch.max_queue_size ($effective); " +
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
            val behavior = BatchLogRecordProcessor(
                maxQueueSize = queue,
                maxExportBatchSize = requested,
                exporter = LogRecordExporter(),
            ).toBehavior(handler)

            assertEquals(effective, behavior.maxExportBatchSize)
            assertEquals(emptyList(), handler.errors)
        }
    }
}
