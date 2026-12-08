package io.opentelemetry.kotlin.docs.snippets.tracing

import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.Tracer

// region tracing-span-type
fun fetchUser(tracer: Tracer) {
    // The span follows the semantic conventions for an HTTP client request.
    val span = tracer.startSpan(
        "GET",
        spanKind = SpanKind.CLIENT,
        spanType = "http.client.request",
    )
    span.end()
}
// end-region
