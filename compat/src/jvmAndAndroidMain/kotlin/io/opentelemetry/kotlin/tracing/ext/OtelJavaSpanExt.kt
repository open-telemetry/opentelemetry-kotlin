package io.opentelemetry.kotlin.tracing.ext

import io.opentelemetry.kotlin.aliases.OtelJavaReadableSpan
import io.opentelemetry.kotlin.aliases.OtelJavaSpan
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.model.OtelJavaSpanAdapter
import io.opentelemetry.kotlin.tracing.model.SpanAdapter
import io.opentelemetry.kotlin.tracing.toOtelKotlinSpanContext

/**
 * Reports to the process-wide error handler. A span found in a Java context has no Kotlin SDK of its
 * own to report to.
 */
private val processSdkErrorHandler = SdkErrorHandler(::reportError)

/**
 * Exposes a span found in an opentelemetry-java context to Kotlin.
 *
 * A Kotlin span that was stored in the Java context is returned as it is. A local span with a valid
 * span context, such as one that Java code or a Java agent started and made current, is wrapped so
 * that Kotlin calls reach it and [Span.isRecording] matches it. A remote or invalid span context
 * becomes a non-recording span, as there is no span to write to.
 */
internal fun OtelJavaSpan?.toOtelKotlinSpan(): Span {
    if (this == null) {
        return Span.nonRecording(SpanContext.invalid)
    }
    if (this is OtelJavaSpanAdapter) {
        return span
    }
    val javaSpanContext = spanContext
    if (!javaSpanContext.isValid || javaSpanContext.isRemote) {
        return Span.nonRecording(javaSpanContext.toOtelKotlinSpanContext())
    }
    val readable = this as? OtelJavaReadableSpan
    return SpanAdapter(
        impl = this,
        parent = readable?.parentSpanContext?.toOtelKotlinSpanContext() ?: SpanContext.invalid,
        spanKind = readable?.kind?.toOtelKotlinSpanKind() ?: SpanKind.INTERNAL,
        sdkErrorHandler = processSdkErrorHandler,
    )
}
