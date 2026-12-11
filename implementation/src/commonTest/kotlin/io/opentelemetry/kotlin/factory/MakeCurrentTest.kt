package io.opentelemetry.kotlin.factory

import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.createSingleSlotCurrentContextStorage
import io.opentelemetry.kotlin.context.installContextStorage
import io.opentelemetry.kotlin.context.uninstallContextStorage
import io.opentelemetry.kotlin.tracing.FakeSpan
import io.opentelemetry.kotlin.tracing.Span
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertSame

internal class MakeCurrentTest {

    private val storage = createSingleSlotCurrentContextStorage()

    @BeforeTest
    fun setUp() {
        installContextStorage(storage)
    }

    @AfterTest
    fun tearDown() {
        uninstallContextStorage(storage)
    }

    @Test
    fun testMakeCurrent() {
        val span = FakeSpan()
        val scope = Span.storeInContext(Context.current(), span).attach()
        try {
            assertSame(span, Span.current())
        } finally {
            scope.detach()
        }
    }

    @Test
    fun testMakeCurrentDetach() {
        val root = Context.root()
        val span = FakeSpan()
        val scope = Span.storeInContext(Context.current(), span).attach()
        scope.detach()
        assertSame(root, Context.current())
    }

    @Test
    fun testNestedUnwind() {
        val span1 = FakeSpan("a")
        val span2 = FakeSpan("b")

        val scope1 = Span.storeInContext(Context.current(), span1).attach()
        assertSame(span1, Span.current())

        val scope2 = Span.storeInContext(Context.current(), span2).attach()
        assertSame(span2, Span.current())

        scope2.detach()
        assertSame(span1, Span.current())

        scope1.detach()
        assertSame(Context.root(), Context.current())
    }
}
