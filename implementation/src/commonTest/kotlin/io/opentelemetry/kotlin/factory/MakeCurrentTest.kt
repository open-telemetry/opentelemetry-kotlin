package io.opentelemetry.kotlin.factory

import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.createSingleSlotCurrentContextStorage
import io.opentelemetry.kotlin.context.installContextStorage
import io.opentelemetry.kotlin.context.uninstallContextStorage
import io.opentelemetry.kotlin.tracing.FakeSpan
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
        val scope = Context.current().storeSpan(span).attach()
        try {
            assertSame(span, Context.current().span)
        } finally {
            scope.detach()
        }
    }

    @Test
    fun testMakeCurrentDetach() {
        val root = Context.root()
        val span = FakeSpan()
        val scope = Context.current().storeSpan(span).attach()
        scope.detach()
        assertSame(root, Context.current())
    }

    @Test
    fun testNestedUnwind() {
        val span1 = FakeSpan("a")
        val span2 = FakeSpan("b")

        val scope1 = Context.current().storeSpan(span1).attach()
        assertSame(span1, Context.current().span)

        val scope2 = Context.current().storeSpan(span2).attach()
        assertSame(span2, Context.current().span)

        scope2.detach()
        assertSame(span1, Context.current().span)

        scope1.detach()
        assertSame(Context.root(), Context.current())
    }
}
