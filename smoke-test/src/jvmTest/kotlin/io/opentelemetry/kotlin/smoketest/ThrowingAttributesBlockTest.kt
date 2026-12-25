package io.opentelemetry.kotlin.smoketest

import io.opentelemetry.kotlin.OpenTelemetry
import io.opentelemetry.kotlin.createCompatOpenTelemetry
import io.opentelemetry.kotlin.createOpenTelemetry
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.logging.export.FakeLogRecordProcessor
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Runs the same throwing attribute blocks against the Kotlin SDK and compat. Both must keep the
 * log, event, link or span with the attributes set before the throw, and report each failure once.
 */
internal class ThrowingAttributesBlockTest {

    private val sdks = SdkTracker()
    private val errorHandler = FakeSdkErrorHandler()
    private val logProcessor = FakeLogRecordProcessor()
    private val spanProcessor = FakeSpanProcessor()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `kotlin sdk keeps items when an attributes block throws`() {
        val otel = createOpenTelemetry {
            errorHandler(errorHandler)
            loggerProvider { export { logProcessor } }
            tracerProvider { export { spanProcessor } }
        }.also(sdks::track)
        assertItemsKept(otel)
    }

    @Test
    fun `compat keeps items when an attributes block throws`() {
        val otel = createCompatOpenTelemetry {
            errorHandler(errorHandler)
            loggerProvider { export { logProcessor } }
            tracerProvider { export { spanProcessor } }
        }.also(sdks::track)
        assertItemsKept(otel)
    }

    private fun assertItemsKept(otel: OpenTelemetry) {
        otel.loggerProvider.getLogger("test").emit(body = "log", exception = IllegalStateException("failed")) {
            setStringAttribute("before", "log")
            boom()
        }

        val span = otel.tracerProvider.getTracer("test").startSpan("span") {
            setStringAttribute("before", "span")
            addLink(LINKED) {
                setStringAttribute("before", "creation link")
                boom()
            }
            setStringAttribute("after", "span")
            boom()
        }
        span.addEvent("event") {
            setStringAttribute("before", "event")
            boom()
        }
        span.addLink(LINKED) {
            setStringAttribute("before", "link")
            boom()
        }
        assertTrue(span.isRecording())
        span.end()

        val logAttributes = logProcessor.logs.single().toLogRecordData().attributes
        assertEquals("log", logAttributes["before"])
        assertTrue("exception.type" in logAttributes, "exception attributes are still added")

        val data = spanProcessor.endCalls.single().toSpanData()
        assertEquals("span", data.attributes["before"])
        assertEquals("span", data.attributes["after"])
        assertEquals("event", data.events.single().attributes["before"])
        assertEquals(listOf("creation link", "link"), data.links.map { it.attributes["before"] })

        assertEquals(
            listOf(
                "Logger.emit attributes failed",
                "Span link attributes failed",
                "SpanCreationAction failed",
                "Span event attributes failed",
                "Span link attributes failed",
            ),
            errorHandler.userCodeErrors.map { it.message },
        )
        assertTrue(errorHandler.userCodeErrors.all { it.cause.message == "boom" })
        assertEquals(errorHandler.userCodeErrors.size, errorHandler.errors.size)
    }

    private fun boom(): Nothing = error("boom")

    private companion object {
        val LINKED = SpanContext.create("0af7651916cd43dd8448eb211c80319c", "b7ad6b7169203331")
    }
}
