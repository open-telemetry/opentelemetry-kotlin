package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.attributes.AnyValue
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.logging.export.FakeLogRecordProcessor
import io.opentelemetry.kotlin.metrics.MeterImpl
import io.opentelemetry.kotlin.tracing.FakeSpanContext
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class CreateOpenTelemetryAttributeLimitsTest {

    private val sdks = SdkTracker()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `global attribute limits apply to tracer scope attributes`() {
        val spanProcessor = FakeSpanProcessor()

        val api = createOpenTelemetry {
            attributeLimits {
                attributeCountLimit = 1
                attributeValueLengthLimit = 3
            }
            tracerProvider {
                export { spanProcessor }
            }
        }.also(sdks::track)

        api.tracerProvider.getTracer("test") {
            setStringAttribute("first", "abcdef")
            setStringAttribute("second", "xyz")
        }.startSpan("span").end()

        val spanTrace = spanProcessor.endCalls.single()
        assertEquals(mapOf("first" to "abc"), spanTrace.instrumentationScopeInfo.attributes)
        assertEquals(1, spanTrace.instrumentationScopeInfo.droppedAttributesCount)
    }

    @Test
    fun `global attribute limits apply to logger scope attributes`() {
        val logProcessor = FakeLogRecordProcessor()

        val api = createOpenTelemetry {
            attributeLimits {
                attributeCountLimit = 1
                attributeValueLengthLimit = 3
            }
            loggerProvider {
                export { logProcessor }
            }
        }.also(sdks::track)

        api.loggerProvider.getLogger("test") {
            setStringAttribute("first", "abcdef")
            setStringAttribute("second", "xyz")
        }.emit("span")

        val logRecord = logProcessor.logs.single()
        assertEquals(mapOf("first" to "abc"), logRecord.instrumentationScopeInfo.attributes)
        assertEquals(1, logRecord.instrumentationScopeInfo.droppedAttributesCount)
    }

    @Test
    fun `global attribute limits apply to metrics scope attributes`() {
        val api = createOpenTelemetry {
            attributeLimits {
                attributeCountLimit = 1
                attributeValueLengthLimit = 3
            }
        }.also(sdks::track)

        val meter = api.meterProvider.getMeter("test") {
            setStringAttribute("first", "abcdef")
            setStringAttribute("second", "xyz")
        }

        val meterImpl = assertIs<MeterImpl>(meter)
        assertEquals(
            mapOf("first" to "abc"),
            meterImpl.instrumentationScopeInfo.attributes,
        )
        assertEquals(1, meterImpl.instrumentationScopeInfo.droppedAttributesCount)
    }

    @Test
    fun `span limits do not override tracer scope attribute limits`() {
        val spanProcessor = FakeSpanProcessor()

        val api = createOpenTelemetry {
            attributeLimits {
                attributeCountLimit = 1
                attributeValueLengthLimit = 3
            }
            tracerProvider {
                spanLimits {
                    attributeCountLimit = 2
                    attributeValueLengthLimit = 6
                }
                export { spanProcessor }
            }
        }.also(sdks::track)

        api.tracerProvider.getTracer("test") {
            setStringAttribute("first", "abcdef")
            setStringAttribute("second", "xyz")
        }.startSpan("span").end()

        val spanTrace = spanProcessor.endCalls.single()
        assertEquals(mapOf("first" to "abc"), spanTrace.instrumentationScopeInfo.attributes)
    }

    @Test
    fun `log record limits do not override logger scope attribute limits`() {
        val logProcessor = FakeLogRecordProcessor()

        val api = createOpenTelemetry {
            attributeLimits {
                attributeCountLimit = 1
                attributeValueLengthLimit = 3
            }
            loggerProvider {
                logRecordLimits {
                    attributeCountLimit = 2
                    attributeValueLengthLimit = 6
                }
                export { logProcessor }
            }
        }.also(sdks::track)

        api.loggerProvider.getLogger("test") {
            setStringAttribute("first", "abcdef")
            setStringAttribute("second", "xyz")
        }.emit("span")

        val logRecord = logProcessor.logs.single()
        assertEquals(mapOf("first" to "abc"), logRecord.instrumentationScopeInfo.attributes)
    }

    @Test
    fun `zero global attribute count limit drops scope attributes`() {
        val api = createOpenTelemetry {
            attributeLimits {
                attributeCountLimit = 0
            }
        }.also(sdks::track)

        val meter = api.meterProvider.getMeter("test") {
            setStringAttribute("first", "abcdef")
        }

        val meterImpl = assertIs<MeterImpl>(meter)
        assertTrue(meterImpl.instrumentationScopeInfo.attributes.isEmpty())
        assertEquals(1, meterImpl.instrumentationScopeInfo.droppedAttributesCount)
    }

    @Test
    fun `scope dropped attributes count is zero when the limit is not reached`() {
        val spanProcessor = FakeSpanProcessor()

        val api = createOpenTelemetry {
            attributeLimits {
                attributeCountLimit = 2
            }
            tracerProvider {
                export { spanProcessor }
            }
        }.also(sdks::track)

        api.tracerProvider.getTracer("test") {
            setStringAttribute("first", "abc")
            setStringAttribute("first", "xyz")
            setStringAttribute("second", "xyz")
        }.startSpan("span").end()

        val scope = spanProcessor.endCalls.single().instrumentationScopeInfo
        assertEquals(mapOf("first" to "xyz", "second" to "xyz"), scope.attributes)
        assertEquals(0, scope.droppedAttributesCount)
    }

    @Test
    fun `global attribute limits do not apply to resource attributes`() {
        val spanProcessor = FakeSpanProcessor()

        val api = createOpenTelemetry {
            attributeLimits {
                attributeCountLimit = 1
                attributeValueLengthLimit = 3
            }
            resource {
                setStringAttribute("first", "abcdef")
                setStringAttribute("second", "xyz")
            }
            tracerProvider {
                export { spanProcessor }
            }
        }.also(sdks::track)

        api.tracerProvider.getTracer("test").startSpan("span").end()

        val resourceAttributes = spanProcessor.endCalls.single().resource.attributes
        assertEquals("abcdef", resourceAttributes.getValue("first"))
        assertEquals("xyz", resourceAttributes.getValue("second"))
    }

    @Test
    fun `attributeValueDepthLimit configures span, event, link, log, and scope attributes without affecting log body`() {
        val spanProcessor = FakeSpanProcessor()
        val logProcessor = FakeLogRecordProcessor()
        val depth2 = AnyValue.ListValue(listOf(AnyValue.ListValue(listOf(AnyValue.StringValue("leaf")))))
        val truncatedTo1 = AnyValue.ListValue(listOf(AnyValue.NullValue))

        val api = createOpenTelemetry {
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

        val tracer = api.tracerProvider.getTracer("test") {
            setAnyValueAttribute("scopeDepth", depth2)
        }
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
        span.end()

        val recordedSpan = spanProcessor.endCalls.single()
        assertEquals(truncatedTo1, recordedSpan.instrumentationScopeInfo.attributes["scopeDepth"])
        assertEquals(truncatedTo1, recordedSpan.attributes["creationDepth"])
        assertEquals(truncatedTo1, recordedSpan.attributes["spanDepth"])
        assertEquals(truncatedTo1, recordedSpan.events.single().attributes["eventDepth"])
        assertEquals(truncatedTo1, recordedSpan.links.single().attributes["linkDepth"])

        val logger = api.loggerProvider.getLogger("test") {
            setAnyValueAttribute("scopeDepth", depth2)
        }
        val bodyDepth3 = AnyValue.ListValue(listOf(depth2))
        logger.emit(body = bodyDepth3) {
            setAnyValueAttribute("logDepth", depth2)
        }

        val recordedLog = logProcessor.logs.single()
        assertEquals(truncatedTo1, recordedLog.instrumentationScopeInfo.attributes["scopeDepth"])
        assertEquals(depth2, recordedLog.attributes["logDepth"])
        assertEquals(bodyDepth3, recordedLog.body)
    }

    @Test
    fun `per-signal span attributeValueDepthLimit overrides global depth limit`() {
        val spanProcessor = FakeSpanProcessor()
        val depth2 = AnyValue.ListValue(listOf(AnyValue.ListValue(listOf(AnyValue.StringValue("leaf")))))

        val api = createOpenTelemetry {
            attributeLimits {
                attributeValueDepthLimit = 1
            }
            tracerProvider {
                spanLimits {
                    attributeValueDepthLimit = 2
                }
                export { spanProcessor }
            }
        }.also(sdks::track)

        api.tracerProvider.getTracer("test").startSpan("span") {
            setAnyValueAttribute("nested", depth2)
        }.end()

        assertEquals(depth2, spanProcessor.endCalls.single().attributes["nested"])
    }
}
