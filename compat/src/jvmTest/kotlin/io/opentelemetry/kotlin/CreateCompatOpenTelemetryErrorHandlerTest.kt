package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.behavior.OpenTelemetryBehavior
import io.opentelemetry.kotlin.behavior.SeverityLevel
import io.opentelemetry.kotlin.config.DeclarativeBehaviorReader
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.tracing.FakeSpanContext
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import org.junit.Test
import kotlin.test.AfterTest
import kotlin.test.assertEquals

@OptIn(ExperimentalApi::class)
internal class CreateCompatOpenTelemetryErrorHandlerTest {

    private val sdks = SdkTracker()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `throwing config lambda does not escape and keeps the config applied before it threw`() {
        val handler = FakeSdkErrorHandler()
        val processor = FakeSpanProcessor()
        val api = createCompatOpenTelemetry {
            errorHandler(handler)
            tracerProvider {
                export { processor }
            }
            error("boom")
        }.also(sdks::track)

        api.tracerProvider.getTracer("test").startSpan("span").end()

        assertEquals(1, processor.endCalls.size)
        val error = handler.userCodeErrors.single()
        assertEquals("Failed to apply OpenTelemetry config, continuing with partial config", error.message)
        assertEquals("boom", error.cause.message)
    }

    @Test
    fun `reports below the resolved log level are dropped`() {
        assertEquals(1, processorErrorsDelivered(logLevel = null))
        assertEquals(0, processorErrorsDelivered(logLevel = SeverityLevel.ERROR))
    }

    @Test
    fun `span limit drops are reported once per span`() {
        val handler = FakeSdkErrorHandler()
        val api = createCompatOpenTelemetry {
            errorHandler(handler)
            tracerProvider {
                spanLimits {
                    attributeCountLimit = 1
                    eventCountLimit = 1
                    linkCountLimit = 1
                    attributeCountPerEventLimit = 1
                    attributeCountPerLinkLimit = 1
                }
            }
        }.also(sdks::track)
        val tracer = api.tracerProvider.getTracer("test")
        val actions = listOf<Span.() -> Unit>(
            { repeat(3) { setStringAttribute("key$it", "value") } },
            { repeat(3) { addEvent("event$it") } },
            { repeat(3) { addLink(FakeSpanContext.VALID) } },
            { addEvent("event") { repeat(3) { setStringAttribute("key$it", "value") } } },
            { addLink(FakeSpanContext.VALID) { repeat(3) { setStringAttribute("key$it", "value") } } },
        )
        tracer.startSpan("within limits").apply {
            setStringAttribute("key", "value")
            addEvent("event")
            addLink(FakeSpanContext.VALID)
        }.end()
        assertEquals(0, handler.apiMisuses.size)
        actions.forEachIndexed { index, action ->
            tracer.startSpan("drop$index").apply(action).end()
            assertEquals(index + 1, handler.apiMisuses.size)
        }
        val span = tracer.startSpan("multiple kinds of drop")
        actions.forEach { it(span) }
        span.end()
        span.end()
        assertEquals(actions.size + 1, handler.apiMisuses.size)
        assertEquals(setOf(SdkErrorSeverity.WARNING), handler.apiMisuses.map { it.severity }.toSet())
    }

    @Test
    fun `log attribute drops are reported once per record`() {
        val handler = FakeSdkErrorHandler()
        val api = createCompatOpenTelemetry {
            errorHandler(handler)
            loggerProvider { logRecordLimits { attributeCountLimit = 1 } }
        }.also(sdks::track)
        val logger = api.loggerProvider.getLogger("test")
        logger.emit("within limits") { setStringAttribute("key", "value") }
        assertEquals(0, handler.apiMisuses.size)
        repeat(2) { record ->
            logger.emit("drop$record") { repeat(3) { setStringAttribute("key$it", "value") } }
            assertEquals(record + 1, handler.apiMisuses.size)
        }
        assertEquals(setOf(SdkErrorSeverity.WARNING), handler.apiMisuses.map { it.severity }.toSet())
    }

    private fun processorErrorsDelivered(logLevel: SeverityLevel?): Int {
        val handler = FakeSdkErrorHandler()
        val api = createCompatOpenTelemetry {
            errorHandler(handler)
            configFile(DeclarativeBehaviorReader { OpenTelemetryBehavior(logLevel = logLevel) }, "otel.yaml")
            tracerProvider {
                export { FakeSpanProcessor(endAction = { throw IllegalStateException("boom") }) }
            }
        }.also(sdks::track)
        api.tracerProvider.getTracer("test").startSpan("span").end()
        return handler.userCodeErrors.count { it.severity == SdkErrorSeverity.WARNING }
    }
}
