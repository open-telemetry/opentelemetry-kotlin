package io.opentelemetry.kotlin.benchmark.fixtures.tracing

import io.opentelemetry.kotlin.OpenTelemetry
import io.opentelemetry.kotlin.benchmark.fixtures.BenchmarkFixture
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.tracing.SpanKind

class ComplexSpanCreationFixture(
    private val otel: OpenTelemetry
) : BenchmarkFixture {

    private val tracer = otel.tracerProvider.getTracer("test")
    private val other = tracer.startSpan("other")

    override fun execute() {
        val span = tracer.startSpan(
            "new_span",
            Context.root(),
            SpanKind.CLIENT,
            0
        ) {
            repeat(100) { k ->
                setStringAttribute("key_$k", "value")
                addLink(other.spanContext) {
                    setStringAttribute("link_$k", "value")
                }
            }
        }
        repeat(100) { k ->
            @Suppress("DEPRECATION")
            span.addEvent("my_event_$k") {
                setBooleanAttribute("event", true)
            }
        }
    }
}
