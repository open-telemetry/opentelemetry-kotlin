package io.opentelemetry.kotlin.config.yaml

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.AttributeLimitsBehavior
import io.opentelemetry.kotlin.config.schema.model.AttributeLimits
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps the top-level `attribute_limits` section of a declarative config file onto the behavior it
 * supplies. Anything the file omits is left unset. Values the spec disallows are left unset and
 * reported to [sdkErrorHandler].
 */
@OptIn(ExperimentalApi::class)
fun AttributeLimits.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): AttributeLimitsBehavior = with(sdkErrorHandler) {
    AttributeLimitsBehavior(
        attributeCountLimit = limitOrWarn("$KEY.attribute_count_limit", attributeCountLimit),
        attributeValueLengthLimit = limitOrWarn("$KEY.attribute_value_length_limit", attributeValueLengthLimit),
    )
}

private const val KEY = "attribute_limits"
