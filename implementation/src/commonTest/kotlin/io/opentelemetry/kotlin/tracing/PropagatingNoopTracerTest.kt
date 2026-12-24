package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.ContextKey
import io.opentelemetry.kotlin.context.createSingleSlotCurrentContextStorage
import io.opentelemetry.kotlin.context.installContextStorage
import io.opentelemetry.kotlin.context.uninstallContextStorage
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class PropagatingNoopTracerTest {

    private val storage = createSingleSlotCurrentContextStorage()

    @BeforeTest
    fun setUp() {
        installContextStorage(storage)
    }

    @AfterTest
    fun tearDown() {
        uninstallContextStorage(storage)
    }

    private val errorHandler = FakeSdkErrorHandler()
    private val tracer = PropagatingNoopTracer(errorHandler)
    private val contextWithSpan = SpanContext.storeInContext(Context.root(), FakeSpanContext.VALID)

    @Test
    fun `tracer is not enabled`() {
        assertFalse(tracer.enabled())
    }

    @Test
    fun `root span has invalid span context`() {
        val span = tracer.startSpan("span", parentContext = Context.root())
        assertFalse(span.spanContext.isValid)
        assertFalse(span.isRecording())
    }

    @Test
    fun `returns invalid non-recording span when no parent in context`() {
        val emptyContext = Context.root().set(ContextKey.create<String>("other"), "value")
        val span = tracer.startSpan("span", parentContext = emptyContext)
        assertFalse(span.spanContext.isValid)
        assertFalse(span.isRecording())
    }

    @Test
    fun `returns valid non-recording parent span directly`() {
        val parentSpan = Span.nonRecording(FakeSpanContext.VALID)
        val span = tracer.startSpan(
            "span",
            parentContext = Span.storeInContext(Context.root(), parentSpan),
        )
        assertSame(parentSpan, span)
    }

    @Test
    fun `creates new non-recording span when parent is recording`() {
        val parentSpan = FakeSpan(spanContext = FakeSpanContext.VALID)
        assertTrue(parentSpan.isRecording())
        val span = tracer.startSpan(
            "span",
            parentContext = Span.storeInContext(Context.root(), parentSpan),
        )
        assertNotSame(parentSpan, span)
        assertSameSpanContext(FakeSpanContext.VALID, span.spanContext)
        assertFalse(span.isRecording())
    }

    @Test
    fun `span carries explicit parent span context`() {
        val span = tracer.startSpan("span", parentContext = contextWithSpan)
        assertSameSpanContext(FakeSpanContext.VALID, span.spanContext)
        assertFalse(span.isRecording())
    }

    @Test
    fun `span carries implicit parent span context`() {
        val scope = contextWithSpan.attach()
        val span = try {
            tracer.startSpan("span")
        } finally {
            scope.detach()
        }
        assertSameSpanContext(FakeSpanContext.VALID, span.spanContext)
    }

    @Test
    fun `span creation action is not invoked`() {
        var invoked = false
        tracer.startSpan("span", parentContext = contextWithSpan) { invoked = true }
        assertFalse(invoked)
        assertTrue(errorHandler.errors.isEmpty())
    }

    private fun assertSameSpanContext(expected: SpanContext, observed: SpanContext) {
        assertEquals(expected.traceId, observed.traceId)
        assertEquals(expected.spanId, observed.spanId)
        assertEquals(expected.traceFlags.isSampled, observed.traceFlags.isSampled)
    }
}
