package io.opentelemetry.kotlin.framework

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.OpenTelemetry
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.logging.export.FakeLogRecordProcessor
import io.opentelemetry.kotlin.logging.export.LogRecordProcessor
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import io.opentelemetry.kotlin.tracing.export.SpanProcessor
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Cases for a user-supplied attributes or span creation block that throws part-way through. The
 * Kotlin SDK and compat mode both run them, and must give the same result: the log record, span
 * event, span link or span is kept with what was set before the throw, and the failure is reported
 * once as a user code error.
 *
 * [createSdk] builds an SDK that reports to the given error handler and exports to the given
 * processors.
 */
@OptIn(ExperimentalApi::class)
class ThrowingAttributesBlockCases(
    private val createSdk: (SdkErrorHandler, SpanProcessor, LogRecordProcessor) -> OpenTelemetry,
) {

    private val sdks = SdkTracker()
    private val errorHandler = FakeSdkErrorHandler()
    private val spanProcessor = FakeSpanProcessor()
    private val logProcessor = FakeLogRecordProcessor()

    private val sdk: OpenTelemetry by lazy {
        createSdk(errorHandler, spanProcessor, logProcessor).also(sdks::track)
    }

    fun shutdown(): Unit = sdks.shutdownAll()

    fun logEmitKeepsTheLogRecord() {
        sdk.loggerProvider.getLogger("test").emit(body = "payment failed") {
            setStringAttribute("before", "kept")
            boom()
        }

        val log = logProcessor.logs.single()
        assertEquals("payment failed", log.body)
        assertEquals(mapOf("before" to "kept"), log.attributes)
        assertSingleUserCodeError("Logger.emit attributes failed")
    }

    fun addEventKeepsTheEvent() {
        val span = sdk.tracerProvider.getTracer("test").startSpan("span")
        span.addEvent("event") {
            setStringAttribute("before", "kept")
            boom()
        }
        span.end()

        val event = spanProcessor.endCalls.single().events.single()
        assertEquals("event", event.name)
        assertEquals(mapOf("before" to "kept"), event.attributes)
        assertSingleUserCodeError("Span event attributes failed")
    }

    fun addLinkKeepsTheLink() {
        val tracer = sdk.tracerProvider.getTracer("test")
        val linked = tracer.startSpan("linked")
        val span = tracer.startSpan("span")
        span.addLink(linked.spanContext) {
            setStringAttribute("before", "kept")
            boom()
        }
        span.end()

        val link = spanProcessor.endCalls.single().links.single()
        assertEquals(linked.spanContext, link.spanContext)
        assertEquals(mapOf("before" to "kept"), link.attributes)
        assertSingleUserCodeError("Span link attributes failed")
    }

    fun throwingCreationBlockStillGivesARecordingSpan() {
        val tracer = sdk.tracerProvider.getTracer("test")
        val linked = tracer.startSpan("linked")
        val span = tracer.startSpan("span") {
            setStringAttribute("before", "kept")
            addLink(linked.spanContext)
            boom()
        }
        assertTrue(span.isRecording())
        assertTrue(span.spanContext.isValid)
        span.end()

        val ended = spanProcessor.endCalls.single()
        assertEquals("span", ended.name)
        assertEquals(mapOf("before" to "kept"), ended.attributes)
        assertEquals(linked.spanContext, ended.links.single().spanContext)
        assertSingleUserCodeError("SpanCreationAction failed")
    }

    fun throwingLinkBlockInCreationBlockKeepsTheLink() {
        val tracer = sdk.tracerProvider.getTracer("test")
        val linked = tracer.startSpan("linked")
        val span = tracer.startSpan("span") {
            addLink(linked.spanContext) {
                setStringAttribute("before", "kept")
                boom()
            }
            setStringAttribute("after", "set")
        }
        assertTrue(span.isRecording())
        span.end()

        val ended = spanProcessor.endCalls.single()
        assertEquals(mapOf("after" to "set"), ended.attributes)
        assertEquals(mapOf("before" to "kept"), ended.links.single().attributes)
        assertSingleUserCodeError("Span link attributes failed")
    }

    private fun assertSingleUserCodeError(message: String) {
        assertEquals(1, errorHandler.errors.size, "errors: ${errorHandler.errors.map { it.message }}")
        val error = errorHandler.userCodeErrors.single()
        assertEquals(message, error.message)
        assertEquals(BOOM, error.cause.message)
    }

    private fun boom(): Nothing = error(BOOM)

    private companion object {
        const val BOOM = "boom"
    }
}
