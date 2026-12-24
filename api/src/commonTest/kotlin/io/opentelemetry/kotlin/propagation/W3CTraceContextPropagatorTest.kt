package io.opentelemetry.kotlin.propagation

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.propagation.utils.W3CTraceStateCodec
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.TraceState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Asserts behaviour against the W3C Trace Context spec:
 * https://www.w3.org/TR/trace-context-2/
 */
@OptIn(ExperimentalApi::class)
internal class W3CTraceContextPropagatorTest {

    private val emptyTraceState = SpanContext.invalid.traceState

    private val propagator = TextMapPropagator.w3cTraceContext

    private val traceId = "0af7651916cd43dd8448eb211c80319c"
    private val spanId = "b7ad6b7169203331"

    @Test
    fun `fields returns traceparent and tracestate in order`() {
        assertEquals(listOf("traceparent", "tracestate"), propagator.fields().toList())
    }

    @Test
    fun `inject does nothing on root context with no span`() {
        val carrier = mutableMapOf<String, String>()
        propagator.inject(Context.root(), carrier, MapTextMapSetter)
        assertTrue(carrier.isEmpty())
    }

    @Test
    fun `inject does nothing when current span is invalid`() {
        val carrier = mutableMapOf<String, String>()
        val context = SpanContext.storeInContext(Context.root(), SpanContext.invalid)
        propagator.inject(context, carrier, MapTextMapSetter)
        assertTrue(carrier.isEmpty())
    }

    @Test
    fun `inject writes canonical traceparent for a valid sampled span`() {
        val context = contextWithSpan(
            spanContext(
                isSampled = true,
                isRandom = false,
            ),
        )
        val carrier = injectInto(context)
        assertEquals("00-$traceId-$spanId-01", carrier["traceparent"])
    }

    @Test
    fun `inject writes flags 00 when not sampled`() {
        val context = contextWithSpan(
            spanContext(
                isSampled = false,
            ),
        )
        val carrier = injectInto(context)
        assertEquals("00-$traceId-$spanId-00", carrier["traceparent"])
    }

    @Test
    fun `inject writes flags 03 when sampled and random bits set`() {
        val context = contextWithSpan(
            spanContext(
                isSampled = true,
                isRandom = true,
            ),
        )
        val carrier = injectInto(context)
        assertEquals("00-$traceId-$spanId-03", carrier["traceparent"])
    }

    @Test
    fun `inject does not write tracestate when state is empty`() {
        val context = contextWithSpan(spanContext())
        val carrier = injectInto(context)
        assertNull(carrier["tracestate"])
    }

    @Test
    fun `inject writes tracestate when state has entries`() {
        val state = emptyTraceState.put("foo", "bar")
        val context = contextWithSpan(spanContext(traceState = state))
        val carrier = injectInto(context)
        assertEquals("foo=bar", carrier["tracestate"])
    }

    @Test
    fun `inject does not write tracestate when traceparent cannot be encoded`() {
        val delegate = spanContext(traceState = emptyTraceState.put("foo", "bar"))
        val spanContext = object : SpanContext by delegate {
            override val traceId: String = "invalid"
            override val isValid: Boolean = true
        }

        val carrier = injectInto(contextWithSpan(spanContext))

        assertNull(carrier["traceparent"])
        assertNull(carrier["tracestate"])
    }

    @Test
    fun `inject preserves multiple tracestate entries in insertion order`() {
        val state = emptyTraceState
            .put("foo", "1")
            .put("bar", "2")
            .put("baz", "3")
        val context = contextWithSpan(spanContext(traceState = state))
        val carrier = injectInto(context)
        // Per W3C spec: new keys SHOULD be added to the beginning of the list
        // So the order should be baz=3,bar=2,foo=1 (most recent first)
        assertEquals("baz=3,bar=2,foo=1", carrier["tracestate"])
    }

    @Test
    fun `extract returns original context when traceparent header is absent`() {
        val root = Context.root()
        val result = propagator.extract(root, emptyMap(), MapTextMapGetter)
        assertSame(root, result)
    }

    @Test
    fun `extract returns original context when traceparent has wrong field count`() {
        val root = Context.root()
        val carrier = mapOf("traceparent" to "00-$traceId-$spanId")
        val result = propagator.extract(root, carrier, MapTextMapGetter)
        assertSame(root, result)
    }

    @Test
    fun `extract returns original context when traceparent contains uppercase hex`() {
        val root = Context.root()
        val carrier = mapOf("traceparent" to "00-${traceId.uppercase()}-$spanId-01")
        val result = propagator.extract(root, carrier, MapTextMapGetter)
        assertSame(root, result)
    }

