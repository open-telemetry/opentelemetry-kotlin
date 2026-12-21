package io.opentelemetry.kotlin.tracing.data

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ThreadSafe
import io.opentelemetry.kotlin.attributes.AttributeContainer

/**
 * A read-only representation of a span event
 */
@ExperimentalApi
@Deprecated("Span events are deprecated. Use log records with an event name instead.")
public interface SpanEventData : AttributeContainer {

    /**
     * The name of the event
     */
    @ThreadSafe
    public val name: String

    /**
     * The timestamp of the event in nanoseconds
     */
    @ThreadSafe
    public val timestamp: Long

    /**
     * The number of attributes that were dropped because the event's attribute limit was exceeded.
     */
    @ThreadSafe
    public val droppedAttributesCount: Int
}
