package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ThreadSafe
import io.opentelemetry.kotlin.attributes.AttributesMutator

/**
 * A span represents a single operation within a trace.
 *
 * https://opentelemetry.io/docs/specs/otel/trace/api/#span
 */
@ExperimentalApi
@ThreadSafe
public interface Span : AttributesMutator, SpanLinkCreator, SpanEventCreator {

    /**
     * The span context that uniquely identifies this span.
     */
    public val spanContext: SpanContext

    /**
     * The parent span context, or an invalid SpanContext if this is a root span.
     */
    public val parent: SpanContext

    /**
     * Returns true if the span is currently recording.
     */
    public fun isRecording(): Boolean

    /**
     * Sets the name of the span. Must be non-empty: a blank name is ignored and reported as API misuse.
     */
    public fun setName(name: String)

    /**
     * Sets the status of the span.
     */
    public fun setStatus(status: StatusData)

    /**
     * Ends the span.
     */
    public fun end()

    /**
     * Ends the span, setting an explicit end-time in nanoseconds. Uses the current time if <= 0.
     */
    public fun end(timestamp: Long)

    public companion object {

        /**
         * Wraps a [SpanContext] in a [Span] that does not record any data. All mutating operations
         * are no-ops and [Span.isRecording] returns false. This is useful for propagating a [SpanContext]
         * (e.g. one extracted from a remote parent) where a [Span] is required.
         *
         * [parent] is reported as the span's parent and defaults to the invalid [SpanContext].
         *
         * This does not require an [io.opentelemetry.kotlin.OpenTelemetry] instance.
         *
         * https://opentelemetry.io/docs/specs/otel/trace/api/#wrapping-a-spancontext-in-a-span
         */
        public fun nonRecording(
            spanContext: SpanContext,
            parent: SpanContext = SpanContext.invalid,
        ): Span = NonRecordingSpan(parent, spanContext)
    }
}
