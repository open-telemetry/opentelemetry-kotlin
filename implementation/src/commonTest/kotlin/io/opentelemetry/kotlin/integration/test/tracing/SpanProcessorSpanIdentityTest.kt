package io.opentelemetry.kotlin.integration.test.tracing

import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.integration.test.IntegrationTestHarness
import io.opentelemetry.kotlin.tracing.FakeSpanContext
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import io.opentelemetry.kotlin.tracing.toReadableSpan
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
    fun testSpanContextOverrideVisibleToChildSpan() = runTest {
        processor.startAction = { span, _ ->
            if (span.name == "parent") {
                span.spanContext = FakeSpanContext.VALID
            }
        }
        val parent = harness.tracer.startSpan("parent")
        val child = harness.tracer.startSpan("child", parentContext = Context.root().storeSpan(parent))

        assertEquals(FakeSpanContext.VALID, child.toReadableSpan().parent)
        child.end()
        parent.end()
    }

    @Test
    fun testSpanContextOverrideVisibleToCaller() = runTest {
        processor.startAction = { span, _ -> span.spanContext = FakeSpanContext.VALID }
        processor.endingAction = { span -> span.spanContext = FakeSpanContext.INVALID }
        val span = harness.tracer.startSpan("span")
        assertEquals(FakeSpanContext.VALID, span.spanContext)

        span.end()
        assertEquals(FakeSpanContext.INVALID, span.spanContext)
    }
}
