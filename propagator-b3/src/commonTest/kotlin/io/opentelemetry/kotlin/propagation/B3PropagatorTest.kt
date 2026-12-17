package io.opentelemetry.kotlin.propagation

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.tracing.SpanContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class B3PropagatorTest {

    private val singlePropagator = TextMapPropagator.b3(B3Format.SINGLE)
    private val multiPropagator = TextMapPropagator.b3(B3Format.MULTI)

    private val traceId = "0af7651916cd43dd8448eb211c80319c"
    private val spanId = "b7ad6b7169203331"
    private val otherTraceId = "4bf92f3577b34da6a3ce929d0e0e4736"
    private val otherSpanId = "00f067aa0ba902b7"

    @Test
    fun `b3 defaults to single format`() {
        assertSame(singlePropagator, TextMapPropagator.b3())
    }

    @Test
    fun `b3 returns a shared instance per format`() {
        assertSame(singlePropagator, TextMapPropagator.b3(B3Format.SINGLE))
        assertSame(multiPropagator, TextMapPropagator.b3(B3Format.MULTI))
    }

    @Test
    fun `single format fields returns only b3`() {
        assertEquals(listOf("b3"), singlePropagator.fields().toList())
    }

    @Test
    fun `multi format fields returns X-B3 headers`() {
        assertEquals(
            listOf("X-B3-TraceId", "X-B3-SpanId", "X-B3-Sampled", "X-B3-Flags"),
            multiPropagator.fields().toList()
        )
    }

    @Test
    fun `fields covers every header inject writes`() {
        val singleCarrier = mutableMapOf<String, String>()
        singlePropagator.inject(debugContext(), singleCarrier, FakeTextMapSetter)
        assertTrue(singlePropagator.fields().containsAll(singleCarrier.keys))

        val multiCarrier = mutableMapOf<String, String>()
        multiPropagator.inject(debugContext(), multiCarrier, FakeTextMapSetter)
        assertTrue(multiPropagator.fields().containsAll(multiCarrier.keys))
    }

    @Test
    fun `clearing multi fields removes a stale debug flag before reuse`() {
        val carrier = mutableMapOf<String, String>()
        multiPropagator.inject(debugContext(), carrier, FakeTextMapSetter)
        assertEquals("1", carrier["X-B3-Flags"])

        multiPropagator.fields().forEach(carrier::remove)
        multiPropagator.inject(
            SpanContext.storeInContext(Context.root(), SpanContext.create(traceId, spanId) { isSampled = true }),
            carrier,
            FakeTextMapSetter,
        )
        assertNull(carrier["X-B3-Flags"])
    }

    @Test
    fun `inject single does nothing when span is invalid`() {
        val carrier = mutableMapOf<String, String>()
        singlePropagator.inject(Context.root(), carrier, FakeTextMapSetter)
        assertTrue(carrier.isEmpty())
    }

    @Test
    fun `inject single writes correct sampled flag`() {
        assertEquals("$traceId-$spanId-1", injectSingle(sampled = true)["b3"])
        assertEquals("$traceId-$spanId-0", injectSingle(sampled = false)["b3"])
    }

    @Test
    fun `inject single writes d flag when debug context is set`() {
        val ctx = debugContext()
        val carrier = mutableMapOf<String, String>()
        singlePropagator.inject(ctx, carrier, FakeTextMapSetter)
        assertEquals("$traceId-$spanId-d", carrier["b3"])
    }

    @Test
    fun `inject multi does nothing when span is invalid`() {
        val carrier = mutableMapOf<String, String>()
        multiPropagator.inject(Context.root(), carrier, FakeTextMapSetter)
        assertTrue(carrier.isEmpty())
    }

    @Test
    fun `inject multi writes correct sampled header`() {
        val sampledCarrier = injectMulti(sampled = true)
        assertEquals(traceId, sampledCarrier["X-B3-TraceId"])
        assertEquals(spanId, sampledCarrier["X-B3-SpanId"])
        assertEquals("1", sampledCarrier["X-B3-Sampled"])
        assertNull(sampledCarrier["X-B3-Flags"])

        val unsampledCarrier = injectMulti(sampled = false)
        assertEquals("0", unsampledCarrier["X-B3-Sampled"])
        assertNull(unsampledCarrier["X-B3-Flags"])
    }

    @Test
    fun `inject multi writes X-B3-Flags 1 and sampled 1 when debug`() {
        val ctx = debugContext()
        val carrier = mutableMapOf<String, String>()
        multiPropagator.inject(ctx, carrier, FakeTextMapSetter)
        assertEquals("1", carrier["X-B3-Flags"])
        assertEquals("1", carrier["X-B3-Sampled"])
    }

    @Test
    fun `extract single returns original context when b3 header absent`() {
        val ctx = Context.root()
        assertSame(ctx, singlePropagator.extract(ctx, emptyMap(), FakeTextMapGetter))
    }

    @Test
    fun `extract single parses sampled flag`() {
        val sampled = singlePropagator.extract(Context.root(), mapOf("b3" to "$traceId-$spanId-1"), FakeTextMapGetter)
        assertEquals(traceId, SpanContext.fromContext(sampled).traceId)
        assertEquals(spanId, SpanContext.fromContext(sampled).spanId)
        assertTrue(SpanContext.fromContext(sampled).traceFlags.isSampled)

        val unsampled = singlePropagator.extract(Context.root(), mapOf("b3" to "$traceId-$spanId-0"), FakeTextMapGetter)
        assertFalse(SpanContext.fromContext(unsampled).traceFlags.isSampled)
    }

    @Test
    fun `extract single treats absent sampled part as not sampled`() {
        val ctx = singlePropagator.extract(Context.root(), mapOf("b3" to "$traceId-$spanId"), FakeTextMapGetter)
        assertFalse(SpanContext.fromContext(ctx).traceFlags.isSampled)
    }

    @Test
    fun `extract single sets debug context key and sampled when flag is d`() {
        val ctx = singlePropagator.extract(Context.root(), mapOf("b3" to "$traceId-$spanId-d"), FakeTextMapGetter)
        assertTrue(SpanContext.fromContext(ctx).traceFlags.isSampled)
        assertTrue(ctx.isB3Debug())
    }

    @Test
    fun `extract single pads 64-bit traceId to 128-bit`() {
        val shortTraceId = "a" + "0".repeat(15)
        val ctx = singlePropagator.extract(Context.root(), mapOf("b3" to "$shortTraceId-$spanId-1"), FakeTextMapGetter)
        assertEquals("0000000000000000$shortTraceId", SpanContext.fromContext(ctx).traceId)
    }

    @Test
    fun `extract single returns original context for single-part header`() {
        val ctx = Context.root()
        assertSame(ctx, singlePropagator.extract(ctx, mapOf("b3" to traceId), FakeTextMapGetter))
    }

    @Test
    fun `extract single returns original context for 5-part header`() {
        val ctx = Context.root()
        assertSame(ctx, singlePropagator.extract(ctx, mapOf("b3" to "$traceId-$spanId-1-$spanId-extra"), FakeTextMapGetter))
    }

    @Test
    fun `extract single returns original context for all-zero traceId`() {
        val ctx = Context.root()
        assertSame(ctx, singlePropagator.extract(ctx, mapOf("b3" to "${"0".repeat(32)}-$spanId-1"), FakeTextMapGetter))
    }

    @Test
    fun `extract single returns original context for all-zero spanId`() {
        val ctx = Context.root()
        assertSame(ctx, singlePropagator.extract(ctx, mapOf("b3" to "$traceId-${"0".repeat(16)}-1"), FakeTextMapGetter))
    }

    @Test
    fun `extract single ignores parent span id when 4 parts present`() {
        val ctx = singlePropagator.extract(Context.root(), mapOf("b3" to "$traceId-$spanId-1-$spanId"), FakeTextMapGetter)
        assertTrue(SpanContext.fromContext(ctx).isValid)
        assertEquals(spanId, SpanContext.fromContext(ctx).spanId)
    }

    @Test
    fun `extract multi returns original context when traceId absent`() {
        val ctx = Context.root()
        assertSame(ctx, multiPropagator.extract(ctx, mapOf("X-B3-SpanId" to spanId, "X-B3-Sampled" to "1"), FakeTextMapGetter))
    }

    @Test
    fun `extract multi returns original context when spanId absent`() {
        val ctx = Context.root()
        assertSame(ctx, multiPropagator.extract(ctx, mapOf("X-B3-TraceId" to traceId, "X-B3-Sampled" to "1"), FakeTextMapGetter))
    }

    @Test
    fun `extract multi parses sampled flag`() {
        val sampled = multiPropagator.extract(
            Context.root(),
            mapOf("X-B3-TraceId" to traceId, "X-B3-SpanId" to spanId, "X-B3-Sampled" to "1"),
            FakeTextMapGetter,
        )
        assertEquals(traceId, SpanContext.fromContext(sampled).traceId)
        assertEquals(spanId, SpanContext.fromContext(sampled).spanId)
        assertTrue(SpanContext.fromContext(sampled).traceFlags.isSampled)

        val unsampled = multiPropagator.extract(
            Context.root(),
            mapOf("X-B3-TraceId" to traceId, "X-B3-SpanId" to spanId, "X-B3-Sampled" to "0"),
            FakeTextMapGetter,
        )
        assertFalse(SpanContext.fromContext(unsampled).traceFlags.isSampled)
    }

    @Test
    fun `extract multi treats absent sampled as not sampled`() {
        val carrier = mapOf("X-B3-TraceId" to traceId, "X-B3-SpanId" to spanId)
        val ctx = multiPropagator.extract(Context.root(), carrier, FakeTextMapGetter)
        assertFalse(SpanContext.fromContext(ctx).traceFlags.isSampled)
    }

    @Test
    fun `extract multi sets debug key and sampled when X-B3-Flags is 1`() {
        val carrier = mapOf("X-B3-TraceId" to traceId, "X-B3-SpanId" to spanId, "X-B3-Flags" to "1")
        val ctx = multiPropagator.extract(Context.root(), carrier, FakeTextMapGetter)
        assertTrue(SpanContext.fromContext(ctx).traceFlags.isSampled)
        assertTrue(ctx.isB3Debug())
    }

    @Test
    fun `extract multi pads 64-bit traceId`() {
        val shortTraceId = "b" + "0".repeat(15)
        val carrier = mapOf("X-B3-TraceId" to shortTraceId, "X-B3-SpanId" to spanId, "X-B3-Sampled" to "1")
        val ctx = multiPropagator.extract(Context.root(), carrier, FakeTextMapGetter)
        assertEquals("0000000000000000$shortTraceId", SpanContext.fromContext(ctx).traceId)
    }

    @Test
    fun `extract multi returns original context for all-zero spanId`() {
        val ctx = Context.root()
        assertSame(
            ctx,
            multiPropagator.extract(
                ctx,
                mapOf("X-B3-TraceId" to traceId, "X-B3-SpanId" to "0".repeat(16), "X-B3-Sampled" to "1"),
                FakeTextMapGetter,
            )
        )
    }

    @Test
    fun `extract multi returns original context for invalid traceId`() {
        val ctx = Context.root()
        assertSame(
            ctx,
            multiPropagator.extract(
                ctx,
                mapOf("X-B3-TraceId" to "not-a-valid-trace-id", "X-B3-SpanId" to spanId),
                FakeTextMapGetter,
            )
        )
    }

    @Test
    fun `extract multi returns original context for invalid spanId`() {
        val ctx = Context.root()
        assertSame(
            ctx,
            multiPropagator.extract(
                ctx,
                mapOf("X-B3-TraceId" to traceId, "X-B3-SpanId" to "short"),
                FakeTextMapGetter,
            )
        )
    }

    @Test
    fun `single header takes precedence over multi when both present`() {
        val spanId2 = "a1b2c3d4e5f60001"
        val carrier = mapOf(
            "b3" to "$traceId-$spanId-1",
            "X-B3-TraceId" to traceId,
            "X-B3-SpanId" to spanId2,
            "X-B3-Sampled" to "1",
        )
        val ctx = singlePropagator.extract(Context.root(), carrier, FakeTextMapGetter)
        assertEquals(spanId, SpanContext.fromContext(ctx).spanId)
    }

    @Test
    fun `falls back to multi when single header absent`() {
        val carrier = mapOf("X-B3-TraceId" to traceId, "X-B3-SpanId" to spanId, "X-B3-Sampled" to "1")
        val ctx = singlePropagator.extract(Context.root(), carrier, FakeTextMapGetter)
        assertEquals(spanId, SpanContext.fromContext(ctx).spanId)
    }

    @Test
    fun `falls back to multi when single header is invalid`() {
        val spanId2 = "a1b2c3d4e5f60001"
        val carrier = mapOf(
            "b3" to "not-valid",
            "X-B3-TraceId" to traceId,
            "X-B3-SpanId" to spanId2,
            "X-B3-Sampled" to "1",
        )
        val ctx = singlePropagator.extract(Context.root(), carrier, FakeTextMapGetter)
        assertEquals(spanId2, SpanContext.fromContext(ctx).spanId)
    }

    @Test
    fun `single inject then extract round-trips sampled flag`() {
        val sampledCtx = singlePropagator.extract(Context.root(), injectSingle(sampled = true), FakeTextMapGetter)
        assertEquals(traceId, SpanContext.fromContext(sampledCtx).traceId)
        assertEquals(spanId, SpanContext.fromContext(sampledCtx).spanId)
        assertTrue(SpanContext.fromContext(sampledCtx).traceFlags.isSampled)

        val unsampledCtx = singlePropagator.extract(Context.root(), injectSingle(sampled = false), FakeTextMapGetter)
        assertFalse(SpanContext.fromContext(unsampledCtx).traceFlags.isSampled)
    }

    @Test
    fun `multi inject then extract round-trips sampled span`() {
        val carrier = injectMulti(sampled = true)
        val ctx = multiPropagator.extract(Context.root(), carrier, FakeTextMapGetter)
        val sc = SpanContext.fromContext(ctx)
        assertEquals(traceId, sc.traceId)
        assertEquals(spanId, sc.spanId)
        assertTrue(sc.traceFlags.isSampled)
    }

    @Test
    fun `debug flag survives single inject then extract`() {
        val inCtx = debugContext()
        val carrier = mutableMapOf<String, String>()
        singlePropagator.inject(inCtx, carrier, FakeTextMapSetter)
        val outCtx = singlePropagator.extract(Context.root(), carrier, FakeTextMapGetter)
        assertTrue(outCtx.isB3Debug())
        assertTrue(SpanContext.fromContext(outCtx).traceFlags.isSampled)
    }

    @Test
    fun `debug flag survives multi inject then extract`() {
        val inCtx = debugContext()
        val carrier = mutableMapOf<String, String>()
        multiPropagator.inject(inCtx, carrier, FakeTextMapSetter)
        val outCtx = multiPropagator.extract(Context.root(), carrier, FakeTextMapGetter)
        assertTrue(outCtx.isB3Debug())
        assertTrue(SpanContext.fromContext(outCtx).traceFlags.isSampled)
    }

    @Test
    fun `single extract of a non-debug request clears debug flag left in the context`() {
        val ctx = singlePropagator.extract(
            debugContext(),
            mapOf("b3" to "$otherTraceId-$otherSpanId-0"),
            FakeTextMapGetter
        )
        assertEquals(otherTraceId, SpanContext.fromContext(ctx).traceId)
        assertFalse(ctx.isB3Debug())

        val single = mutableMapOf<String, String>()
        singlePropagator.inject(ctx, single, FakeTextMapSetter)
        assertEquals("$otherTraceId-$otherSpanId-0", single["b3"])

        val multi = mutableMapOf<String, String>()
        multiPropagator.inject(ctx, multi, FakeTextMapSetter)
        assertEquals("0", multi["X-B3-Sampled"])
        assertNull(multi["X-B3-Flags"])
    }

    @Test
    fun `multi extract of a non-debug request clears debug flag left in the context`() {
        val ctx = multiPropagator.extract(
            debugContext(),
            mapOf(
                "X-B3-TraceId" to otherTraceId,
                "X-B3-SpanId" to otherSpanId,
                "X-B3-Sampled" to "0",
            ),
            FakeTextMapGetter
        )
        assertEquals(otherTraceId, SpanContext.fromContext(ctx).traceId)
        assertFalse(ctx.isB3Debug())

        val single = mutableMapOf<String, String>()
        singlePropagator.inject(ctx, single, FakeTextMapSetter)
        assertEquals("$otherTraceId-$otherSpanId-0", single["b3"])

        val multi = mutableMapOf<String, String>()
        multiPropagator.inject(ctx, multi, FakeTextMapSetter)
        assertEquals("0", multi["X-B3-Sampled"])
        assertNull(multi["X-B3-Flags"])
    }

    @Test
    fun `extract of a debug request after a non-debug request sets the debug flag again`() {
        val nonDebug = singlePropagator.extract(
            debugContext(),
            mapOf("b3" to "$otherTraceId-$otherSpanId-0"),
            FakeTextMapGetter
        )
        val ctx = singlePropagator.extract(nonDebug, mapOf("b3" to "$traceId-$spanId-d"), FakeTextMapGetter)
        assertTrue(ctx.isB3Debug())
    }

    private fun injectSingle(sampled: Boolean): MutableMap<String, String> {
        val spanContext = SpanContext.create(traceId, spanId) { isSampled = sampled }
        val ctx = SpanContext.storeInContext(Context.root(), spanContext)
        return mutableMapOf<String, String>().also { singlePropagator.inject(ctx, it, FakeTextMapSetter) }
    }

    private fun injectMulti(sampled: Boolean): MutableMap<String, String> {
        val spanContext = SpanContext.create(traceId, spanId) { isSampled = sampled }
        val ctx = SpanContext.storeInContext(Context.root(), spanContext)
        return mutableMapOf<String, String>().also { multiPropagator.inject(ctx, it, FakeTextMapSetter) }
    }

    private fun debugContext(): Context =
        singlePropagator.extract(Context.root(), mapOf("b3" to "$traceId-$spanId-d"), FakeTextMapGetter)

    private fun Context.isB3Debug(): Boolean {
        val carrier = mutableMapOf<String, String>()
        singlePropagator.inject(this, carrier, FakeTextMapSetter)
        return carrier["b3"]?.endsWith("-d") == true
    }
}
