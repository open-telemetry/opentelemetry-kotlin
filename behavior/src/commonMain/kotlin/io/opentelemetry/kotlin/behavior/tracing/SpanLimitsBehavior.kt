package io.opentelemetry.kotlin.behavior.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.Behavior

/**
 * Limits on span data capture. A `null` limit is left to whatever default the SDK being configured
 * already applies.
 *
 * https://opentelemetry.io/docs/specs/otel/trace/sdk/#span-limits
 */
@OptIn(ExperimentalApi::class)
data class SpanLimitsBehavior(

    /**
     * Maximum number of attributes that may be recorded on a span.
     */
    val attributeCountLimit: Int? = null,

    /**
     * Maximum length of a recorded attribute value.
     */
    val attributeValueLengthLimit: Int? = null,

    /**
     * Maximum nesting depth of a recorded complex attribute value.
     */
    val attributeValueDepthLimit: Int? = null,

    /**
     * Maximum number of links that may be recorded on a span.
     */
    val linkCountLimit: Int? = null,

    /**
     * Maximum number of events that may be recorded on a span.
     */
    val eventCountLimit: Int? = null,

    /**
     * Maximum number of attributes that may be recorded on a single event.
     */
    val attributeCountPerEventLimit: Int? = null,

    /**
     * Maximum number of attributes that may be recorded on a single link.
     */
    val attributeCountPerLinkLimit: Int? = null,
) : Behavior<SpanLimitsBehavior> {

    override fun mergeWith(higher: SpanLimitsBehavior): SpanLimitsBehavior = copy(
        attributeCountLimit = higher.attributeCountLimit ?: attributeCountLimit,
        attributeValueLengthLimit = higher.attributeValueLengthLimit ?: attributeValueLengthLimit,
        attributeValueDepthLimit = higher.attributeValueDepthLimit ?: attributeValueDepthLimit,
        linkCountLimit = higher.linkCountLimit ?: linkCountLimit,
        eventCountLimit = higher.eventCountLimit ?: eventCountLimit,
        attributeCountPerEventLimit = higher.attributeCountPerEventLimit ?: attributeCountPerEventLimit,
        attributeCountPerLinkLimit = higher.attributeCountPerLinkLimit ?: attributeCountPerLinkLimit,
    )
}
