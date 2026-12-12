package io.opentelemetry.kotlin.config.dsl.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.BehaviorSupplier
import io.opentelemetry.kotlin.behavior.limitOrUnset
import io.opentelemetry.kotlin.behavior.tracing.SpanLimitsBehavior
import io.opentelemetry.kotlin.init.SpanLimitsConfigDsl

/**
 * Captures the span limits configured programmatically, and maps them onto a behavior.
 */
@OptIn(ExperimentalApi::class)
class SpanLimitsConfigDslImpl : SpanLimitsConfigDsl, BehaviorSupplier<SpanLimitsBehavior> {

    override var attributeCountLimit: Int? = null
    override var attributeValueLengthLimit: Int? = null
    override var attributeValueDepthLimit: Int? = null
    override var linkCountLimit: Int? = null
    override var eventCountLimit: Int? = null
    override var attributeCountPerEventLimit: Int? = null
    override var attributeCountPerLinkLimit: Int? = null

    override fun toBehavior(): SpanLimitsBehavior = SpanLimitsBehavior(
        attributeCountLimit = limitOrUnset(attributeCountLimit),
        attributeValueLengthLimit = limitOrUnset(attributeValueLengthLimit),
        attributeValueDepthLimit = limitOrUnset(attributeValueDepthLimit),
        linkCountLimit = limitOrUnset(linkCountLimit),
        eventCountLimit = limitOrUnset(eventCountLimit),
        attributeCountPerEventLimit = limitOrUnset(attributeCountPerEventLimit),
        attributeCountPerLinkLimit = limitOrUnset(attributeCountPerLinkLimit),
    )
}