    @Test
    fun `extract returns original context when traceparent uses forbidden version ff`() {
        val root = Context.root()
        val carrier = mapOf("traceparent" to "ff-$traceId-$spanId-01")
        val result = propagator.extract(root, carrier, MapTextMapGetter)
        assertSame(root, result)
    }

    @Test
    fun `extract returns original context when traceparent has all-zero traceId`() {
        val root = Context.root()
        val carrier = mapOf("traceparent" to "00-00000000000000000000000000000000-$spanId-01")
        val result = propagator.extract(root, carrier, MapTextMapGetter)
        assertSame(root, result)
    }

    @Test
    fun `extract returns original context when traceparent has all-zero spanId`() {
        val root = Context.root()
        val carrier = mapOf("traceparent" to "00-$traceId-0000000000000000-01")
        val result = propagator.extract(root, carrier, MapTextMapGetter)
        assertSame(root, result)
    }

    @Test
    fun `extract ignores tracestate when traceparent is invalid`() {
        val root = Context.root()
        val carrier = mapOf(
            "traceparent" to "ff-$traceId-$spanId-01",
            "tracestate" to "foo=bar",
        )
        val result = propagator.extract(root, carrier, MapTextMapGetter)
        assertSame(root, result)
    }

    @Test
    fun `extract produces a SpanContext with isRemote=true`() {
        val carrier = mapOf("traceparent" to "00-$traceId-$spanId-01")
        val result = propagator.extract(Context.root(), carrier, MapTextMapGetter)
        val sc = SpanContext.fromContext(result)
        assertTrue(sc.isRemote)
    }

    @Test
    fun `extract continues a higher-version trace with uppercase unknown fields`() {
        val carrier = mapOf("traceparent" to "01-$traceId-$spanId-01-SomeFutureField")
        val sc = SpanContext.fromContext(propagator.extract(Context.root(), carrier, MapTextMapGetter))
        assertEquals(traceId, sc.traceId)
        assertEquals(spanId, sc.spanId)
        assertTrue(sc.traceFlags.isSampled)
    }

    @Test
    fun `extract reads sampled flag from traceparent flags byte`() {
        val sampledCarrier = mapOf("traceparent" to "00-$traceId-$spanId-01")
        val unsampledCarrier = mapOf("traceparent" to "00-$traceId-$spanId-00")

        val sampled = Span.fromContext(propagator.extract(Context.root(), sampledCarrier, MapTextMapGetter))
            .spanContext
        val unsampled = Span.fromContext(propagator.extract(Context.root(), unsampledCarrier, MapTextMapGetter))
            .spanContext

        assertTrue(sampled.traceFlags.isSampled)
        assertFalse(unsampled.traceFlags.isSampled)
    }

    @Test
    fun `extract attaches an empty TraceState when tracestate header is absent`() {
        val carrier = mapOf("traceparent" to "00-$traceId-$spanId-01")
        val result = propagator.extract(Context.root(), carrier, MapTextMapGetter)
        val sc = SpanContext.fromContext(result)
        assertTrue(sc.traceState.asMap().isEmpty())
    }

    @Test
    fun `extract attaches parsed TraceState when tracestate header is present`() {
        val carrier = mapOf(
            "traceparent" to "00-$traceId-$spanId-01",
            "tracestate" to "foo=bar,baz=qux",
        )
        val result = propagator.extract(Context.root(), carrier, MapTextMapGetter)
        val sc = SpanContext.fromContext(result)
        assertEquals(mapOf("foo" to "bar", "baz" to "qux"), sc.traceState.asMap())
    }

    @Test
    fun `extract drops malformed tracestate members but keeps valid ones`() {
        val carrier = mapOf(
            "traceparent" to "00-$traceId-$spanId-01",
            "tracestate" to "foo=bar,bogus,baz=qux",
        )
        val result = propagator.extract(Context.root(), carrier, MapTextMapGetter)
        val sc = SpanContext.fromContext(result)
        assertEquals(mapOf("foo" to "bar", "baz" to "qux"), sc.traceState.asMap())
    }

    @Test
    fun `extract combines multiple tracestate headers in order`() {
        val state = extractTraceState("foo=1", "bar=2,baz=3")
        assertEquals(listOf("foo" to "1", "bar" to "2", "baz" to "3"), state.toList())
    }

    @Test
    fun `extract keeps the first value of a key repeated across tracestate headers`() {
        val state = extractTraceState("foo=1", "bar=2", "foo=3")
        assertEquals(listOf("foo" to "1", "bar" to "2"), state.toList())
    }

    @Test
    fun `extract ignores empty tracestate headers among multiple headers`() {
        val state = extractTraceState("", "foo=1", " ", "bar=2")
        assertEquals(listOf("foo" to "1", "bar" to "2"), state.toList())
    }

