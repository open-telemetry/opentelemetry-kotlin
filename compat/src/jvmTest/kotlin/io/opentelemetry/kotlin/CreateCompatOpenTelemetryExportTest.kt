package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.logging.export.FakeLogRecordProcessor
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import org.junit.Test
import kotlin.test.AfterTest
import kotlin.test.assertEquals

@OptIn(ExperimentalApi::class)
internal class CreateCompatOpenTelemetryExportTest {

    private val sdks = SdkTracker()

    @AfterTest
    fun tearDown() = sdks.shutdownAll()

    @Test
    fun `the last export call wins for spans and a warning is reported`() {
        val calls = mutableListOf<String>()
        val handler = FakeSdkErrorHandler()
        val api = createCompatOpenTelemetry {
            errorHandler(handler)
            tracerProvider {
                export { FakeSpanProcessor(endAction = { calls += "first" }) }
                export { FakeSpanProcessor(endAction = { calls += "second" }) }
            }
        }.also(sdks::track)

        api.tracerProvider.getTracer("test").startSpan("span").end()

        assertEquals(listOf("second"), calls)
        assertEquals(listOf("TracerProviderConfigDsl.export"), handler.apiMisuses.map { it.api })
    }

    @Test
    fun `the last export call wins for log records and a warning is reported`() {
        val calls = mutableListOf<String>()
        val handler = FakeSdkErrorHandler()
        val api = createCompatOpenTelemetry {
            errorHandler(handler)
            loggerProvider {
                export { FakeLogRecordProcessor(action = { _, _ -> calls += "first" }) }
                export { FakeLogRecordProcessor(action = { _, _ -> calls += "second" }) }
            }
        }.also(sdks::track)

        api.loggerProvider.getLogger("test").emit("message")

        assertEquals(listOf("second"), calls)
        assertEquals(listOf("LoggerProviderConfigDsl.export"), handler.apiMisuses.map { it.api })
    }

    @Test
    fun `an earlier export call never builds its processor`() {
        var builds = 0
        createCompatOpenTelemetry {
            tracerProvider {
                export {
                    builds++
                    FakeSpanProcessor()
                }
                export { FakeSpanProcessor() }
            }
            loggerProvider {
                export {
                    builds++
                    FakeLogRecordProcessor()
                }
                export { FakeLogRecordProcessor() }
            }
        }.also(sdks::track)

        // A superseded processor that was built would never be shut down.
        assertEquals(0, builds)
    }

    @Test
    fun `a throwing export call is reported and does not stop initialization`() {
        val handler = FakeSdkErrorHandler()
        val api = createCompatOpenTelemetry {
            errorHandler(handler)
            tracerProvider {
                export { error("boom") }
            }
        }.also(sdks::track)

        api.tracerProvider.getTracer("test").startSpan("span").end()

        val error = handler.userCodeErrors.single()
        assertEquals("Failed to create the processor from export(), continuing without it", error.message)
        assertEquals("boom", error.cause.message)
    }
}
