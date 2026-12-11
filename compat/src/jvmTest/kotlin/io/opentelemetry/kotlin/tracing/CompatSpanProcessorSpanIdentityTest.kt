package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.createCompatOpenTelemetry
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import org.junit.Test
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * Compat only wraps the opentelemetry-java span in the adapter returned to the caller after onStart has
 * run, so it cannot hand processors that exact instance. Instead,
 * [io.opentelemetry.kotlin.tracing.model.ReadWriteSpan.createdSpan] returns an adapter that is equal to
 * the caller's instance.
 */
@OptIn(ExperimentalApi::class)
internal class CompatSpanProcessorSpanIdentityTest {

    private val sdks = SdkTracker()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `processor obtains span equal to the returned span`() {
        val processor = FakeSpanProcessor()
        val api = createCompatOpenTelemetry {
            tracerProvider { export { processor } }
        }.also(sdks::track)

        val tracer = api.tracerProvider.getTracer("test")
        val parent = tracer.startSpan("parent")
        val span = tracer.startSpan("span", parentContext = Span.storeInContext(Context.root(), parent))
        span.end()

        val onStart = processor.startCalls.last().createdSpan
        val onEnding = processor.endingCalls.single().createdSpan
        assertEquals(span, onStart)
        assertEquals(span.hashCode(), onStart.hashCode())
        assertEquals(span, onEnding)
        assertNotEquals(parent, onStart)
        assertEquals(span.parent, onStart.parent)
        assertEquals(span.spanContext, onStart.spanContext)
        parent.end()
    }

    @Test
    fun `span context override is not reflected on the returned span`() {
        val processor = FakeSpanProcessor(startAction = { span, _ -> span.spanContext = FakeSpanContext.VALID })
        val api = createCompatOpenTelemetry {
            tracerProvider { export { processor } }
        }.also(sdks::track)

        val span = api.tracerProvider.getTracer("test").startSpan("span")
        assertNotEquals(FakeSpanContext.VALID, span.spanContext)
        assertNotEquals(FakeSpanContext.VALID, processor.startCalls.single().createdSpan.spanContext)
        span.end()
    }
}
