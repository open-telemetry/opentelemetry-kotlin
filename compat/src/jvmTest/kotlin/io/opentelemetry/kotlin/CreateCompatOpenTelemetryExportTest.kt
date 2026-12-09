package io.opentelemetry.kotlin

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
    fun `each export call adds a span processor and they run in the order added`() {
        val calls = mutableListOf<String>()
        val api = createCompatOpenTelemetry {
            tracerProvider {
                export { FakeSpanProcessor(endAction = { calls += "first" }) }
                export { FakeSpanProcessor(endAction = { calls += "second" }) }
            }
        }.also(sdks::track)

        api.tracerProvider.getTracer("test").startSpan("span").end()

        assertEquals(listOf("first", "second"), calls)
    }

    @Test
    fun `each export call adds a log record processor and they run in the order added`() {
        val calls = mutableListOf<String>()
        val api = createCompatOpenTelemetry {
            loggerProvider {
                export { FakeLogRecordProcessor(action = { _, _ -> calls += "first" }) }
                export { FakeLogRecordProcessor(action = { _, _ -> calls += "second" }) }
            }
        }.also(sdks::track)

        api.loggerProvider.getLogger("test").emit("message")

        assertEquals(listOf("first", "second"), calls)
    }
}
