package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.aliases.OtelJavaContextKey
import io.opentelemetry.kotlin.createCompatOpenTelemetry
import io.opentelemetry.kotlin.framework.SdkTracker
import org.junit.Test
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

internal class ContextEqualityTest {

    private val sdks = SdkTracker().also { createCompatOpenTelemetry().also(it::track) }

    @AfterTest
    fun tearDown() = sdks.shutdownAll()
    private val key = ContextKey.create<String>("key")

    @Test
    fun `root and current are equal across calls`() {
        assertEquals(Context.root(), Context.root())
        assertEquals(Context.root().hashCode(), Context.root().hashCode())
        assertEquals(Context.root(), Context.current())

        val ctx = Context.root().set(key, "value")
        val scope = ctx.attach()
        assertEquals(ctx, Context.current())
        assertEquals(Context.current(), Context.current())
        scope.detach()
    }

    @Test
    fun `contexts derived separately are not equal`() {
        assertNotEquals(Context.root().set(key, "value"), Context.root().set(key, "value"))
    }

    @Test
    fun `java adapter equality follows wrapped kotlin context`() {
        val ctx = Context.root().set(key, "value")
        assertEquals(OtelJavaContextAdapter(ctx), OtelJavaContextAdapter(ctx))
        assertEquals(OtelJavaContextAdapter(ctx).hashCode(), OtelJavaContextAdapter(ctx).hashCode())

        val javaKey = OtelJavaContextKey.named<String>("other")
        assertNotEquals(OtelJavaContextAdapter(ctx), OtelJavaContextAdapter(ctx).with(javaKey, "v"))
    }
}
