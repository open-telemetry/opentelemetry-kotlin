package io.opentelemetry.kotlin.config.yaml.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.logging.LogRecordLimitsBehavior
import io.opentelemetry.kotlin.config.schema.model.LogRecordLimits
import io.opentelemetry.kotlin.config.yaml.limitOrWarn
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps the `logger_provider.limits` section of a declarative config file onto the behavior it
 * supplies. Anything the file omits is left unset. Values the spec disallows are left unset and
 * reported to [sdkErrorHandler].
 */
@OptIn(ExperimentalApi::class)
fun LogRecordLimits.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): LogRecordLimitsBehavior = with(sdkErrorHandler) {
    LogRecordLimitsBehavior(
        attributeCountLimit = limitOrWarn("$KEY.attribute_count_limit", attributeCountLimit),
        attributeValueLengthLimit = limitOrWarn("$KEY.attribute_value_length_limit", attributeValueLengthLimit),
    )
}

private const val KEY = "logger_provider.limits"
