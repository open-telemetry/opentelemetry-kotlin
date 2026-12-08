package io.opentelemetry.kotlin.config.yaml.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.tracing.SpanLimitsBehavior
import io.opentelemetry.kotlin.config.schema.model.SpanLimits
import io.opentelemetry.kotlin.config.yaml.limitOrWarn
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps the `tracer_provider.limits` section of a declarative config file onto the behavior it
 * supplies. Anything the file omits is left unset. Values the spec disallows are left unset and
 * reported to [sdkErrorHandler].
 */
@OptIn(ExperimentalApi::class)
fun SpanLimits.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): SpanLimitsBehavior = with(sdkErrorHandler) {
    SpanLimitsBehavior(
        attributeCountLimit = limitOrWarn("$KEY.attribute_count_limit", attributeCountLimit),
        attributeValueLengthLimit = limitOrWarn("$KEY.attribute_value_length_limit", attributeValueLengthLimit),
        linkCountLimit = limitOrWarn("$KEY.link_count_limit", linkCountLimit),
        eventCountLimit = limitOrWarn("$KEY.event_count_limit", eventCountLimit),
        attributeCountPerEventLimit = limitOrWarn("$KEY.event_attribute_count_limit", eventAttributeCountLimit),
        attributeCountPerLinkLimit = limitOrWarn("$KEY.link_attribute_count_limit", linkAttributeCountLimit),
    )
}

private const val KEY = "tracer_provider.limits"
