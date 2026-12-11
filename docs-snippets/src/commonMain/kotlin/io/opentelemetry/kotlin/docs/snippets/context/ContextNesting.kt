package io.opentelemetry.kotlin.docs.snippets.context

import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.runWithContext
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.Tracer

// region context-nesting
fun nesting(tracer: Tracer) {
    val parent = tracer.startSpan("parent")
    Span.storeInContext(Context.current(), parent).runWithContext {
        // startSpan() reads Context.current(), so "child" is a child of "parent".
        val child = tracer.startSpan("child")
        Span.storeInContext(Context.current(), child).runWithContext {
            tracer.startSpan("grandchild").end() // a child of "child"
        }
        child.end()
        // "parent" is the current span again here.
    }
    parent.end()
}
// end-region
