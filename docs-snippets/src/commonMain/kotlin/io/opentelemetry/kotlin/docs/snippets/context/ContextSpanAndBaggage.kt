package io.opentelemetry.kotlin.docs.snippets.context

import io.opentelemetry.kotlin.OpenTelemetry
import io.opentelemetry.kotlin.baggage.Baggage
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext

// region context-span-and-baggage
fun spanAndBaggage(otel: OpenTelemetry) {
    val span = otel.tracerProvider.getTracer("checkout").startSpan("checkout")
    try {
        val baggage = Baggage.create { put("user.tier", "gold") }

        val ctx = Baggage.storeInContext(Span.storeInContext(Context.root(), span), baggage)

        println(Span.fromContext(ctx) === span) // true
        println(Baggage.fromContext(ctx).getValue("user.tier")) // gold

        // If nothing is stored you get a safe placeholder, never null.
        val empty = Context.root()
        println(SpanContext.fromContext(empty).isValid) // false: an invalid, non-recording span
        println(Baggage.fromContext(empty).asMap()) // {}: empty baggage

        // Baggage.clearFromContext() returns a context without any baggage.
        println(Baggage.fromContext(Baggage.clearFromContext(ctx)).asMap()) // {}
    } finally {
        span.end()
    }
}
// end-region
