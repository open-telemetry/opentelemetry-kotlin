package io.opentelemetry.kotlin.benchmark.fixtures.tracing

import io.opentelemetry.kotlin.OpenTelemetry
import io.opentelemetry.kotlin.benchmark.fixtures.BenchmarkFixture

class AddSpanEventFixture(
    otel: OpenTelemetry
) : BenchmarkFixture {

    private val tracer = otel.tracerProvider.getTracer("test")
    private val span = tracer.startSpan("new_span")

    override fun execute() {
        @Suppress("DEPRECATION")
        span.addEvent("my_event") {
            setStringAttribute("key", "value")
        }
    }
}
