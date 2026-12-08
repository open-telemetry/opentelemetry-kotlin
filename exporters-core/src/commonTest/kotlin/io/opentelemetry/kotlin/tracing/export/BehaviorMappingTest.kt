package io.opentelemetry.kotlin.tracing.export

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.BatchSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SimpleSpanProcessorBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanProcessorBehavior
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

internal class BehaviorMappingTest {
    @Test
    fun testSimpleSpanProcessorReturnsBehavior() = runTest {
        val behavior = SpanProcessorBehavior(
            simple = SimpleSpanProcessorBehavior(exporter = SpanExporterBehavior(console = ConsoleExporterBehavior()))
        )
        val processor = SimpleSpanProcessor(
            exporter = StdoutSpanExporter(sdkErrorHandler = FakeSdkErrorHandler()),
            sdkErrorHandler = FakeSdkErrorHandler(),
            scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        )

        assertEquals(
            listOf(behavior),
            processor.toSpanProcessorBehaviors(),
        )
    }

    @Test
    fun testBatchSpanProcessorReturnsBehavior() {
        val behavior = SpanProcessorBehavior(
            batch = BatchSpanProcessorBehavior(
                exporter = SpanExporterBehavior(console = ConsoleExporterBehavior()),
                maxQueueSize = 10,
                scheduleDelay = 1000,
                exportTimeout = 5000,
                requestedQueueSize = 5,
            )
        )
        val processor = BatchSpanProcessorImpl(
            exporter = StdoutSpanExporter(sdkErrorHandler = FakeSdkErrorHandler()),
            maxQueueSize = 10,
            scheduleDelay = 1000.milliseconds,
            exportTimeout = 5000.milliseconds,
            maxExportBatchSize = 5,
            sdkErrorHandler = FakeSdkErrorHandler(),
        )

        assertEquals(
            listOf(behavior),
            processor.toSpanProcessorBehaviors(),
        )
    }

    @Test
    fun testCompositeSpanProcessorFlattensBehaviors() = runTest {
        val simpleBehavior = SpanProcessorBehavior(
            simple = SimpleSpanProcessorBehavior(exporter = SpanExporterBehavior(console = ConsoleExporterBehavior()))
        )
        val batchBehavior = SpanProcessorBehavior(
            batch = BatchSpanProcessorBehavior(
                exporter = SpanExporterBehavior(console = ConsoleExporterBehavior()),
                maxQueueSize = 10,
                scheduleDelay = 1000,
                exportTimeout = 5000,
                requestedQueueSize = 5,
            )
        )

        val simpleProcessor = SimpleSpanProcessor(
            exporter = StdoutSpanExporter(sdkErrorHandler = FakeSdkErrorHandler()),
            sdkErrorHandler = FakeSdkErrorHandler(),
            scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        )
        val batchProcessor = BatchSpanProcessorImpl(
            exporter = StdoutSpanExporter(sdkErrorHandler = FakeSdkErrorHandler()),
            maxQueueSize = 10,
            scheduleDelay = 1000.milliseconds,
            exportTimeout = 5000.milliseconds,
            maxExportBatchSize = 5,
            sdkErrorHandler = FakeSdkErrorHandler(),
        )

        val composite = CompositeSpanProcessor(
            processors = listOf(
                simpleProcessor,
                batchProcessor,
                CompositeSpanProcessor(processors = listOf(simpleProcessor), sdkErrorHandler = FakeSdkErrorHandler())
            ),
            sdkErrorHandler = FakeSdkErrorHandler(),
        )

        assertEquals(
            listOf(simpleBehavior, batchBehavior, simpleBehavior),
            composite.toSpanProcessorBehaviors(),
        )
    }

    @Test
    fun testUnsupportedProcessorReturnsEmptyList() {
        assertTrue(FakeSpanProcessor().toSpanProcessorBehaviors().isEmpty())
    }

    @Test
    fun testToSpanExporterBehaviorOrNull() {
        assertEquals(
            SpanExporterBehavior(console = ConsoleExporterBehavior()),
            StdoutSpanExporter(sdkErrorHandler = FakeSdkErrorHandler()).toSpanExporterBehaviorOrNull()
        )
        assertNull(FakeSpanExporter().toSpanExporterBehaviorOrNull())
    }
}
