package io.opentelemetry.kotlin.integration.test.tracing

import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.integration.test.IntegrationTestHarness
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/**
 * Processors must be able to obtain the same [io.opentelemetry.kotlin.tracing.Span] instance that
 * the span creation API returned.
 *
 * https://opentelemetry.io/docs/specs/otel/trace/sdk/#additional-span-interfaces
 */
internal class SpanProcessorSpanIdentityTest {

    private lateinit var harness: IntegrationTestHarness
    private lateinit var processor: FakeSpanProcessor

    @BeforeTest
    fun setUp() = runTest {
        harness = IntegrationTestHarness(testScheduler)
        processor = FakeSpanProcessor()
        harness.config.spanProcessors.add(processor)
    }

    @AfterTest
    fun tearDown() = harness.shutdown()

    @Test
    fun testProcessorObtainsReturnedSpan() = runTest {
        val span = harness.tracer.startSpan("span")
        span.end()

        val onStart = processor.startCalls.single()
        val onEnding = processor.endingCalls.single()
        assertSame(span, onStart.createdSpan)
        assertSame(span, onEnding.createdSpan)
    }

    @Test
    fun testProcessorReceivesSameViewInEachCallback() = runTest {
        harness.tracer.startSpan("span").end()
        assertSame(processor.startCalls.single(), processor.endingCalls.single())
    }

    @Test
    fun testProcessorObtainsReturnedSpanWhenOnStartSkipped() = runTest {
        processor.startRequired = false
        val span = harness.tracer.startSpan("span")
        span.end()

        assertEquals(0, processor.startCalls.size)
        assertSame(span, processor.endingCalls.single().createdSpan)
    }

    @Test
    fun testChildParentContextMatchesExportedParent() = runTest {
        val parent = harness.tracer.startSpan("parent")
        val parentSpanContext = parent.spanContext
        val child = harness.tracer.startSpan("child", parentContext = Span.storeInContext(Context.root(), parent))

        child.end()
        parent.end()

        val exportedParent = processor.endCalls.single { it.name == "parent" }
        val exportedChild = processor.endCalls.single { it.name == "child" }
        assertSame(parentSpanContext, parent.spanContext)
        assertSame(parentSpanContext, exportedParent.spanContext)
        assertEquals(exportedParent.spanContext, exportedChild.parent)
    }
}
