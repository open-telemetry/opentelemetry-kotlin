package io.opentelemetry.kotlin.docs.snippets.tracing

import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.runWithContext
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.Tracer

// region tracing-nesting
fun placeOrder(tracer: Tracer) {
    val order = tracer.startSpan("place-order")
    try {
        val ctx = Span.storeInContext(Context.current(), order)

        // Spans started while "place-order" is in the current context are its children.
        ctx.runWithContext {
            tracer.startSpan("reserve-stock").end()
        }

        // Or pass the parent explicitly, e.g. from a callback that runs on another thread.
        tracer.startSpan("send-receipt", parentContext = ctx).end()
    } finally {
        order.end()
    }
}
// end-region
