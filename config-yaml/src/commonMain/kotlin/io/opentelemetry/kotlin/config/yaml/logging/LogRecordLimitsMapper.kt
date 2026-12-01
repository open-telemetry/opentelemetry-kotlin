package io.opentelemetry.kotlin.config.yaml.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.limitOrUnset
import io.opentelemetry.kotlin.behavior.logging.LogRecordLimitsBehavior
import io.opentelemetry.kotlin.config.schema.model.LogRecordLimits

/**
 * Maps the `logger_provider.limits` section of a declarative config file onto the behavior it
 * supplies. Anything the file omits, or sets to a value the spec disallows, is left unset.
 */
@OptIn(ExperimentalApi::class)
fun LogRecordLimits.toBehavior(): LogRecordLimitsBehavior = LogRecordLimitsBehavior(
    attributeCountLimit = limitOrUnset(attributeCountLimit),
    attributeValueLengthLimit = limitOrUnset(attributeValueLengthLimit),
    attributeValueDepthLimit = limitOrUnset(attributeValueDepthLimit),
)
