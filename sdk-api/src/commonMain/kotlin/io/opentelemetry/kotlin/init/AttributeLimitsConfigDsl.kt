package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted

/**
 * Defines limits on the capture of attributes.
 *
 * https://opentelemetry.io/docs/specs/otel/common/#attribute-limits
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
@ConfigDsl
public interface AttributeLimitsConfigDsl {

    /**
     * The maximum number of attributes
     */
    public var attributeCountLimit: Int?

    /**
     * The maximum length of an attribute value
     */
    public var attributeValueLengthLimit: Int?
}
