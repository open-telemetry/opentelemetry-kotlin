/*
 * Copyright The OpenTelemetry Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.ContextKey
import io.opentelemetry.kotlin.context.CurrentContextStorage
import io.opentelemetry.kotlin.context.Scope
import io.opentelemetry.kotlin.context.installContextStorage
import io.opentelemetry.kotlin.context.uninstallContextStorage
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame

@OptIn(ExperimentalApi::class)
internal class RunWithSpanTest {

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

    private val key = ContextKey.create<String>("key")
    private val span = Span.nonRecording(
        SpanContext.create("0af7651916cd43dd8448eb211c80319c", "b7ad6b7169203331")
    )
    private val storage = SlotStorage()

    @AfterTest
    fun tearDown() {
        uninstallContextStorage(storage)
    }

    private fun install() {
        installContextStorage(storage)
    }

    @Test
    fun testRunWithSpanMakesSpanCurrent() {
        install()

        val result = span.runWithSpan {
            assertSame(span, Span.current())
            "done"
        }

        assertEquals("done", result)
        assertFalse(SpanContext.current().isValid)
    }

    @Test
    fun testRunWithSpanKeepsExistingContextValues() {
        install()

        val scope = Context.root().set(key, "value").attach()
        try {
            span.runWithSpan {
                assertEquals("value", Context.current().get(key))
            }
        } finally {
            scope.detach()
        }
    }

    @Test
    fun testRunWithSpanRestoresWhenBlockThrows() {
        install()

        assertFailsWith<IllegalStateException> {
            span.runWithSpan { error("boom") }
        }
        assertSame(Context.root(), Context.current())
    }

    @Test
    fun testRunWithSpanRestoresOuterSpanWhenInnerBlockThrows() {
        install()

        val innerSpan = Span.nonRecording(
            SpanContext.create("0af7651916cd43dd8448eb211c80319c", "00f067aa0ba902b7")
        )
        span.runWithSpan {
            assertSame(span, Span.current())
            assertFailsWith<IllegalStateException> {
                innerSpan.runWithSpan {
                    assertSame(innerSpan, Span.current())
                    error("boom")
                }
            }
            assertSame(span, Span.current())
        }
        assertSame(Context.root(), Context.current())
    }

    @Test
    fun testRunWithSpanWithoutStorageStillRunsBlock() {
        var ran = false

        span.runWithSpan { ran = true }

        assertEquals(true, ran)
        assertFalse(SpanContext.current().isValid)
    }
}
