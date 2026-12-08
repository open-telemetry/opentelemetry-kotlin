package io.opentelemetry.kotlin.tracing.model

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext

/**
 * A writable representation of a [io.opentelemetry.kotlin.tracing.Span] that can be modified.
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
public interface ReadWriteSpan : Span, ReadableSpan {
    override var spanContext: SpanContext

    /**
     * The [Span] that the span creation API returned (or will return) to the caller.
     *
     * A [ReadWriteSpan] passed to a processor is not necessarily the object the caller holds. Use this
     * property to compare against the caller's span, or to use it as a map key.
     *
     * Implementations must return a span equal to the caller's. Implementations that own the span state, such
     * as the SDK, return the identical instance. Implementations that wrap a span from another SDK might return
     * an equal wrapper. The default returns `this`, which is only correct for implementations that are
     * themselves the returned span.
     */
    public val createdSpan: Span
        get() = this
}
