package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.attributes.AnyValue
import io.opentelemetry.kotlin.attributes.setAttributes
import io.opentelemetry.kotlin.createCompatOpenTelemetry
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.logging.export.FakeLogRecordProcessor
import io.opentelemetry.kotlin.tracing.FakeSpanContext
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals

internal class CompatAttributeValueDepthLimitTest {

    private val sdks = SdkTracker()

    @After
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun compatEnforcesConfiguredDepthLimitOnSpansEventsLinksAndLogs() {
        val spanProcessor = FakeSpanProcessor()
        val logProcessor = FakeLogRecordProcessor()
        val depth2 = AnyValue.ListValue(listOf(AnyValue.ListValue(listOf(AnyValue.StringValue("leaf")))))
        val truncatedTo1 = AnyValue.ListValue(listOf(AnyValue.NullValue))

        val otel = createCompatOpenTelemetry {
            attributeLimits {
                attributeValueDepthLimit = 1
            }
            tracerProvider {
                export { spanProcessor }
            }
            loggerProvider {
                logRecordLimits {
                    attributeValueDepthLimit = 2
                }
                export { logProcessor }
            }
        }.also(sdks::track)

        val tracer = otel.tracerProvider.getTracer("test")
        val span = tracer.startSpan("span") {
            setAnyValueAttribute("creationDepth", depth2)
            addLink(FakeSpanContext()) {
                setAnyValueAttribute("linkDepth", depth2)
            }
        }
        span.setAnyValueAttribute("spanDepth", depth2)
        span.addEvent("evt") {
            setAnyValueAttribute("eventDepth", depth2)
        }
        span.addLink(FakeSpanContext()) {
            setAnyValueAttribute("lateLinkDepth", depth2)
        }
        span.end()

        val recordedSpan = spanProcessor.endCalls.single()
        assertEquals(truncatedTo1, recordedSpan.attributes["creationDepth"])
        assertEquals(truncatedTo1, recordedSpan.attributes["spanDepth"])
        assertEquals(truncatedTo1, recordedSpan.events.single().attributes["eventDepth"])
        assertEquals(truncatedTo1, recordedSpan.links[0].attributes["linkDepth"])
        assertEquals(truncatedTo1, recordedSpan.links[1].attributes["lateLinkDepth"])

        val logger = otel.loggerProvider.getLogger("test")
        logger.emit(body = "msg") {
            setAnyValueAttribute("logDepth", depth2)
        }
        assertEquals(depth2, logProcessor.logs.single().attributes["logDepth"])
    }

    @Test
    fun compatZeroDepthLimitTruncatesTypedListsAndRawMaps() {
        val spanProcessor = FakeSpanProcessor()
        val otel = createCompatOpenTelemetry {
            tracerProvider {
                spanLimits {
                    attributeValueDepthLimit = 0
                }
                export { spanProcessor }
            }
        }.also(sdks::track)

        val span = otel.tracerProvider.getTracer("test").startSpan("span")
        span.setBooleanListAttribute("bools", listOf(true))
        span.setStringListAttribute("strings", listOf("a"))
        span.setLongListAttribute("longs", listOf(1L))
        span.setDoubleListAttribute("doubles", listOf(1.5))
        span.setAttributes(mapOf("rawMap" to mapOf("k" to "v")))
        span.setStringAttribute("scalar", "keep")
        span.end()

        val attrs = spanProcessor.endCalls.single().attributes
        assertEquals(AnyValue.NullValue, attrs["bools"])
        assertEquals(AnyValue.NullValue, attrs["strings"])
        assertEquals(AnyValue.NullValue, attrs["longs"])
        assertEquals(AnyValue.NullValue, attrs["doubles"])
        assertEquals(AnyValue.NullValue, attrs["rawMap"])
        assertEquals("keep", attrs["scalar"])
    }
}
