package io.opentelemetry.kotlin.docs.snippets.context

import io.opentelemetry.kotlin.OpenTelemetry
import io.opentelemetry.kotlin.baggage.createBaggage
import io.opentelemetry.kotlin.context.Context

// region context-span-and-baggage
fun spanAndBaggage(otel: OpenTelemetry) {
    val span = otel.tracerProvider.getTracer("checkout").startSpan("checkout")
    val baggage = createBaggage { put("user.tier", "gold") }

    val ctx = Context.root()
        .storeSpan(span)
        .storeBaggage(baggage)

    println(ctx.span === span) // true
    println(ctx.baggage.getValue("user.tier")) // gold

    // If nothing is stored you get a safe placeholder, never null.
    val empty = Context.root()
    println(empty.span.spanContext.isValid) // false: an invalid, non-recording span
    println(empty.baggage.asMap()) // {}: empty baggage

    // clearBaggage() returns a context without any baggage.
    println(ctx.clearBaggage().baggage.asMap()) // {}

    span.end()
}
// end-region
