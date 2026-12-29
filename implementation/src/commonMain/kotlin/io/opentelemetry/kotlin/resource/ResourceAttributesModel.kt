package io.opentelemetry.kotlin.resource

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.attributes.NO_ATTRIBUTE_LIMIT
import io.opentelemetry.kotlin.attributes.toAttributeValues
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError

/**
 * Converts a raw map of resource attributes into an [AttributesModel] with no attribute limit.
 *
 * Building the model directly from a map bypasses the key validation in [AttributesModel], so
 * attributes with an empty key, which the spec does not allow, are removed here. Removing them is
 * reported as an [SdkError.ApiMisuse] for [api], at most once per call and therefore once per
 * resource.
 */
internal fun Map<String, Any>.toResourceAttributesModel(api: String): AttributesModel {
    val valid = filterKeys { it.isNotEmpty() }
    if (valid.size != size) {
        reportError(
            SdkError.ApiMisuse(
                api,
                "Resource attribute keys must not be empty, dropped an attribute with an empty key.",
                SdkErrorSeverity.WARNING,
            )
        )
    }
    return AttributesModel(
        attributeLimit = NO_ATTRIBUTE_LIMIT,
        attrs = valid.toAttributeValues().toMutableMap(),
    )
}
