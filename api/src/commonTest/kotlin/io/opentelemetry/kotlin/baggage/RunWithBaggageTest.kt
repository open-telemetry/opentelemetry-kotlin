/*
 * Copyright The OpenTelemetry Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package io.opentelemetry.kotlin.baggage

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.ContextKey
import io.opentelemetry.kotlin.context.CurrentContextStorage
import io.opentelemetry.kotlin.context.Scope
import io.opentelemetry.kotlin.context.installContextStorage
import io.opentelemetry.kotlin.context.uninstallContextStorage
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

@OptIn(ExperimentalApi::class)
internal class RunWithBaggageTest {

    private class SlotStorage : CurrentContextStorage {
        private var slot: Context? = null

        override fun current(): Context = slot ?: Context.root()

        override fun attach(context: Context): Scope {
            val previous = slot
            slot = context
            return object : Scope {
                override fun detach(): Boolean {
                    slot = previous
                    return true
                }
            }
        }
    }

    private val baggage = Baggage.create { put("user.tier", "gold") }
    private val storage = SlotStorage()

    @AfterTest
    fun tearDown() {
        uninstallContextStorage(storage)
    }

    private fun install() {
        installContextStorage(storage)
    }

    @Test
    fun testRunWithBaggageMakesBaggageCurrent() {
        install()

        val result = baggage.runWithBaggage {
            assertSame(baggage, Baggage.current())
            "done"
        }

        assertEquals("done", result)
        assertEquals("gold", baggage.getValue("user.tier"))
        assertSame(Baggage.empty, Baggage.current())
    }

    @Test
    fun testRunWithBaggageKeepsExistingContextValues() {
        install()

        val key = ContextKey.create<String>("key")
        val span = Span.nonRecording(
            SpanContext.create("0af7651916cd43dd8448eb211c80319c", "b7ad6b7169203331")
        )
        val scope = Span.storeInContext(Context.root().set(key, "value"), span).attach()
        try {
            baggage.runWithBaggage {
                assertEquals("value", Context.current().get(key))
                assertSame(span, Span.current())
                assertSame(baggage, Baggage.current())
            }
            assertEquals("value", Context.current().get(key))
            assertSame(span, Span.current())
        } finally {
            scope.detach()
        }
    }

    @Test
    fun testRunWithBaggageIsNested() {
        install()

        val inner = Baggage.create { put("tenant", "acme") }
        baggage.runWithBaggage {
            inner.runWithBaggage {
                assertSame(inner, Baggage.current())
                assertEquals("acme", Baggage.current().getValue("tenant"))
            }
            assertSame(baggage, Baggage.current())
            assertEquals("gold", Baggage.current().getValue("user.tier"))
        }
        assertSame(Baggage.empty, Baggage.current())
    }

    @Test
    fun testRunWithBaggageRestoresWhenBlockThrows() {
        install()

        assertFailsWith<IllegalStateException> {
            baggage.runWithBaggage { error("boom") }
        }
        assertSame(Context.root(), Context.current())
        assertSame(Baggage.empty, Baggage.current())
    }

    @Test
    fun testRunWithBaggageWithoutStorageStillRunsBlock() {
        var ran = false

        baggage.runWithBaggage { ran = true }

        assertEquals(true, ran)
        assertSame(Baggage.empty, Baggage.current())
    }
}
