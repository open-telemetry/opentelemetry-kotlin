package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaOpenTelemetry
import io.opentelemetry.kotlin.createOpenTelemetry
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.toOtelKotlinApi
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertNotSame
import kotlin.test.assertSame

@OptIn(ExperimentalApi::class)
internal class SharedSdkContextTest {

    private val sdks = SdkTracker()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun testKotlinSdkRetainsJavaContextBridgeAfterCompatShutdown() = runTest {
        val compat = OtelJavaOpenTelemetry.noop().toOtelKotlinApi().also(sdks::track)
        createOpenTelemetry().also(sdks::track)
        compat.shutdown()

        val context = Context.root().set(ContextKey.create<String>("key"), "value")
        val scope = context.attach()
        try {
            assertSame(Context.current(), context)
            assertNotSame(OtelJavaContext.root(), OtelJavaContext.current())
        } finally {
            scope.detach()
        }
        assertSame(OtelJavaContext.root(), OtelJavaContext.current())
    }
}
