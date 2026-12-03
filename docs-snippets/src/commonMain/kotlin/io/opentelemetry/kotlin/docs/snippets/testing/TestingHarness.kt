package io.opentelemetry.kotlin.docs.snippets.testing

import io.opentelemetry.kotlin.testing.createOpenTelemetryTestHarness
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

// region testing-harness
suspend fun recordsSpan() {
    val harness = createOpenTelemetryTestHarness()
    try {
        harness.openTelemetry.tracerProvider.getTracer("test").startSpan("hello").end()

        val spans = harness.awaitSpans(1)
        check(spans.single().name == "hello")
    } finally {
        withContext(NonCancellable) {
            harness.openTelemetry.shutdown()
        }
    }
}
// end-region
