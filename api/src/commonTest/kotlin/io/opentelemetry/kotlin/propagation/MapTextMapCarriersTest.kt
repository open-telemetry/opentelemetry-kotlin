package io.opentelemetry.kotlin.propagation

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.tracing.SpanContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class MapTextMapCarriersTest {

    @Test
    fun getterSupportsHttpHeaderCasingAndAllKeys() {
        val getter = TextMapGetter.forStringMap
        val carrier = linkedMapOf("TraceParent" to "first", "traceparent" to "second", "Baggage" to "")

        assertEquals(carrier.keys, getter.keys(carrier))
        assertEquals("first", getter.get(carrier, "TRACEPARENT"))
        assertEquals(listOf("first", "second"), getter.getAll(carrier, "traceparent"))
        assertEquals(listOf(""), getter.getAll(carrier, "baggage"))
        assertNull(getter.get(carrier, "missing"))
        assertEquals(emptyList(), getter.getAll(carrier, "missing"))
    }

    @Test
    fun setterSupportsNarrowerCarrierTypesAndReplacesValues() {
        val setter: TextMapSetter<HashMap<String, String>> = TextMapSetter.forStringMap
        val carrier = hashMapOf("traceparent" to "old", "other" to "preserved")

        setter.set(carrier, "traceparent", "new")
        setter.set(carrier, "Baggage", "user=alice")

        assertEquals(mapOf("traceparent" to "new", "other" to "preserved", "Baggage" to "user=alice"), carrier)
    }

    @Test
    fun carriersAreSharedAndDoNotRetainCarrierState() {
        assertSame(TextMapGetter.forStringMap, TextMapGetter.forStringMap)
        assertSame(TextMapSetter.forStringMap, TextMapSetter.forStringMap)
        val getter = TextMapGetter.forStringMap
        assertEquals("first", getter.get(mapOf("key" to "first"), "key"))
        assertEquals("second", getter.get(mapOf("key" to "second"), "key"))
        assertNull(getter.get(emptyMap(), "key"))
    }

    @Test
    fun traceContextRoundTripsThroughMapCarriers() {
        val spanContext = SpanContext.create("0af7651916cd43dd8448eb211c80319c", "b7ad6b7169203331")
        val context = SpanContext.storeInContext(Context.root(), spanContext)
        val carrier = mutableMapOf<String, String>()
        val propagator = TextMapPropagator.w3cTraceContext

        propagator.inject(context, carrier, TextMapSetter.forStringMap)
        val headers = carrier.mapKeys { (key, _) -> key.uppercase() }
        val extracted = propagator.extract(Context.root(), headers, TextMapGetter.forStringMap)

        val extractedSpanContext = SpanContext.fromContext(extracted)
        assertEquals(spanContext.traceId, extractedSpanContext.traceId)
        assertEquals(spanContext.spanId, extractedSpanContext.spanId)
        assertEquals(spanContext.traceFlags, extractedSpanContext.traceFlags)
        assertTrue(extractedSpanContext.isRemote)
    }
}
