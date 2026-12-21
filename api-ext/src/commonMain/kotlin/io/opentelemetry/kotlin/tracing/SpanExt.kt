package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ThreadSafe
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.safeExceptionAttributes

/**
 * Adds a link to the span that associates it with another [Span].
 */
@ExperimentalApi
@ThreadSafe
public fun Span.addLink(span: Span, attributes: (AttributesMutator.() -> Unit)? = null) {
    addLink(span.spanContext, attributes)
}

/**
 * Wraps the [action] with a span that automatically ends when the [action] completes. This
 * provides an alternative to manually ending spans. [action] must return the span
 * status: return [StatusData.Unset] when the operation succeeds and [StatusData.Error] when it
 * fails. Instrumentation libraries should not return [StatusData.Ok]. It is final and tells
 * backends to ignore errors, so only application code that wants to confirm success should use it.
 *
 * If an exception is thrown it will be added to the span as an event and the status will be
 * set to [StatusData.Error] with a description of the throwable's message, if any. The span is
 * ended and the exception is then rethrown so the caller can react to it.
 */
@ExperimentalApi
public fun Span.wrapOperation(action: () -> StatusData) {
    try {
        setStatus(action())
    } catch (exc: Throwable) {
        val safeAttributes = safeExceptionAttributes(exc)
        @Suppress("DEPRECATION")
        addEvent("exception") {
            safeAttributes.stacktrace?.let { setStringAttribute("exception.stacktrace", it) }
            safeAttributes.message?.let { setStringAttribute("exception.message", it) }
            safeAttributes.type?.let { setStringAttribute("exception.type", it) }
        }
        setStatus(StatusData.Error(safeAttributes.message))
        throw exc
    } finally {
        end()
    }
}
