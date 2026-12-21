package io.opentelemetry.kotlin.docs.snippets.context

import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.runWithContext
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.Tracer

// region context-pitfalls
fun pitfalls(tracer: Tracer) {
    val span = tracer.startSpan("work")

    try {
        // Don't: storeInContext() returns a new context. On its own it doesn't make anything current.
        // Span.storeInContext(Context.current(), span)

        // Don't: attach() without detach() leaves the span current after the work has finished.
        // Span.storeInContext(Context.current(), span).attach()

        // Do: make the span current for exactly as long as the work runs.
        Span.storeInContext(Context.current(), span).runWithContext {
            doWork()
        }
    } finally {
        span.end()
    }
}
// end-region

private fun doWork() = Unit
