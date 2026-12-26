package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.TelemetryCloseable
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.logging.export.FakeLogRecordProcessor
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class CreateOpenTelemetryErrorHandlerTest {

    private val sdks = SdkTracker()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `handler configured via the DSL receives errors thrown by user code`() = runTest {
        val handler = FakeSdkErrorHandler()
        val api = createOpenTelemetry {
            errorHandler(handler)
            tracerProvider {
                export { throwingProcessor() }
            }
        }.also(sdks::track)

        val result = tracerCloseable(api).shutdown()

        assertEquals(OperationResultCode.Failure, result)
        val error = handler.userCodeErrors.single()
        assertEquals(SdkErrorSeverity.WARNING, error.severity)
        assertEquals("boom", error.cause.message)
    }

    @Test
    fun `handler is reached when configured after the signal it reports for`() = runTest {
        val handler = FakeSdkErrorHandler()
        val api = createOpenTelemetry {
            tracerProvider {
                export { throwingProcessor() }
            }
            errorHandler(handler)
        }.also(sdks::track)

        tracerCloseable(api).shutdown()

        assertTrue(handler.hasErrors())
    }

    @Test
    fun `errors are discarded when no handler is configured`() = runTest {
        val handler = FakeSdkErrorHandler()
        val api = createOpenTelemetry {
            tracerProvider {
                export { throwingProcessor() }
            }
        }.also(sdks::track)

        // the throwing processor must not surface as an exception to the caller
        assertEquals(OperationResultCode.Failure, tracerCloseable(api).shutdown())
        assertFalse(handler.hasErrors())
    }

    @Test
    fun `handler receives errors thrown by a span processor callback`() = runTest {
        val handler = FakeSdkErrorHandler()
        val api = createOpenTelemetry {
            errorHandler(handler)
            tracerProvider {
                export {
                    FakeSpanProcessor(endAction = { throw IllegalStateException("boom") })
                }
            }
        }.also(sdks::track)

        api.tracerProvider.getTracer("test").startSpan("span").end()

        val error = handler.userCodeErrors.single()
        assertEquals(SdkErrorSeverity.WARNING, error.severity)
        assertEquals("boom", error.cause.message)
    }

    @Test
    fun `handler receives errors thrown by a log record processor callback`() = runTest {
        val handler = FakeSdkErrorHandler()
        val api = createOpenTelemetry {
            errorHandler(handler)
            loggerProvider {
                export {
                    FakeLogRecordProcessor(action = { _, _ -> throw IllegalStateException("boom") })
                }
            }
        }.also(sdks::track)

        api.loggerProvider.getLogger("test").emit("message")

        val error = handler.userCodeErrors.single()
        assertEquals(SdkErrorSeverity.WARNING, error.severity)
        assertEquals("boom", error.cause.message)
    }

    @Test
    fun `handler receives a single warning when a named view matches instruments across meters`() {
        val handler = FakeSdkErrorHandler()
        val api = createOpenTelemetry {
            errorHandler(handler)
            meterProvider {
                view {
                    selector { name = "http.active_requests" }
                    stream { name = "active_requests" }
                }
            }
        }.also(sdks::track)

        api.meterProvider.getMeter("client").createLongUpDownCounter("http.active_requests")
        assertFalse(handler.hasErrors())
        api.meterProvider.getMeter("server").createObservableLongUpDownCounter("http.active_requests")
        assertEquals(1, handler.apiMisuses.size)
        api.meterProvider.getMeter("worker").createObservableLongUpDownCounter("http.active_requests")
        assertEquals(1, handler.apiMisuses.size)

        val warning = handler.apiMisuses.single()
        assertEquals(SdkErrorSeverity.WARNING, warning.severity)
        assertEquals("MeterProviderConfigDsl.view", warning.api)
        assertTrue(warning.message.contains("matches multiple instruments"))
    }

    @Test
    fun `throwing config lambda does not escape and keeps the config applied before it threw`() {
        val handler = FakeSdkErrorHandler()
        val processor = FakeSpanProcessor()
        val api = createOpenTelemetry {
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
    fun `a handler that throws does not escape the SDK`() = runTest {
        val api = createOpenTelemetry {
            errorHandler { throw IllegalStateException("handler boom") }
            tracerProvider {
                export { throwingProcessor() }
            }
        }.also(sdks::track)
        assertEquals(OperationResultCode.Failure, tracerCloseable(api).shutdown())
    }

    private fun throwingProcessor() = FakeSpanProcessor(
        shutdownCode = { throw IllegalStateException("boom") }
    )

    private fun tracerCloseable(api: OpenTelemetry) = api.tracerProvider as TelemetryCloseable
}
