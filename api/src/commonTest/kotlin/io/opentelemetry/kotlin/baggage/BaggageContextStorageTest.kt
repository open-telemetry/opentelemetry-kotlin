package io.opentelemetry.kotlin.baggage

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.context.Context
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class BaggageContextStorageTest {

    @Test
    fun `fromContext on root returns empty baggage`() {
        assertSame(Baggage.empty, Baggage.fromContext(Context.root()))
    }

    @Test
    fun `storeInContext then fromContext round-trips entries`() {
        val baggage = Baggage.empty.put("user", "alice").put("region", "eu")
        val stored = Baggage.storeInContext(Context.root(), baggage)

        val extracted = Baggage.fromContext(stored)

        assertEquals("alice", extracted.getValue("user"))
        assertEquals("eu", extracted.getValue("region"))
    }

    @Test
    fun `storeInContext stores a delegating wrapper rather than its delegate`() {
        val delegate = Baggage.empty.put("user", "alice")
        val wrapper = DelegatingBaggage(delegate)

        val stored = Baggage.storeInContext(Context.root(), wrapper)

        assertSame(wrapper, Baggage.fromContext(stored))
    }

    @Test
    fun `clearFromContext on populated context yields empty baggage`() {
        val populated = Baggage.storeInContext(Context.root(), Baggage.empty.put("user", "alice"))

        val cleared = Baggage.clearFromContext(populated)

        assertSame(Baggage.empty, Baggage.fromContext(cleared))
        assertNull(Baggage.fromContext(cleared).getValue("user"))
    }

    @Test
    fun `storing baggage does not mutate original context`() {
        val root = Context.root()
        val derived = Baggage.storeInContext(root, Baggage.empty.put("user", "alice"))

        assertNotSame(root, derived)
        assertSame(Baggage.empty, Baggage.fromContext(root))
        assertEquals("alice", Baggage.fromContext(derived).getValue("user"))
    }

    @Test
    fun `clearFromContext does not mutate original context`() {
        val populated = Baggage.storeInContext(Context.root(), Baggage.empty.put("user", "alice"))

        val cleared = Baggage.clearFromContext(populated)

        assertNotSame(populated, cleared)
        assertEquals("alice", Baggage.fromContext(populated).getValue("user"))
    }

    @Test
    fun `clearFromContext on root context still yields empty baggage`() {
        assertTrue(Baggage.fromContext(Baggage.clearFromContext(Context.root())).asMap().isEmpty())
    }

    private class DelegatingBaggage(delegate: Baggage) : Baggage by delegate
}
