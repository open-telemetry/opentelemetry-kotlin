package io.opentelemetry.kotlin.docs.snippets.context

import io.opentelemetry.kotlin.OpenTelemetry
import io.opentelemetry.kotlin.baggage.Baggage
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext

// region context-span-and-baggage
fun spanAndBaggage(otel: OpenTelemetry) {
    val span = otel.tracerProvider.getTracer("checkout").startSpan("checkout")
    val baggage = Baggage.create { put("user.tier", "gold") }

    val ctx = Span.storeInContext(Context.root(), span)
        .storeBaggage(baggage)

    println(Span.fromContext(ctx) === span) // true
    println(ctx.baggage.getValue("user.tier")) // gold

    // If nothing is stored you get a safe placeholder, never null.
    val empty = Context.root()
    println(SpanContext.fromContext(empty).isValid) // false: an invalid, non-recording span
    println(empty.baggage.asMap()) // {}: empty baggage

    // clearBaggage() returns a context without any baggage.
    println(ctx.clearBaggage().baggage.asMap()) // {}

    span.end()
}
// end-region
