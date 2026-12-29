package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.aliases.OtelJavaBaggage
import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaContextKey
import io.opentelemetry.kotlin.aliases.OtelJavaSpan
import io.opentelemetry.kotlin.aliases.OtelJavaSpanContext
import io.opentelemetry.kotlin.aliases.OtelJavaTraceFlags
import io.opentelemetry.kotlin.aliases.OtelJavaTraceState
import io.opentelemetry.kotlin.baggage.Baggage
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.model.OtelJavaSpanAdapter
import org.junit.Test
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal class OtelJavaContextAdapterTest {

    private val storage = createSingleSlotCurrentContextStorage()

    @BeforeTest
    fun setUp() {
        installContextStorage(storage)
    }

    @AfterTest
    fun tearDown() {
        uninstallContextStorage(storage)
    }

    private val kotlinSpan = Span.nonRecording(
        SpanContext.create("0af7651916cd43dd8448eb211c80319c", "b7ad6b7169203331"),
    )

    @Test
    fun `test context`() {
        val ctx = OtelJavaContextAdapter(Context.root())
        val key1 = OtelJavaContextKey.named<String>("foo")
        val key2 = OtelJavaContextKey.named<String>("foo")
        val key3 = OtelJavaContextKey.named<String>("bar")

        assertNull(ctx.get(key1))
        assertNull(ctx.get(key2))
        assertNull(ctx.get(key3))

        val newCtx = ctx.with(key1, "value1")
        assertNotSame(ctx, newCtx)
        assertEquals("value1", newCtx.get(key1))
        assertNull(newCtx.get(key2))
        assertNull(newCtx.get(key3))
    }

    @Test
    fun `with null value clears the existing value`() {
        val ctx = OtelJavaContextAdapter(Context.root())
        val key = OtelJavaContextKey.named<String>("foo")
        val withValue = ctx.with(key, "value1")
        val result = withValue.with(key, javaNull())

        assertNull(result.get(key))
        assertEquals("value1", withValue.get(key))
    }

    /**
     * Simulates a Java caller passing null, bypassing Kotlin's non-null view of the parameter.
     */
    @Suppress("UNCHECKED_CAST")
    private fun <R> javaNull(): R = null as R

    @Test
    fun `values round trip through a non-compat context`() {
        val ctx = OtelJavaContextAdapter(MapContext(emptyMap()))
        val key1 = OtelJavaContextKey.named<String>("foo")
        val key2 = OtelJavaContextKey.named<String>("foo")

        val newCtx = ctx.with(key1, "value1")
        assertEquals("value1", newCtx.get(key1))
        assertNull(newCtx.get(key2))
    }

    private class MapContext(
        private val values: Map<ContextKey<*>, Any?>
    ) : Context by Context.root() {
        override fun <T> set(key: ContextKey<T>, value: T?): Context = MapContext(values + (key to value))

        @Suppress("UNCHECKED_CAST")
        override fun <T> get(key: ContextKey<T>): T? = values[key] as T?
    }

    @Test
    fun `java reads span stored in kotlin context`() {
        val ctx = OtelJavaContextAdapter(Span.storeInContext(Context.root(), kotlinSpan))
        val javaSpan = OtelJavaSpan.fromContext(ctx)
        assertEquals(kotlinSpan.spanContext.traceId, javaSpan.spanContext.traceId)
        assertEquals(kotlinSpan.spanContext.spanId, javaSpan.spanContext.spanId)
    }

    @Test
    fun `java reads no span from empty kotlin context`() {
        val ctx = OtelJavaContextAdapter(Context.root())
        assertNull(OtelJavaSpan.fromContextOrNull(ctx))
        assertFalse(OtelJavaSpan.fromContext(ctx).spanContext.isValid)
    }

    @Test
    fun `kotlin reads span stored by java`() {
        val javaSpan = OtelJavaSpan.wrap(
            OtelJavaSpanContext.create(
                "0af7651916cd43dd8448eb211c80319c",
                "b7ad6b7169203331",
                OtelJavaTraceFlags.getSampled(),
                OtelJavaTraceState.getDefault(),
            )
        )
        val ctx = OtelJavaContextAdapter(Context.root()).with(javaSpan)
        val span = Span.fromContext(ctx.toOtelKotlinContext())
        assertEquals(javaSpan.spanContext.traceId, span.spanContext.traceId)
        assertEquals(javaSpan.spanContext.spanId, span.spanContext.spanId)
    }

    @Test
    fun `kotlin span round trips through java`() {
        val ctx = OtelJavaContextAdapter(Context.root()).with(OtelJavaSpanAdapter(kotlinSpan))
        assertSame(kotlinSpan, Span.fromContext(ctx.toOtelKotlinContext()))
    }

    @Test
    fun `java reads baggage stored in kotlin context`() {
        val baggage = Baggage.create { put("key", "value") }
        val ctx = OtelJavaContextAdapter(Baggage.storeInContext(Context.root(), baggage))
        assertEquals("value", OtelJavaBaggage.fromContext(ctx).getEntryValue("key"))
        assertTrue(OtelJavaBaggage.fromContext(OtelJavaContextAdapter(Context.root())).isEmpty)
    }

    @Test
    fun `kotlin reads baggage stored by java`() {
        val baggage = OtelJavaBaggage.builder().put("key", "value").build()
        val ctx = baggage.storeInContext(OtelJavaContextAdapter(Context.root()))
        assertEquals("value", Baggage.fromContext(ctx.toOtelKotlinContext()).getValue("key"))

        val cleared = ctx.with(OtelJavaBaggage.empty())
        assertTrue(Baggage.fromContext(cleared.toOtelKotlinContext()).asMap().isEmpty())
    }

    @Test
    fun `make current uses kotlin current context storage`() {
        val javaCurrent = OtelJavaContext.current()
        val previous = Context.current()
        val kotlinCtx = Span.storeInContext(Context.root(), kotlinSpan)

        OtelJavaContextAdapter(kotlinCtx).makeCurrent().use {
            assertSame(kotlinCtx, Context.current())
            assertSame(javaCurrent, OtelJavaContext.current())
        }
        assertSame(previous, Context.current())
    }

    @Test
    fun `wrapped runnable uses kotlin current context storage`() {
        val kotlinCtx = Span.storeInContext(Context.root(), kotlinSpan)
        var observed: Context? = null
        OtelJavaContextAdapter(kotlinCtx).wrap(Runnable { observed = Context.current() }).run()

        assertSame(kotlinCtx, observed)
        assertSame(Context.root(), Context.current())
    }
}
