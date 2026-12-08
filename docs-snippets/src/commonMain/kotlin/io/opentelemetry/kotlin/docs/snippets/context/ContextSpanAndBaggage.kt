package io.opentelemetry.kotlin.docs.snippets.context

import io.opentelemetry.kotlin.OpenTelemetry
import io.opentelemetry.kotlin.baggage.Baggage
import io.opentelemetry.kotlin.context.Context

// region context-span-and-baggage
fun spanAndBaggage(otel: OpenTelemetry) {
    val span = otel.tracerProvider.getTracer("checkout").startSpan("checkout")
    val baggage = Baggage.create { put("user.tier", "gold") }

    val ctx = Baggage.storeInContext(Context.root().storeSpan(span), baggage)

    println(ctx.span === span) // true
    println(Baggage.fromContext(ctx).getValue("user.tier")) // gold

    // If nothing is stored you get a safe placeholder, never null.
    val empty = Context.root()
    println(empty.span.spanContext.isValid) // false: an invalid, non-recording span
    println(Baggage.fromContext(empty).asMap()) // {}: empty baggage

    // Baggage.clearFromContext() returns a context without any baggage.
    println(Baggage.fromContext(Baggage.clearFromContext(ctx)).asMap()) // {}

    span.end()
}
// end-region
