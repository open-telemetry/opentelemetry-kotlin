package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.aliases.OtelJavaReadableSpan
import io.opentelemetry.kotlin.tracing.model.SpanAdapter

/**
 * Reads the parent of a compat span from the wrapped opentelemetry-java SDK span. The API [Span]
 * does not expose its parent.
 */
internal val Span.parent: SpanContext
    get() = ((this as SpanAdapter).impl as OtelJavaReadableSpan).parentSpanContext.toOtelKotlinSpanContext()
