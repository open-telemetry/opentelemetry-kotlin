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
}
