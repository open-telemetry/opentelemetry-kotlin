package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.tracing.FakeSpan
import io.opentelemetry.kotlin.tracing.Span
import kotlin.test.Test
import kotlin.test.assertSame

internal class SpanStorageTest {

    @Test
    fun testSpanStorage() {
        val span = FakeSpan()
        val root = Context.root()
        val newCtx = Span.storeInContext(root, span)
        assertSame(span, Span.fromContext(newCtx))
    }

    @Test
    fun testStoringMultipleSpans() {
        val span = FakeSpan("a")
        val otherSpan = FakeSpan("b")
        val root = Context.root()
        val newCtx = Span.storeInContext(root, span)

        val finalCtx = Span.storeInContext(newCtx, otherSpan)
        assertSame(otherSpan, Span.fromContext(finalCtx))
    }
}
