package io.opentelemetry.kotlin.smoketest

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.OpenTelemetry
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.createCompatOpenTelemetry
import io.opentelemetry.kotlin.createOpenTelemetry
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.init.OpenTelemetryConfigDsl
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Asserts that the `implementation` and `compat` backends handle blank span names the same way:
 * a warning is reported and the span is not recorded or renamed.
 */
@OptIn(ExperimentalApi::class)
internal class BlankSpanNameCrossCheckTest {

    private val sdks = SdkTracker()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `blank name returns a non-recording span`() = forEachSdk { otel, processor, misuses ->
        val tracer = otel.tracerProvider.getTracer("test")
        listOf("", "   ").forEach { name ->
            val span = tracer.startSpan(name)
            assertFalse(span.isRecording())
            assertFalse(span.spanContext.isValid)
        }
        assertTrue(processor.startCalls.isEmpty())
        assertEquals(listOf("Tracer.startSpan", "Tracer.startSpan"), misuses())
    }

    @Test
    fun `blank name keeps the parent span context`() = forEachSdk { otel, _, misuses ->
        val tracer = otel.tracerProvider.getTracer("test")
        val parent = tracer.startSpan("parent")
        val span = tracer.startSpan(" ", parentContext = Span.storeInContext(Context.root(), parent))
        assertFalse(span.isRecording())
        assertEquals(parent.spanContext, span.spanContext)
        assertEquals(listOf("Tracer.startSpan"), misuses())
    }

    @Test
    fun `blank setName keeps the old name`() = forEachSdk { otel, processor, misuses ->
        val span = otel.tracerProvider.getTracer("test").startSpan("original")
        span.setName("")
        span.setName("  ")
        span.end()
        assertEquals("original", processor.endCalls.single().name)
        assertEquals(listOf("Span.setName", "Span.setName"), misuses())
    }

    @Test
    fun `blank setName from a processor keeps the old name`() = forEachSdk { otel, processor, misuses ->
        processor.startAction = { span, _ ->
            span.setName("")
            span.setName(" ")
        }
        otel.tracerProvider.getTracer("test").startSpan("original").end()
        assertEquals("original", processor.endCalls.single().name)
        assertEquals(listOf("Span.setName", "Span.setName"), misuses())
    }

    /** Runs [block] against both SDKs. Its last argument lists API misuse warnings reported after SDK startup. */
    private fun forEachSdk(block: (OpenTelemetry, FakeSpanProcessor, () -> List<String>) -> Unit) {
        val factories = mapOf<String, ((OpenTelemetryConfigDsl.() -> Unit)?) -> OpenTelemetry>(
            "implementation" to ::createOpenTelemetry,
            "compat" to ::createCompatOpenTelemetry,
        )
        for ((mode, factory) in factories) {
            val processor = FakeSpanProcessor()
            val errors = FakeSdkErrorHandler()
            val otel = factory {
                errorHandler(errors)
                tracerProvider { export { processor } }
            }.also(sdks::track)
            val startupMisuses = errors.apiMisuses.size
            try {
                block(otel, processor) {
                    errors.apiMisuses.drop(startupMisuses)
                        .onEach { assertEquals(SdkErrorSeverity.WARNING, it.severity) }
                        .map { it.api }
                }
            } catch (e: AssertionError) {
                throw AssertionError("$mode: ${e.message}", e)
            }
        }
    }
}
