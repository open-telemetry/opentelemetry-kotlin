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
    fun `baggage on root returns empty baggage`() {
        assertSame(createBaggage(), Context.root().baggage)
    }

    @Test
    fun `storeBaggage then baggage round-trips entries`() {
        val baggage = createBaggage().put("user", "alice").put("region", "eu")
        val stored = Context.root().storeBaggage(baggage)

        val extracted = stored.baggage

        assertEquals("alice", extracted.getValue("user"))
        assertEquals("eu", extracted.getValue("region"))
    }

    @Test
    fun `clearBaggage on populated context yields empty baggage`() {
        val populated = Context.root().storeBaggage(createBaggage().put("user", "alice"))

        val cleared = populated.clearBaggage()

        assertSame(createBaggage(), cleared.baggage)
        assertNull(cleared.baggage.getValue("user"))
    }

    @Test
    fun `storing baggage does not mutate original context`() {
        val root = Context.root()
        val derived = root.storeBaggage(createBaggage().put("user", "alice"))

        assertNotSame(root, derived)
        assertSame(createBaggage(), root.baggage)
        assertEquals("alice", derived.baggage.getValue("user"))
    }

    @Test
    fun `clearBaggage does not mutate original context`() {
        val populated = Context.root().storeBaggage(createBaggage().put("user", "alice"))

        val cleared = populated.clearBaggage()

        assertNotSame(populated, cleared)
        assertEquals("alice", populated.baggage.getValue("user"))
    }

    @Test
    fun `clearBaggage on root context still yields empty baggage`() {
        assertTrue(Context.root().clearBaggage().baggage.asMap().isEmpty())
    }
}
