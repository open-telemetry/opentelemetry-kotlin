package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.AfterTest
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class CreateCompatOpenTelemetryTracerEnabledTest {

    private val sdks = SdkTracker()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `tracer is disabled when no span processor is configured`() {
        val sdk = createCompatOpenTelemetry { }.also(sdks::track)
        assertFalse(sdk.tracerProvider.getTracer("test").enabled())
    }

    @Test
    fun `tracer is enabled when a span processor is configured`() {
        val sdk = createCompatOpenTelemetry {
            tracerProvider {
                export { FakeSpanProcessor() }
            }
        }.also(sdks::track)
        assertTrue(sdk.tracerProvider.getTracer("test").enabled())
    }

    @Test
    fun `tracer is disabled after shutdown`() = runBlocking {
        val sdk = createCompatOpenTelemetry {
            tracerProvider {
                export { FakeSpanProcessor() }
            }
        }.also(sdks::track)
        val tracer = sdk.tracerProvider.getTracer("test")
        sdk.shutdown()
        assertFalse(tracer.enabled())
    }
}
