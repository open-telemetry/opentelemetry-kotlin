package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ThreadSafe

/**
 * Represents the state of a Span that must be serialized & propagated along a distributed context.
 * This consists of a trace ID (a 16-byte array with at least one non-zero byte) and a span ID
 * (an 8-byte array with at least one non-zero byte).
 *
 * Use [SpanContext.create] to create a [SpanContext], or [SpanContext.invalid] for the invalid
 * [SpanContext].
 *
 * https://opentelemetry.io/docs/specs/otel/trace/api/#spancontext
 *
 * The trace ID and span ID formats are defined by the W3C Trace Context specification:
 * https://www.w3.org/TR/trace-context/#trace-id and https://www.w3.org/TR/trace-context/#parent-id
 */
@ThreadSafe
@ExperimentalApi
public interface SpanContext {

    /**
     * Hexadecimal representation of trace ID.
     */
    @ThreadSafe
    public val traceId: String

    /**
     * Gets the trace ID as a byte array.
     */
    @ThreadSafe
    public val traceIdBytes: ByteArray

    /**
     * Hexadecimal representation of span ID.
     */
    @ThreadSafe
    public val spanId: String

    /**
     * Gets the span ID as a byte array.
     */
    @ThreadSafe
    public val spanIdBytes: ByteArray

    /**
     * Contains details about the trace.
     */
    @ThreadSafe
    public val traceFlags: TraceFlags

    /**
     * True if the trace is sampled. Shorthand for [TraceFlags.isSampled] on [traceFlags].
     */
    @ThreadSafe
    public val isSampled: Boolean
        get() = traceFlags.isSampled

    /**
     * True if the SpanContext has a valid trace ID and span ID.
     */
    @ThreadSafe
    public val isValid: Boolean

    /**
     * True if the SpanContext was propagated from a remote parent.
     */
    @ThreadSafe
    public val isRemote: Boolean

    /**
     * Contains state about the trace.
     */
    @ThreadSafe
    public val traceState: TraceState

    public companion object {

        /**
         * The invalid [SpanContext], which has all-zero IDs.
         *
         * This does not require an [io.opentelemetry.kotlin.OpenTelemetry] instance.
         *
         * https://opentelemetry.io/docs/specs/otel/trace/api/#spancontext
         */
        @ExperimentalApi
        public val invalid: SpanContext
            get() = invalidSpanContext()

        /**
         * Creates a [SpanContext] from hex-encoded IDs. Optional properties are configured inside
         * the [action] DSL block.
         *
         * [traceId] must be 32 lowercase hex characters and [spanId] must be 16 lowercase hex
         * characters, as defined by the W3C Trace Context specification:
         * https://www.w3.org/TR/trace-context/#trace-id and
         * https://www.w3.org/TR/trace-context/#parent-id
         *
         * An ID that is not valid hex of the correct length, or that is all zeros, is replaced with
         * all zeros, which makes the [SpanContext] invalid. If [action] throws, [invalid] is
         * returned.
         *
         * This does not require an [io.opentelemetry.kotlin.OpenTelemetry] instance.
         *
         * https://opentelemetry.io/docs/specs/otel/trace/api/#spancontext
         */
        @ExperimentalApi
        public fun create(
            traceId: String,
            spanId: String,
            action: (SpanContextCreationAction.() -> Unit)? = null,
        ): SpanContext = createSpanContextImpl(traceId, spanId, action)

        /**
         * Creates a [SpanContext] from ID bytes. Optional properties are configured inside the
         * [action] DSL block.
         *
         * [traceIdBytes] must be 16 bytes and [spanIdBytes] must be 8 bytes, as defined by the W3C
         * Trace Context specification:
         * https://www.w3.org/TR/trace-context/#trace-id and
         * https://www.w3.org/TR/trace-context/#parent-id
         *
         * An ID that is not the correct length, or that is all zeros, is replaced with all zeros,
         * which makes the [SpanContext] invalid. If [action] throws, [invalid] is returned and the
         * exception is reported.
         *
         * This does not require an [io.opentelemetry.kotlin.OpenTelemetry] instance.
         *
         * https://opentelemetry.io/docs/specs/otel/trace/api/#spancontext
         */
        @ExperimentalApi
        public fun create(
            traceIdBytes: ByteArray,
            spanIdBytes: ByteArray,
            action: (SpanContextCreationAction.() -> Unit)? = null,
        ): SpanContext = createSpanContextImpl(traceIdBytes, spanIdBytes, action)
    }
}
