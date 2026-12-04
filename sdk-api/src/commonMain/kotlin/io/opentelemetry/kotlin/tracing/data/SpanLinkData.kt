package io.opentelemetry.kotlin.tracing.data

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.ThreadSafe
import io.opentelemetry.kotlin.attributes.AttributeContainer
import io.opentelemetry.kotlin.tracing.SpanContext

/**
 * A read-only representation of a Link
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
public interface SpanLinkData : AttributeContainer {

    /**
     * The span context of the link.
     */
    @ThreadSafe
    public val spanContext: SpanContext

    /**
     * The number of attributes that were dropped because the link's attribute limit was exceeded.
     */
    @ThreadSafe
    public val droppedAttributesCount: Int
}
