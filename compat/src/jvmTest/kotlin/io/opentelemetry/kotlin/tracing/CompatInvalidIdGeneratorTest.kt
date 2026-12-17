package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.createCompatOpenTelemetry
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.factory.IdGenerator
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import org.junit.Test
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class CompatInvalidIdGeneratorTest {

    private val sdks = SdkTracker()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `invalid custom IDs are replaced and children remain in the parent trace`() {
        val handler = FakeSdkErrorHandler()
        val processor = FakeSpanProcessor()
        val otel = createCompatOpenTelemetry {
            errorHandler(handler)
            tracerProvider { export { processor } }
            idGenerator {
                object : IdGenerator {
                    override fun generateSpanIdBytes(): ByteArray = ByteArray(8)
                    override fun generateTraceIdBytes(): ByteArray = ByteArray(16)
                }
            }
        }.also(sdks::track)
        val tracer = otel.tracerProvider.getTracer("test")
        val parent = tracer.startSpan("parent")
        val parentContext = Span.storeInContext(Context.root(), parent)
        val child = tracer.startSpan("child", parentContext = parentContext)

        assertTrue(parent.spanContext.isValid)
        assertTrue(child.spanContext.isValid)
        assertEquals(parent.spanContext.traceId, child.spanContext.traceId)
        assertEquals(2, handler.errors.size)
        assertEquals(2, handler.apiMisuses.size)

        child.end()
        parent.end()
        assertEquals(parent.spanContext.spanId, processor.endCalls.first().parent.spanId)
    }
}
