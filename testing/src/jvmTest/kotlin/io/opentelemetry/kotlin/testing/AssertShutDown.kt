package io.opentelemetry.kotlin.testing

import kotlin.test.assertFalse

internal fun assertShutDown(harness: OpenTelemetryTestHarness) {
    val span = harness.openTelemetry.tracerProvider.getTracer("test").startSpan("after-shutdown")
    assertFalse(span.isRecording(), "The harness should be shut down")
}
