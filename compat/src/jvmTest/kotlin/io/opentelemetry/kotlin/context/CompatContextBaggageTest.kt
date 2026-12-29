package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaBaggage
import io.opentelemetry.kotlin.baggage.Baggage
import io.opentelemetry.kotlin.baggage.FakeBaggage
import io.opentelemetry.kotlin.baggage.FakeBaggageEntry
import io.opentelemetry.kotlin.baggage.FakeBaggageEntryMetadata
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class CompatContextBaggageTest {

    @Test
    fun `fromContext on root returns empty baggage`() {
        assertTrue(Baggage.fromContext(Context.root()).asMap().isEmpty())
    }

    @Test
    fun `storeInContext then fromContext round-trips entries`() {
        val baggage = Baggage.create {
            put("user", "alice")
            put("region", "eu")
        }

        val extracted = Baggage.fromContext(Baggage.storeInContext(Context.root(), baggage))

        assertEquals("alice", extracted.getValue("user"))
        assertEquals("eu", extracted.getValue("region"))
    }

    @Test
    fun `clearFromContext on populated context yields empty baggage`() {
        val baggage = Baggage.create { put("user", "alice") }
        val cleared = Baggage.clearFromContext(Baggage.storeInContext(Context.root(), baggage))

        assertTrue(Baggage.fromContext(cleared).asMap().isEmpty())
        assertNull(Baggage.fromContext(cleared).getValue("user"))
    }

    @Test
    fun `kotlin storeInContext interops with otel-java fromContext`() {
        val baggage = Baggage.create { put("user", "alice") }
        val stored = Baggage.storeInContext(Context.root(), baggage)

        val javaBaggage = OtelJavaBaggage.fromContext(stored.toOtelJavaContext())

        assertEquals("alice", javaBaggage.getEntryValue("user"))
    }

    @Test
    fun `otel-java storeInContext interops with kotlin baggage`() {
        val javaBaggage = OtelJavaBaggage.builder().put("user", "alice").build()
        val javaCtx = javaBaggage.storeInContext(Context.root().toOtelJavaContext())

        val extracted = Baggage.fromContext(javaCtx.toOtelKotlinContext())

        assertEquals("alice", extracted.getValue("user"))
    }

    @Test
    fun `baggage preserves otel-java entries with non-token keys`() {
        val javaBaggage = OtelJavaBaggage.builder().put("bad key", "b").put("good", "g").build()
        val javaCtx = javaBaggage.storeInContext(Context.root().toOtelJavaContext())

        val extracted = Baggage.fromContext(javaCtx.toOtelKotlinContext())

        assertEquals("b", extracted.getValue("bad key"))
        assertEquals("g", extracted.getValue("good"))
    }

    @Test
    fun `modifying extracted baggage writes back all otel-java entries`() {
        val javaBaggage = OtelJavaBaggage.builder().put("bad key", "b").put("good", "g").build()
        val ctx = javaBaggage.storeInContext(Context.root().toOtelJavaContext()).toOtelKotlinContext()

        val updated = Baggage.storeInContext(ctx, Baggage.fromContext(ctx).put("user", "alice"))
        val written = OtelJavaBaggage.fromContext(updated.toOtelJavaContext())

        assertEquals(mapOf("bad key" to "b", "good" to "g", "user" to "alice"), written.asMap().mapValues { it.value.value })
    }

    @Test
    fun `storeInContext accepts a foreign baggage implementation`() {
        val baggage = FakeBaggage(
            mapOf(
                "user" to FakeBaggageEntry("alice"),
                "region" to FakeBaggageEntry("eu", FakeBaggageEntryMetadata("meta")),
            )
        )
        val extracted = Baggage.fromContext(Baggage.storeInContext(Context.root(), baggage))
        assertEquals("alice", extracted.getValue("user"))
        assertEquals("eu", extracted.getValue("region"))
        assertEquals("", extracted.asMap().getValue("user").metadata.value)
        assertEquals("meta", extracted.asMap().getValue("region").metadata.value)
    }

    @Test
    fun `storeInContext of a foreign baggage interops with otel-java fromContext`() {
        val baggage = FakeBaggage(mapOf("user" to FakeBaggageEntry("alice")))
        val stored = Baggage.storeInContext(Context.root(), baggage)
        val javaBaggage = OtelJavaBaggage.fromContext(stored.toOtelJavaContext())
        assertEquals("alice", javaBaggage.getEntryValue("user"))
    }

    @Test
    fun `storeInContext of an empty foreign baggage yields empty baggage`() {
        val stored = Baggage.storeInContext(Context.root(), FakeBaggage())
        assertTrue(Baggage.fromContext(stored).asMap().isEmpty())
    }
}
