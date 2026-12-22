package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.behavior.OpenTelemetryBehavior
import io.opentelemetry.kotlin.behavior.SeverityLevel
import io.opentelemetry.kotlin.config.DeclarativeBehaviorReader
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.logging.export.FakeLogRecordProcessor
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import org.junit.Test
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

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
    fun `throwing logger configurator falls back to default config`() {
        val handler = FakeSdkErrorHandler()
        var calls = 0
        var emitted = 0

        val api = createCompatOpenTelemetry {
            errorHandler(handler)
            loggerProvider {
                loggerConfigurator {
                    calls++
                    error("boom")
                }
                export {
                    FakeLogRecordProcessor(
                        action = { _, _ -> emitted++ },
                    )
                }
            }
        }.also(sdks::track)

        val provider = api.loggerProvider
        val logger = provider.getLogger("app")

        assertTrue(logger.enabled())

        logger.emit("hello")
        assertEquals(1, emitted)

        assertSame(logger, provider.getLogger("app"))
        assertEquals(1, calls)

        val error = handler.userCodeErrors.single()
        assertEquals(
            "Failed to compute logger config, using default",
            error.message,
        )
        assertEquals("boom", error.cause.message)

        provider.getLogger("other")

        assertEquals(2, calls)
        assertEquals(2, handler.userCodeErrors.size)
    }

    @Test
    fun `throwing tracer configurator falls back to default config`() {
        val handler = FakeSdkErrorHandler()
        val processor = FakeSpanProcessor()
        var calls = 0

        val api = createCompatOpenTelemetry {
            errorHandler(handler)
            tracerProvider {
                tracerConfigurator {
                    calls++
                    error("boom")
                }
                export { processor }
            }
        }.also(sdks::track)

        val provider = api.tracerProvider
        val tracer = provider.getTracer("app")

        val span = tracer.startSpan("test-span")
        assertTrue(span.isRecording())
        span.end()

        assertEquals(1, processor.endCalls.size)
        assertSame(tracer, provider.getTracer("app"))
        assertEquals(1, calls)

        val error = handler.userCodeErrors.single()
        assertEquals(
            "Failed to compute tracer config, using default",
            error.message,
        )
        assertEquals("boom", error.cause.message)

        provider.getTracer("other")

        assertEquals(2, calls)
        assertEquals(2, handler.userCodeErrors.size)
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
