/*
 * Copyright The OpenTelemetry Authors
 * SPDX-License-Identifier: Apache-2.0
 */

package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.baggage.Baggage
import io.opentelemetry.kotlin.error.RecordingSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class CurrentContextEntrypointTest {

    private class SlotStorage : CurrentContextStorage {
        private var slot: Context? = null
        var detachCount = 0

        override fun current(): Context = slot ?: Context.root()

        override fun attach(context: Context): Scope {
            val previous = slot
            slot = context
            return object : Scope {
                override fun detach(): Boolean {
                    detachCount++
                    slot = previous
                    return true
                }
            }
        }
    }

    private val key = ContextKey.create<String>("key")
    private val validSpanContext = SpanContext.create("0af7651916cd43dd8448eb211c80319c", "b7ad6b7169203331")
    private val installed = mutableListOf<CurrentContextStorage>()
    private var errorHandler: RecordingSdkErrorHandler? = null

    @AfterTest
    fun tearDown() {
        installed.forEach { uninstallContextStorage(it) }
        errorHandler?.uninstall()
    }

    private fun install(storage: CurrentContextStorage = SlotStorage()): Boolean {
        val result = installContextStorage(storage)
        if (result) {
            installed += storage
        }
        return result
    }

    @Test
    fun testNoStorageInstalled() {
        assertSame(Context.root(), Context.current())
        val ctx = Context.root().set(key, "value")
        val scope = ctx.attach()
        assertSame(UnattachedScope, scope)
        assertSame(Context.root(), Context.current())
        assertTrue(scope.detach())
    }

    @Test
    fun testRunWithContextWithoutStorageStillRunsBlock() {
        val result = Context.root().set(key, "value").runWithContext {
            assertSame(Context.root(), Context.current())
            42
        }
        assertEquals(42, result)
    }

    @Test
    fun testAttachAndDetach() {
        assertTrue(install())

        val ctx = Context.root().set(key, "value")
        val scope = ctx.attach()
        assertSame(ctx, Context.current())
        assertTrue(scope.detach())
        assertSame(Context.root(), Context.current())
    }

    @Test
    fun testRunWithContext() {
        install()

        val ctx = Context.root().set(key, "value")
        val result = ctx.runWithContext {
            assertSame(ctx, Context.current())
            "done"
        }
        assertEquals("done", result)
        assertSame(Context.root(), Context.current())
    }

    @Test
    fun testRunWithContextRestoresWhenBlockThrows() {
        install()

        val ctx = Context.root().set(key, "value")
        assertFailsWith<IllegalStateException> {
            ctx.runWithContext { error("boom") }
        }
        assertSame(Context.root(), Context.current())
    }

    @Test
    fun testCurrentBaggageWithoutStorageIsEmpty() {
        val baggage = Baggage.create { put("user", "alice") }
        Baggage.storeInContext(Context.root(), baggage).runWithContext {
            assertSame(Baggage.empty, Baggage.current())
        }
    }

    @Test
    fun testCurrentSpanWithoutStorageIsInvalid() {
        val span = Span.nonRecording(validSpanContext)
        Span.storeInContext(Context.root(), span).runWithContext {
            assertFalse(SpanContext.current().isValid)
        }
    }

    @Test
    fun testCurrentBaggage() {
        install()

        val baggage = Baggage.create { put("user", "alice") }
        Baggage.storeInContext(Context.root(), baggage).runWithContext {
            assertSame(baggage, Baggage.current())
        }
        assertSame(Baggage.empty, Baggage.current())
    }

    @Test
    fun testCurrentSpan() {
        install()

        val span = Span.nonRecording(validSpanContext)
        Span.storeInContext(Context.root(), span).runWithContext {
            assertSame(span, Span.current())
        }
        assertFalse(SpanContext.current().isValid)
    }

    @Test
    fun testCurrentSpanFromSpanContext() {
        install()

        SpanContext.storeInContext(Context.root(), validSpanContext).runWithContext {
            val current = Span.current()
            assertSame(validSpanContext, current.spanContext)
            assertFalse(current.isRecording())
        }
    }

    @Test
    fun testSecondInstallFails() {
        val first = SlotStorage()
        assertTrue(install(first))
        assertFalse(install())

        val ctx = Context.root().set(key, "value")
        ctx.attach()
        assertSame(ctx, first.current())
    }

    @Test
    fun testUninstall() {
        val storage = SlotStorage()
        install(storage)

        assertFalse(uninstallContextStorage(SlotStorage()))
        assertFalse(uninstallContextStorage(assertIs<CurrentContextStorage>(ProcessWideContextStorageSlot.installed())))
        assertTrue(uninstallContextStorage(storage))
        assertNull(ProcessWideContextStorageSlot.installed())
        assertSame(Context.root(), Context.current())
        assertFalse(uninstallContextStorage(storage))
    }

    @Test
    fun testInstalledStorageIsWrapped() {
        val storage = SlotStorage()
        install(storage)
        assertIs<MisuseReportingCurrentContextStorage>(ProcessWideContextStorageSlot.installed())
        assertNotSame(storage, ProcessWideContextStorageSlot.installed())

        val scope = Context.root().set(key, "value").attach()
        assertTrue(scope.detach())
        assertFalse(scope.detach())
        assertEquals(1, storage.detachCount)
    }

    @Test
    fun testOutOfOrderDetachIsReported() {
        val handler = RecordingSdkErrorHandler().also { errorHandler = it }
        handler.install()
        install()

        val outer = Context.root().set(key, "outer").attach()
        val inner = Context.root().set(key, "inner").attach()
        outer.detach()

        val error = assertIs<SdkError.ApiMisuse>(handler.errors.single())
        inner.detach()
        assertEquals("Scope.detach", error.api)
    }
}
