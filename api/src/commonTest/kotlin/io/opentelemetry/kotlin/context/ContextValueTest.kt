package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.baggage.createBaggage
import io.opentelemetry.kotlin.tracing.createInvalidSpanContext
import io.opentelemetry.kotlin.tracing.createNonRecordingSpan
import io.opentelemetry.kotlin.tracing.createSpanContext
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

    private val spanContext = createSpanContext("0af7651916cd43dd8448eb211c80319c", "b7ad6b7169203331") {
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
        val derived = root.set(ContextKey.create("key"), "value").storeBaggage(createBaggage())

        root.attach()
        derived.attach()
        assertEquals(listOf<Context>(root, derived), attached)
    }

    @Test
    fun testExtractSpanFromRootReturnsInvalid() {
        val span = Context.root().span
        assertEquals(createInvalidSpanContext(), span.spanContext)
        assertFalse(span.isRecording())
    }

    @Test
    fun testStoreSpanRoundTrip() {
        val span = createNonRecordingSpan(spanContext)
        val ctx = Context.root().storeSpan(span)
        assertSame(span, ctx.span)
    }

    @Test
    fun testStoreSpanReturnsNewContext() {
        val root = Context.root()
        val derived = root.storeSpan(createNonRecordingSpan(spanContext))
        assertNotSame(root, derived)
        assertEquals(createInvalidSpanContext(), root.span.spanContext)
    }

    @Test
    fun testStoreSpanContextRoundTrip() {
        val root = Context.root()
        val ctx = root.storeSpanContext(spanContext)

        assertNotSame(root, ctx)
        assertSame(spanContext, ctx.span.spanContext)
        assertTrue(ctx.span.spanContext.isRemote)
        assertFalse(root.span.spanContext.isValid)
    }

    @Test
    fun testStoreSpanContextInvalidStoresInvalidSpan() {
        val ctx = Context.root()
            .storeSpan(createNonRecordingSpan(spanContext))
            .storeSpanContext(createInvalidSpanContext())
        assertFalse(ctx.span.spanContext.isValid)
    }

    @Test
    fun testExtractBaggageFromRootReturnsEmpty() {
        assertTrue(Context.root().baggage.asMap().isEmpty())
    }

    @Test
    fun testStoreBaggageRoundTrip() {
        val baggage = createBaggage { put("key", "value") }
        val root = Context.root()
        val ctx = root.storeBaggage(baggage)

        assertNotSame(root, ctx)
        assertSame(baggage, ctx.baggage)
        assertTrue(root.baggage.asMap().isEmpty())
    }

    @Test
    fun testClearBaggage() {
        val baggage = createBaggage { put("key", "value") }
        val ctx = Context.root().storeBaggage(baggage).clearBaggage()
        assertTrue(ctx.baggage.asMap().isEmpty())
    }
}
