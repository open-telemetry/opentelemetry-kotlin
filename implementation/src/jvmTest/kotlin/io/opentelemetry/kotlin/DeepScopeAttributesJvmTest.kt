package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.attributes.AnyValue
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.logging.export.FakeLogRecordProcessor
import io.opentelemetry.kotlin.metrics.MeterImpl
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame

/**
 * JVM-only stress test verifying that deeply nested scope attributes do not overflow the stack
 * when scopes are hashed and compared in the provider cache. Kept out of the common source set
 * because 20k-deep values exceed the per-test timeouts of the JS and native legs.
 */
@OptIn(ExperimentalApi::class)
internal class DeepScopeAttributesJvmTest {

    private val sdks = SdkTracker()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun getTracerCachesAndExportsDeeplyNestedListScopeAttributes() {
        val spanProcessor = FakeSpanProcessor()
        val depth = 20_000
        val firstValue = nestedList(depth, AnyValue.StringValue("leaf"))
        val equalValue = nestedList(depth, AnyValue.StringValue("leaf"))
        val differentValue = nestedList(depth, AnyValue.StringValue("other"))

        val api = createOpenTelemetry {
            attributeLimits {
                attributeValueDepthLimit = depth + 1
            }
            tracerProvider {
                export { spanProcessor }
            }
        }.also(sdks::track)

        val firstTracer = api.tracerProvider.getTracer("deep-tracer") {
            setAnyValueAttribute("deep", firstValue)
        }
        val cachedTracer = api.tracerProvider.getTracer("deep-tracer") {
            setAnyValueAttribute("deep", equalValue)
        }
        val otherTracer = api.tracerProvider.getTracer("deep-tracer") {
            setAnyValueAttribute("deep", differentValue)
        }

        assertSame(firstTracer, cachedTracer)
        assertNotSame(firstTracer, otherTracer)

        firstTracer.startSpan("span").end()
        val observed = spanProcessor.endCalls.single().instrumentationScopeInfo.attributes["deep"]
        assertEquals(depth, listDepth(assertIs<AnyValue>(observed)))
    }

    @Test
    fun getLoggerCachesAndExportsDeeplyNestedMapScopeAttributes() {
        val logProcessor = FakeLogRecordProcessor()
        val depth = 20_000
        val firstValue = nestedMap(depth, AnyValue.StringValue("leaf"))
        val equalValue = nestedMap(depth, AnyValue.StringValue("leaf"))
        val differentValue = nestedMap(depth, AnyValue.StringValue("other"))

        val api = createOpenTelemetry {
            attributeLimits {
                attributeValueDepthLimit = depth + 1
            }
            loggerProvider {
                export { logProcessor }
            }
        }.also(sdks::track)

        val firstLogger = api.loggerProvider.getLogger("deep-logger") {
            setAnyValueAttribute("deep", firstValue)
        }
        val cachedLogger = api.loggerProvider.getLogger("deep-logger") {
            setAnyValueAttribute("deep", equalValue)
        }
        val otherLogger = api.loggerProvider.getLogger("deep-logger") {
            setAnyValueAttribute("deep", differentValue)
        }

        assertSame(firstLogger, cachedLogger)
        assertNotSame(firstLogger, otherLogger)

        firstLogger.emit("body")
        val observed = logProcessor.logs.single().instrumentationScopeInfo.attributes["deep"]
        assertEquals(depth, mapDepth(assertIs<AnyValue>(observed)))
    }

    @Test
    fun getMeterCachesDeeplyNestedScopeAttributes() {
        val depth = 20_000
        val firstValue = nestedList(depth, AnyValue.LongValue(1L))
        val equalValue = nestedList(depth, AnyValue.LongValue(1L))
        val differentValue = nestedList(depth, AnyValue.LongValue(2L))

        val api = createOpenTelemetry {
            attributeLimits {
                attributeValueDepthLimit = depth + 1
            }
        }.also(sdks::track)

        val firstMeter = api.meterProvider.getMeter("deep-meter") {
            setAnyValueAttribute("deep", firstValue)
        }
        val cachedMeter = api.meterProvider.getMeter("deep-meter") {
            setAnyValueAttribute("deep", equalValue)
        }
        val otherMeter = api.meterProvider.getMeter("deep-meter") {
            setAnyValueAttribute("deep", differentValue)
        }

        val meterImpl = assertIs<MeterImpl>(firstMeter)
        assertSame(firstMeter, cachedMeter)
        assertNotSame(firstMeter, otherMeter)
        val observed = meterImpl.instrumentationScopeInfo.attributes["deep"]
        assertEquals(depth, listDepth(assertIs<AnyValue>(observed)))
    }

    private fun nestedList(depth: Int, leaf: AnyValue): AnyValue {
        var value: AnyValue = leaf
        repeat(depth) {
            value = AnyValue.ListValue(listOf(value))
        }
        return value
    }

    private fun nestedMap(depth: Int, leaf: AnyValue): AnyValue {
        var value: AnyValue = leaf
        repeat(depth) {
            value = AnyValue.MapValue(mapOf("k" to value))
        }
        return value
    }

    private fun listDepth(value: AnyValue): Int {
        var current = value
        var levels = 0
        while (current is AnyValue.ListValue) {
            current = current.value.single()
            levels++
        }
        return levels
    }

    private fun mapDepth(value: AnyValue): Int {
        var current = value
        var levels = 0
        while (current is AnyValue.MapValue) {
            current = current.value.getValue("k")
            levels++
        }
        return levels
    }
}
