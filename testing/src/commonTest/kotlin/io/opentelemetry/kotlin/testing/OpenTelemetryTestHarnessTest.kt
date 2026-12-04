package io.opentelemetry.kotlin.testing

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

internal class OpenTelemetryTestHarnessTest {

    @Test
    fun testAwaitSpans() = runHarnessTest { harness ->
        val tracer = harness.openTelemetry.tracerProvider.getTracer("test")
        tracer.startSpan("first").end()
        tracer.startSpan("second").end()

        val spans = harness.awaitSpans(2)
        assertEquals(setOf("first", "second"), spans.map { it.name }.toSet())
    }

    @Test
    fun testAwaitLogs() = runHarnessTest { harness ->
        harness.openTelemetry.loggerProvider.getLogger("test").emit("hello")

        val logs = harness.awaitLogs(1)
        assertEquals("hello", logs.single().body)
    }

    @Test
    fun testReset() = runHarnessTest { harness ->
        harness.openTelemetry.tracerProvider.getTracer("test").startSpan("span").end()
        harness.openTelemetry.loggerProvider.getLogger("test").emit("log")
        val spans = harness.awaitSpans(1)
        val logs = harness.awaitLogs(1)

        harness.reset()

        assertTrue(harness.spans.isEmpty())
        assertTrue(harness.logs.isEmpty())
        assertEquals(1, spans.size)
        assertEquals(1, logs.size)
    }

    @Test
    fun testAwaitReturnsSnapshotOnTimeout() = runHarnessTest { harness ->
        harness.openTelemetry.tracerProvider.getTracer("test").startSpan("span").end()
        harness.awaitSpans(1)

        assertEquals(1, harness.awaitSpans(2, 100.milliseconds).size)
        assertTrue(harness.awaitLogs(1, 100.milliseconds).isEmpty())
    }

    // Shut down inside runTest: asynchronous @AfterTest hooks are not awaited on JS.
    private fun runHarnessTest(block: suspend (OpenTelemetryTestHarness) -> Unit): TestResult = runTest {
        val harness = createOpenTelemetryTestHarness()
        try {
            block(harness)
        } finally {
            withContext(NonCancellable) {
                harness.openTelemetry.shutdown()
            }
        }
    }
}
