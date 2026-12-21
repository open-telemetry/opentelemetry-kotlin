package io.opentelemetry.kotlin.docs.snippets.propagation

import io.opentelemetry.kotlin.OpenTelemetry
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.propagation.TextMapGetter
import io.opentelemetry.kotlin.propagation.TextMapSetter
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.SpanKind

// region propagation-first-round-trip
fun firstRoundTrip(otel: OpenTelemetry) {
    val span = otel.tracerProvider.getTracer("example")
        .startSpan("call-backend", spanKind = SpanKind.CLIENT)

    try {
        // Sender: write the context into a carrier. Here the carrier is a map of headers.
        val headers = mutableMapOf<String, String>()
        otel.propagator.inject(
            context = Span.storeInContext(Context.current(), span),
            carrier = headers,
            setter = TextMapSetter.forStringMap,
        )
        println(headers) // {traceparent=00-<trace-id>-<span-id>-03}

        // Receiver: read the context back out of the carrier.
        val received = otel.propagator.extract(
            context = Context.root(),
            carrier = headers,
            getter = TextMapGetter.forStringMap,
        )
        val remoteParent = SpanContext.fromContext(received)
        println(remoteParent.traceId == span.spanContext.traceId) // true
        println(remoteParent.isRemote) // true
    } finally {
        span.end()
    }
}
// end-region
