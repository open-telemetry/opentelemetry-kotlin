package io.opentelemetry.kotlin.baggage

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.error.RecordingSdkErrorHandler
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

@OptIn(ExperimentalApi::class)
internal class BaggageEntrypointTest {

    private val errorHandler = RecordingSdkErrorHandler()

    @BeforeTest
    fun setUp() {
        errorHandler.install()
    }

    @AfterTest
    fun tearDown() {
        errorHandler.uninstall()
    }

    @Test
    fun `omitting the action returns the shared empty Baggage`() {
        assertSame(Baggage.empty, Baggage.create())
        assertEquals(emptyMap(), Baggage.create().asMap())
    }

    @Test
    fun `empty is the same instance on each access`() {
        assertSame(BaggageImpl.EMPTY, Baggage.empty)
        assertSame(Baggage.empty, Baggage.empty)
        assertEquals(emptyMap(), Baggage.empty.asMap())
    }

    @Test
    fun `empty action returns the shared empty Baggage`() {
        assertSame(BaggageImpl.EMPTY, Baggage.create { })
    }

    @Test
    fun `throwing action returns the shared empty Baggage`() {
        val exc = IllegalStateException("boom")
        val baggage = Baggage.create {
            put("user", "alice")
            throw exc
        }
        assertSame(BaggageImpl.EMPTY, baggage)
        errorHandler.assertSingleUserCodeError(exc)
    }

    @Test
    fun `valid action reports nothing`() {
        Baggage.create { put("user", "alice") }
        assertEquals(emptyList(), errorHandler.errors)
    }

    @Test
    fun `creates functional Baggage without an OpenTelemetry instance`() {
        val baggage = Baggage.create {
            put("user", "alice", "propagation=public")
            put("region", "eu")
            remove("region")
        }
        assertEquals("alice", baggage.getValue("user"))
        assertEquals("propagation=public", baggage.asMap()["user"]?.metadata?.value)
        assertNull(baggage.getValue("region"))
    }

    @Test
    fun `put adds entries`() {
        val baggage = Baggage.create {
            put("user", "alice")
            put("region", "eu")
        }
        assertEquals("alice", baggage.getValue("user"))
        assertEquals("eu", baggage.getValue("region"))
        assertEquals(2, baggage.asMap().size)
    }

    @Test
    fun `put without metadata uses empty metadata`() {
        val baggage = Baggage.create {
            put("foo", "bar")
        }
        assertEquals("", baggage.asMap()["foo"]?.metadata?.value)
    }

    @Test
    fun `put replaces existing entry`() {
        val baggage = Baggage.create {
            put("k", "old")
            put("k", "new")
        }
        assertEquals("new", baggage.getValue("k"))
        assertEquals(1, baggage.asMap().size)
    }

    @Test
    fun `remove of absent key is a no-op`() {
        val baggage = Baggage.create {
            put("k", "v")
            remove("missing")
        }
        assertEquals("v", baggage.getValue("k"))
    }

    @Test
    fun `put accepts any string for key and value`() {
        val baggage = Baggage.create {
            put("ok", "v")
            put("bad key", "line1\nline2")
            put("", "v")
            put("crlf", "bad\rvalue")
            put("nul", "bad\u0000value")
        }
        assertEquals(5, baggage.asMap().size)
        assertEquals("v", baggage.getValue("ok"))
        assertEquals("line1\nline2", baggage.getValue("bad key"))
        assertEquals("v", baggage.getValue(""))
        assertEquals("bad\rvalue", baggage.getValue("crlf"))
        assertEquals("bad\u0000value", baggage.getValue("nul"))
    }

    @Test
    fun `put silently drops new entry beyond MAX_ENTRIES`() {
        val baggage = Baggage.create {
            repeat(BaggageImpl.MAX_ENTRIES) { idx -> put("k$idx", "v") }
            put("kExtra", "v")
        }
        assertEquals(BaggageImpl.MAX_ENTRIES, baggage.asMap().size)
        assertNull(baggage.getValue("kExtra"))
    }

    @Test
    fun `put replaces existing key when at MAX_ENTRIES cap`() {
        val baggage = Baggage.create {
            repeat(BaggageImpl.MAX_ENTRIES) { idx -> put("k$idx", "v") }
            put("k0", "new")
        }
        assertEquals(BaggageImpl.MAX_ENTRIES, baggage.asMap().size)
        assertEquals("new", baggage.getValue("k0"))
    }
}
