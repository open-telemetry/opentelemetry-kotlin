package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.baggage.Baggage
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class ContextValueTest {

    private val spanContext = SpanContext.create("0af7651916cd43dd8448eb211c80319c", "b7ad6b7169203331") {
        isSampled = true
        isRemote = true
    }

    @Test
    fun testContextObtainRoot() {
        assertSame(Context.root(), Context.root())
    }

    @Test
    fun testContextCreateContextKey() {
        assertNotEquals(ContextKey.create<String>("my_key"), ContextKey.create("my_key"))
    }

    @Test
    fun testContextSameNamedKeysAreNotInterchangeable() {
        val key = ContextKey.create<String>("my_key")
        val sameName = ContextKey.create<String>("my_key")
        val ctx = Context.root().set(key, "my_value")
        assertEquals("my_value", ctx.get(key))
        assertNull(ctx.get(sameName))
    }

    @Test
    fun testContextGetAbsentValue() {
        val key = ContextKey.create<String>("my_key")
        assertNull(Context.root().get(key))
    }

    @Test
    fun testContextGetPresentValue() {
        val ctx = Context.root()
        val key = ContextKey.create<String>("my_key")
        val value = "my_value"
        val newCtx = ctx.set(key, value)
        assertNull(ctx.get(key))
        assertEquals(value, newCtx.get(key))
    }

    @Test
    fun testContextMultipleValues() {
        val key1 = ContextKey.create<String>("my_key1")
        val key2 = ContextKey.create<String>("my_key2")
        val key3 = ContextKey.create<Int>("my_key3")
        val value1 = "my_value1"
        val value2 = "my_value2"
        val value3 = 42
        val newCtx = Context.root().set(key1, value1).set(key2, value2).set(key3, value3)

        assertEquals(value1, newCtx.get(key1))
        assertEquals(value2, newCtx.get(key2))
        assertEquals(value3, newCtx.get(key3))
    }

    @Test
    fun testContextOverrideExistingKey() {
        val key = ContextKey.create<String>("my_key")
        val newCtx = Context.root().set(key, "my_value1").set(key, "my_value2")
        assertEquals("my_value2", newCtx.get(key))
    }

    @Test
    fun testContextKeyExplicitNull() {
        val key = ContextKey.create<String>("key")
        val newCtx = Context.root().set(key, "value").set(key, null)
        assertNull(newCtx.get(key))
    }

    @Test
    fun testAttachDetachIsNoOp() {
        val ctx = Context.root().set(ContextKey.create("key"), "value")
        assertTrue(ctx.attach().detach())
        assertTrue(Context.root().attach().detach())
    }

    @Test
    fun testAttachDispatchesToInjectedSource() {
        val attached = mutableListOf<Context>()
        val storage = object : CurrentContextStorage {
            override fun current(): Context = attached.lastOrNull() ?: Context.root()
            override fun attach(context: Context): Scope {
                attached += context
                return UnattachedScope
            }
        }
        val root = ContextValue({ storage })
        val derived = Baggage.storeInContext(root.set(ContextKey.create("key"), "value"), Baggage.empty)

        root.attach()
        derived.attach()
        assertEquals(listOf<Context>(root, derived), attached)
    }

    @Test
    fun testExtractSpanFromRootReturnsInvalid() {
        val span = Span.fromContext(Context.root())
        assertEquals(SpanContext.invalid, span.spanContext)
        assertFalse(span.isRecording())
    }

    @Test
    fun testStoreSpanRoundTrip() {
        val span = Span.nonRecording(spanContext)
        val ctx = Span.storeInContext(Context.root(), span)
        assertSame(span, Span.fromContext(ctx))
    }

    @Test
    fun testStoreSpanReturnsNewContext() {
        val root = Context.root()
        val derived = Span.storeInContext(root, Span.nonRecording(spanContext))
        assertNotSame(root, derived)
        assertEquals(SpanContext.invalid, SpanContext.fromContext(root))
    }

    @Test
    fun testStoreSpanContextRoundTrip() {
        val root = Context.root()
        val ctx = SpanContext.storeInContext(root, spanContext)

        assertNotSame(root, ctx)
        assertSame(spanContext, SpanContext.fromContext(ctx))
        assertTrue(SpanContext.fromContext(ctx).isRemote)
        assertFalse(SpanContext.fromContext(root).isValid)
    }

    @Test
    fun testStoreSpanContextInvalidStoresInvalidSpan() {
        val withSpan = Span.storeInContext(Context.root(), Span.nonRecording(spanContext))
        val ctx = SpanContext.storeInContext(withSpan, SpanContext.invalid)
        assertFalse(SpanContext.fromContext(ctx).isValid)
    }

    @Test
    fun testExtractBaggageFromRootReturnsEmpty() {
        assertTrue(Baggage.fromContext(Context.root()).asMap().isEmpty())
    }

    @Test
    fun testStoreBaggageRoundTrip() {
        val baggage = Baggage.create { put("key", "value") }
        val root = Context.root()
        val ctx = Baggage.storeInContext(root, baggage)

        assertNotSame(root, ctx)
        assertSame(baggage, Baggage.fromContext(ctx))
        assertTrue(Baggage.fromContext(root).asMap().isEmpty())
    }

    @Test
    fun testClearBaggage() {
        val baggage = Baggage.create { put("key", "value") }
        val ctx = Baggage.clearFromContext(Baggage.storeInContext(Context.root(), baggage))
        assertTrue(Baggage.fromContext(ctx).asMap().isEmpty())
    }
}
