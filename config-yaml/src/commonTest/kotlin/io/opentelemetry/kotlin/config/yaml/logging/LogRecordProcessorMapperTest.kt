package io.opentelemetry.kotlin.config.yaml.logging

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.BatchLogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordProcessorBehavior
import io.opentelemetry.kotlin.behavior.logging.SimpleLogRecordProcessorBehavior
import io.opentelemetry.kotlin.config.schema.model.BatchLogRecordProcessor
import io.opentelemetry.kotlin.config.schema.model.ConsoleExporter
import io.opentelemetry.kotlin.config.schema.model.ExperimentalEventToSpanEventBridgeLogRecordProcessor
import io.opentelemetry.kotlin.config.schema.model.LogRecordExporter
import io.opentelemetry.kotlin.config.schema.model.LogRecordProcessor
import io.opentelemetry.kotlin.config.schema.model.SimpleLogRecordProcessor
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class LogRecordProcessorMapperTest {

    @Test
    fun emptyProcessorsLeaveBehaviorUnset() {
        assertEquals(LogRecordProcessorBehavior(), emptyList<LogRecordProcessor>().toBehavior())
    }

    @Test
    fun mapsSimpleLogRecordProcessor() {
        val processors = listOf(
            LogRecordProcessor(
                simple = SimpleLogRecordProcessor(exporter = LogRecordExporter(console = ConsoleExporter())),
            )
        )
        assertEquals(
            LogRecordProcessorBehavior(
                simple = SimpleLogRecordProcessorBehavior(
                    exporter = LogRecordExporterBehavior(
                        console = ConsoleExporterBehavior()
                    )
                )
            ),
            processors.toBehavior(),
        )
    }

    @Test
    fun mapsBatchLogRecordProcessor() {
        val processors = listOf(
            LogRecordProcessor(
                batch = BatchLogRecordProcessor(exporter = LogRecordExporter(console = ConsoleExporter()))
            )
        )
        assertEquals(
            LogRecordProcessorBehavior(
                batch = BatchLogRecordProcessorBehavior(
                    exporter = LogRecordExporterBehavior(
                        console = ConsoleExporterBehavior()
                    )
                )
            ),
            processors.toBehavior(),
        )
    }

    @Test
    fun leavesSimpleProcessorUnsetForABatchProcessor() {
        val processors = listOf(
            LogRecordProcessor(
                batch = BatchLogRecordProcessor(exporter = LogRecordExporter(console = ConsoleExporter())),
                simple = SimpleLogRecordProcessor(exporter = LogRecordExporter(console = ConsoleExporter()))
            ),
        )
        assertEquals(
            LogRecordProcessorBehavior(
                batch = BatchLogRecordProcessorBehavior(
                    exporter = LogRecordExporterBehavior(
                        console = ConsoleExporterBehavior()
                    )
                )
            ),
            processors.toBehavior()
        )
    }

    @Test
    fun reportsUnsupportedAndExtraProcessors() {
        val handler = FakeSdkErrorHandler()
        val first = SimpleLogRecordProcessor(exporter = LogRecordExporter(console = ConsoleExporter()))
        val processors = listOf(
            LogRecordProcessor(
                eventToSpanEventBridgeDevelopment = ExperimentalEventToSpanEventBridgeLogRecordProcessor(),
            ),
            LogRecordProcessor(simple = first),
            LogRecordProcessor(
                batch = BatchLogRecordProcessor(exporter = LogRecordExporter(console = ConsoleExporter())),
            ),
        )
        assertEquals(
            LogRecordProcessorBehavior(simple = first.toBehavior()),
            processors.toBehavior(handler),
        )
        assertEquals(2, handler.apiMisuses.size)
        assertTrue(handler.apiMisuses.all { it.api == "logger_provider.processors" })
        assertTrue(handler.apiMisuses[0].message.startsWith("event_to_span_event_bridge/development"))
        assertTrue(handler.apiMisuses[1].message.startsWith("More than one log record processor"))
    }
}
