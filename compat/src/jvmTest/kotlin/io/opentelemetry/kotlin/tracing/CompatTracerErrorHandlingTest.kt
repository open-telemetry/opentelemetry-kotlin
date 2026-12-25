package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.OpenTelemetry
import io.opentelemetry.kotlin.attributes.AttributeContainer
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.createCompatOpenTelemetry
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import io.opentelemetry.kotlin.tracing.export.compositeSpanProcessor
import io.opentelemetry.kotlin.tracing.model.SpanLink
import io.opentelemetry.kotlin.tracing.sampling.Sampler
import io.opentelemetry.kotlin.tracing.sampling.SamplingResult
import org.junit.Test
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class CompatTracerErrorHandlingTest {

    private val sdks = SdkTracker()

    private val errorHandler = FakeSdkErrorHandler()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `throwing span creation action still gives a recording span`() {
        val processor = FakeSpanProcessor()
        val tracer = createOtel(processor).tracerProvider.getTracer("test")
        val span = tracer.startSpan("span") {
            setStringAttribute("before", "value")
            boom()
        }

        assertTrue(span.isRecording())
        assertTrue(span.spanContext.isValid)
        assertEquals(1, processor.startCalls.size)
        assertEquals("value", (span as AttributeContainer).attributes["before"])
        assertSingleError("SpanCreationAction failed")
    }

    @Test
    fun `failed span creation preserves the parent span context`() {
        val tracer = createHostileSamplerOtel().tracerProvider.getTracer("test")
        val parent = SpanContext.create("0af7651916cd43dd8448eb211c80319c", "b7ad6b7169203331")
        val parentCtx = Span.storeInContext(Context.root(), Span.nonRecording(parent))
        val span = tracer.startSpan("child", parentContext = parentCtx)

        assertFalse(span.isRecording())
        assertEquals(parent.traceId, span.spanContext.traceId)
        assertEquals(parent.spanId, span.spanContext.spanId)
        assertSingleError("Tracer.startSpan failed")
    }

    @Test
    fun `throwing sampler degrades to a non-recording span`() {
        val span = createHostileSamplerOtel().tracerProvider.getTracer("test").startSpan("span")

        assertFalse(span.isRecording())
        assertFalse(span.spanContext.isValid)
        assertSingleError("Tracer.startSpan failed")
    }

    @Test
    fun `throwing onStart does not escape and other processors still run`() {
        val hostile = FakeSpanProcessor(startAction = { _, _ -> boom() })
        val healthy = FakeSpanProcessor()
        val tracer = createOtel(hostile, healthy).tracerProvider.getTracer("test")
        val span = tracer.startSpan("span")

        assertTrue(span.isRecording())
        assertEquals(1, healthy.startCalls.size)
        assertSingleError("Export operation failed")
    }

    @Test
    fun `throwing onEnding and onEnd do not escape and other processors still run`() {
        val hostile = FakeSpanProcessor(endingAction = { boom() }, endAction = { boom() })
        val healthy = FakeSpanProcessor()
        val tracer = createOtel(hostile, healthy).tracerProvider.getTracer("test")
        tracer.startSpan("span").end()

        assertEquals(1, healthy.endingCalls.size)
        assertEquals(1, healthy.endCalls.size)
        assertEquals(
            listOf("Export operation failed", "Export operation failed"),
            errorHandler.userCodeErrors.map { it.message }
        )
    }

    @Test
    fun `throwing event and link attribute lambdas do not escape`() {
        val tracer = createOtel(FakeSpanProcessor()).tracerProvider.getTracer("test")
        val span = tracer.startSpan("span")
        span.addEvent("event") { boom() }
        span.addLink(span.spanContext) { boom() }

        assertEquals(
            listOf("Span event attributes failed", "Span link attributes failed"),
            errorHandler.userCodeErrors.map { it.message }
        )
        assertTrue(span.isRecording())
    }

    @Test
    fun `throwing event and link attribute lambdas in onStart do not abort the processor`() {
        val processor = FakeSpanProcessor(
            startAction = { span, _ ->
                span.addEvent("event") { boom() }
                span.addLink(span.spanContext) { boom() }
                span.setStringAttribute("after", "value")
            }
        )
        val span = createOtel(processor).tracerProvider.getTracer("test").startSpan("span")

        assertEquals(
            listOf("Span event attributes failed", "Span link attributes failed"),
            errorHandler.userCodeErrors.map { it.message }
        )
        assertEquals(listOf("boom", "boom"), errorHandler.userCodeErrors.map { it.cause.message })
        assertEquals("value", (span as AttributeContainer).attributes["after"])

        span.end()
        val data = processor.endCalls.single().toSpanData()
        assertEquals(listOf("event"), data.events.map { it.name })
        assertEquals(1, data.links.size)
    }

    @Test
    fun `throwing scope attributes lambda degrades to a noop tracer`() {
        val tracerProvider = createOtel(FakeSpanProcessor()).tracerProvider
        val tracer = tracerProvider.getTracer("test") { boom() }

        assertFalse(tracer.startSpan("span").isRecording())
        assertSingleError("TracerProvider.getTracer failed")
    }

    @Suppress("SpreadOperator")
    private fun createOtel(vararg processors: FakeSpanProcessor): OpenTelemetry =
        createCompatOpenTelemetry {
            errorHandler(errorHandler)
            tracerProvider {
                // Only the last export {} call is used, so several processors go through one composite.
                export { processors.singleOrNull() ?: compositeSpanProcessor(*processors) }
            }
        }.also(sdks::track)

    private fun createHostileSamplerOtel(): OpenTelemetry =
        createCompatOpenTelemetry {
            errorHandler(errorHandler)
            tracerProvider {
                sampler { HostileSampler() }
                export { FakeSpanProcessor() }
            }
        }.also(sdks::track)

    private fun assertSingleError(message: String) {
        assertEquals(1, errorHandler.errors.size)
        val error = errorHandler.userCodeErrors.single()
        assertEquals(message, error.message)
        assertEquals(SdkErrorSeverity.WARNING, error.severity)
        assertEquals("boom", error.cause.message)
    }

    private fun boom(): Nothing = error("boom")

    private inner class HostileSampler : Sampler {
        override fun shouldSample(
            context: Context,
            traceIdBytes: ByteArray,
            name: String,
            spanKind: SpanKind,
            attributes: AttributeContainer,
            links: List<SpanLink>,
        ): SamplingResult = boom()

        override val description: String = "HostileSampler"
    }
}
