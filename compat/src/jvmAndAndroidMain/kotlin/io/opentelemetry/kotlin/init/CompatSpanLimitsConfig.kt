package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaSpanLimits
import io.opentelemetry.kotlin.attributes.DEFAULT_ATTRIBUTE_VALUE_DEPTH_LIMIT
import io.opentelemetry.kotlin.behavior.limitOrUnset

@OptIn(ExperimentalApi::class)
internal class CompatSpanLimitsConfig : SpanLimitsConfigDsl {

    override var attributeCountLimit: Int? = null
    override var attributeValueLengthLimit: Int? = null
    override var attributeValueDepthLimit: Int? = null
    override var linkCountLimit: Int? = null
    override var eventCountLimit: Int? = null
    override var attributeCountPerEventLimit: Int? = null
    override var attributeCountPerLinkLimit: Int? = null

    /**
     * Resolves the effective depth limit for compat span, event, and link attribute writes.
     * `opentelemetry-java`'s [OtelJavaSpanLimits] has no depth-limit hook, so compat enforces
     * this limit in its attribute-writing path.
     */
    fun resolvedAttributeValueDepthLimit(): Int =
        limitOrUnset(attributeValueDepthLimit) ?: DEFAULT_ATTRIBUTE_VALUE_DEPTH_LIMIT

    /**
     * Only the limits that were configured are set, so anything left unset falls back to the Java
     * SDK's own default.
     */
    fun build(): OtelJavaSpanLimits = OtelJavaSpanLimits.builder().apply {
        limitOrUnset(attributeCountLimit)?.let(::setMaxNumberOfAttributes)
        limitOrUnset(attributeValueLengthLimit)?.let(::setMaxAttributeValueLength)
        limitOrUnset(linkCountLimit)?.let(::setMaxNumberOfLinks)
        limitOrUnset(eventCountLimit)?.let(::setMaxNumberOfEvents)
        limitOrUnset(attributeCountPerEventLimit)?.let(::setMaxNumberOfAttributesPerEvent)
        limitOrUnset(attributeCountPerLinkLimit)?.let(::setMaxNumberOfAttributesPerLink)
    }.build()
}
