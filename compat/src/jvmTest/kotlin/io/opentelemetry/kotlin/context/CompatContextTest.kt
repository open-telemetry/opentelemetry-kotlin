package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.assertions.assertSpanContextsMatch
import io.opentelemetry.kotlin.createCompatOpenTelemetry
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.tracing.Span
import org.junit.Test
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

internal class CompatContextTest {

    private val sdks = SdkTracker()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `test root`() {
        assertSame(Context.root(), Context.root())
    }

    @Test
    fun `test store span`() {
        val tracer = createCompatOpenTelemetry().also(sdks::track).tracerProvider.getTracer("tracer")
        val span = tracer.startSpan("span")
        val ctx = Span.storeInContext(Context.root(), span)
        val retrievedSpan = Span.fromContext(ctx)
        assertSpanContextsMatch(span.spanContext, retrievedSpan.spanContext)
    }

    @Test
    fun `test same named keys are not interchangeable`() {
        val key = ContextKey.create<String>("my_key")
        val sameName = ContextKey.create<String>("my_key")
        val ctx = Context.root().set(key, "my_value")

        assertEquals("my_value", ctx.get(key))
        assertNull(ctx.get(sameName))
    }

    @Test
    fun `test current`() {
        createCompatOpenTelemetry().also(sdks::track)
        val ctx = Context.root().set(ContextKey.create("key"), "value")
        val scope = ctx.attach()
        try {
            assertSame(ctx, Context.current())
        } finally {
            scope.detach()
        }
    }
}