    @Test
    fun `extract applies the 32 member limit across multiple tracestate headers`() {
        val first = (0 until 20).joinToString(",") { "a$it=1" }
        val second = (0 until 20).joinToString(",") { "b$it=1" }
        val state = extractTraceState(first, second)
        assertEquals(32, state.size)
        assertEquals("1", state["b11"])
        assertNull(state["b12"])
    }

    @Test
    fun `extract attaches an empty TraceState when getAll returns no tracestate headers`() {
        val state = extractTraceState()
        assertTrue(state.isEmpty())
    }

    @Test
    fun `extract attaches a non-recording span on the returned context`() {
        val carrier = mapOf("traceparent" to "00-$traceId-$spanId-01")
        val result = propagator.extract(Context.root(), carrier, MapTextMapGetter)
        val span = Span.fromContext(result)
        assertFalse(span.isRecording())
        assertEquals(traceId, span.spanContext.traceId)
        assertEquals(spanId, span.spanContext.spanId)
    }

    @Test
    fun `extract still succeeds when tracestate exceeds the combined header limit`() {
        val large = (0 until 4).joinToString(",") { "k$it=" + "x".repeat(126) }
        val carrier = mapOf(
            "traceparent" to "00-$traceId-$spanId-01",
            "tracestate" to "keep=ok,$large",
        )
        val result = propagator.extract(Context.root(), carrier, MapTextMapGetter)
        val sc = SpanContext.fromContext(result)

        assertTrue(sc.isValid)
        assertTrue(sc.isRemote)
        assertEquals(traceId, sc.traceId)
        assertEquals("ok", sc.traceState.get("keep"))
        assertEquals(null, sc.traceState.get("k3"))
        assertTrue(W3CTraceStateCodec.encode(sc.traceState.asMap()).length <= 512)
    }

    @Test
    fun `inject and extract round-trip preserves traceId spanId flags and tracestate`() {
        val state = emptyTraceState.put("vendor", "value")
        val original = spanContext(
            isSampled = true,
            isRandom = false,
            traceState = state,
        )
        val carrier = injectInto(contextWithSpan(original))
        val extracted = propagator.extract(Context.root(), carrier, MapTextMapGetter)
        val sc = SpanContext.fromContext(extracted)

        assertEquals(original.traceId, sc.traceId)
        assertEquals(original.spanId, sc.spanId)
        assertEquals(original.traceFlags.isSampled, sc.traceFlags.isSampled)
        assertEquals(original.traceState.asMap(), sc.traceState.asMap())
        assertTrue(sc.isRemote)
    }

    @Test
    fun `extract then inject preserves Level 2 tracestate keys in order`() {
        val carrier = mapOf(
            "traceparent" to "00-$traceId-$spanId-01",
            "tracestate" to "1vendor=one,a@b@c=two,tenant@0vendor=three",
        )
        val extracted = propagator.extract(Context.root(), carrier, MapTextMapGetter)

        assertEquals(
            listOf("1vendor" to "one", "a@b@c" to "two", "tenant@0vendor" to "three"),
            SpanContext.fromContext(extracted).traceState.asMap().toList(),
        )
        assertEquals(carrier, injectInto(extracted))
    }

    private fun spanContext(
        isSampled: Boolean = true,
        isRandom: Boolean = false,
        traceState: TraceState = emptyTraceState,
    ): SpanContext = SpanContext.create(traceId, spanId) {
        this.isSampled = isSampled
        this.isRandom = isRandom
        traceState {
            traceState.asMap().forEach { (key, value) -> put(key, value) }
        }
    }

    private fun contextWithSpan(spanContext: SpanContext): Context =
        SpanContext.storeInContext(Context.root(), spanContext)

    private fun injectInto(context: Context): MutableMap<String, String> {
        val carrier = mutableMapOf<String, String>()
        propagator.inject(context, carrier, MapTextMapSetter)
        return carrier
    }

    private fun extractTraceState(vararg tracestate: String): Map<String, String> {
        val carrier = mapOf(
            "traceparent" to listOf("00-$traceId-$spanId-01"),
            "tracestate" to tracestate.toList(),
        )
        val result = propagator.extract(Context.root(), carrier, MultiValueMapTextMapGetter)
        return SpanContext.fromContext(result).traceState.asMap()
    }

    private object MapTextMapGetter : TextMapGetter<Map<String, String>> {
        override fun keys(carrier: Map<String, String>): Collection<String> = carrier.keys
        override fun get(carrier: Map<String, String>, key: String): String? = carrier[key]
        override fun getAll(carrier: Map<String, String>, key: String): List<String> =
            carrier[key]?.let { listOf(it) } ?: emptyList()
    }

    private object MapTextMapSetter : TextMapSetter<MutableMap<String, String>> {
        override fun set(carrier: MutableMap<String, String>, key: String, value: String) {
            carrier[key] = value
        }
    }
}
