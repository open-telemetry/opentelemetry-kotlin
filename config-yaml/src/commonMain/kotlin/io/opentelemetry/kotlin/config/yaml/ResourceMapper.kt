package io.opentelemetry.kotlin.config.yaml

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.ResourceBehavior
import io.opentelemetry.kotlin.behavior.ResourceDetectionBehavior
import io.opentelemetry.kotlin.config.schema.model.AttributeNameValue
import io.opentelemetry.kotlin.config.schema.model.AttributeType
import io.opentelemetry.kotlin.config.schema.model.ExperimentalResourceDetection
import io.opentelemetry.kotlin.config.schema.model.ExperimentalResourceDetector
import io.opentelemetry.kotlin.config.schema.model.Resource
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.propagation.utils.parseResourceAttributes

/**
 * Maps the `resource` section of a declarative config file onto the behavior it supplies.
 *
 * `attributes` entries take precedence over `attributes_list` entries for the same key.
 * Invalid `attributes_list` values cause the entire field to be discarded and an error to be
 * reported through [sdkErrorHandler]. Invalid typed entries inside `attributes[]` are skipped
 * individually and reported as errors.
 */
@OptIn(ExperimentalApi::class)
fun Resource.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): ResourceBehavior = toBehavior(sdkErrorHandler, detectorNamesOverride = null)

@OptIn(ExperimentalApi::class)
internal fun Resource.toBehavior(
    sdkErrorHandler: SdkErrorHandler,
    detectorNamesOverride: List<String>?,
): ResourceBehavior {
    // Parse attributes_list first (lower priority). Discard the whole field on parse failure.
    val listAttributes: Map<String, Any> = attributesList?.let { raw ->
        parseResourceAttributes(raw) ?: run {
            sdkErrorHandler.reportAttributesListError(
                "Invalid attributes_list value \"$raw\". " +
                    "The entire attributes_list value is discarded.",
            )
            emptyMap()
        }
    } ?: emptyMap()

    // Parse typed attributes[] entries (higher priority). Skip individual invalid entries.
    val typedAttributes: Map<String, Any> = attributes
        ?.mapNotNull { entry -> entry.toAttribute(sdkErrorHandler) }
        ?.toMap()
        ?: emptyMap()

    // Merge: typed attributes override list attributes for the same key.
    val merged: Map<String, Any>? = (listAttributes + typedAttributes).takeIf { it.isNotEmpty() }

    return ResourceBehavior(
        schemaUrl = schemaUrl,
        attributes = merged,
        detection = detectionDevelopment?.toBehavior(sdkErrorHandler, detectorNamesOverride),
    )
}

@OptIn(ExperimentalApi::class)
private fun ExperimentalResourceDetection.toBehavior(
    sdkErrorHandler: SdkErrorHandler,
    detectorNamesOverride: List<String>?,
): ResourceDetectionBehavior = ResourceDetectionBehavior(
    includedAttributes = attributes?.included,
    excludedAttributes = attributes?.excluded,
    detectorNames = detectorNamesOverride
        ?: detectors?.mapNotNull { it.toDetectorName(sdkErrorHandler) }
        ?: emptyList(),
)

private fun ExperimentalResourceDetector.toDetectorName(
    sdkErrorHandler: SdkErrorHandler,
): String? {
    val configured = listOfNotNull(
        container?.let { "container" },
        host?.let { "host" },
        process?.let { "process" },
        service?.let { "service" },
    )
    return when {
        configured.isEmpty() -> {
            sdkErrorHandler.reportDetectionError(
                "Resource detector entry is empty or unsupported; ignoring entry."
            )
            null
        }
        configured.size > 1 -> {
            sdkErrorHandler.reportDetectionError(
                "Resource detector entry configures multiple detectors (${configured.joinToString()}); ignoring entry."
            )
            null
        }
        else -> {
            configured.single()
        }
    }
}

/**
 * Converts a single typed `AttributeNameValue` entry into a `Pair<String, Any>` ready to be
 * inserted into the resource attribute map.
 *
 * Returns `null` and reports an error when:
 * - the attribute name is empty, or
 * - the attribute value is null, or
 * - the value cannot be coerced to the declared type.
 */
private fun AttributeNameValue.toAttribute(
    sdkErrorHandler: SdkErrorHandler,
): Pair<String, Any>? {
    if (name.isEmpty()) {
        sdkErrorHandler.reportAttributeEntryError(
            "Attribute entry with empty name is invalid and will be ignored."
        )
        return null
    }
    val rawValue = value ?: return null // spec: null value means ignore the entry

    val effectiveType = type ?: AttributeType.STRING
    val coerced = coerceValue(rawValue, effectiveType)
    if (coerced == null) {
        sdkErrorHandler.reportAttributeEntryError(
            "Attribute \"$name\" declares type $effectiveType but the value " +
                "\"$rawValue\" cannot be converted to that type. The entry is ignored."
        )
        return null
    }
    return name to coerced
}

/**
 * Attempts to coerce [rawValue] (which may be a String, Number, Boolean, or List as produced by
 * the YAML deserializer) to the declared [type].
 *
 * Returns `null` when the coercion is not possible.
 */
private fun coerceValue(rawValue: Any, type: AttributeType): Any? = when (type) {
    AttributeType.STRING -> rawValue.toString()
    AttributeType.BOOL -> when (rawValue) {
        is Boolean -> rawValue
        is String -> rawValue.toBooleanStrictOrNull()
        else -> null
    }
    AttributeType.INT -> when (rawValue) {
        is Int -> rawValue.toLong()
        is Long -> rawValue
        is Number -> rawValue.toLong()
        is String -> rawValue.toLongOrNull()
        else -> null
    }
    AttributeType.DOUBLE -> when (rawValue) {
        is Double -> rawValue
        is Float -> rawValue.toDouble()
        is Number -> rawValue.toDouble()
        is String -> rawValue.toDoubleOrNull()
        else -> null
    }
    AttributeType.STRING_ARRAY -> coerceList(rawValue) { it.toString() }
    AttributeType.BOOL_ARRAY -> coerceList(rawValue) {
        when (it) {
            is Boolean -> it
            is String -> it.toBooleanStrictOrNull()
            else -> null
        }
    }
    AttributeType.INT_ARRAY -> coerceList(rawValue) {
        when (it) {
            is Int -> it.toLong()
            is Long -> it
            is Number -> it.toLong()
            is String -> it.toLongOrNull()
            else -> null
        }
    }
    AttributeType.DOUBLE_ARRAY -> coerceList(rawValue) {
        when (it) {
            is Double -> it
            is Float -> it.toDouble()
            is Number -> it.toDouble()
            is String -> it.toDoubleOrNull()
            else -> null
        }
    }
}

/**
 * Coerces [rawValue] to a `List<T>`, applying [transform] to each element.
 * Returns `null` if [rawValue] is not a list or if any element cannot be transformed.
 */
private fun <T : Any> coerceList(rawValue: Any, transform: (Any) -> T?): List<T>? {
    val list = rawValue as? List<*> ?: return null
    return list.mapNotNull { item ->
        if (item == null) {
            return null
        }
        transform(item) ?: return null
    }
}

private fun SdkErrorHandler.reportAttributesListError(message: String) {
    onError(
        SdkError.ApiMisuse(
            api = "resource.attributes_list",
            message = message,
            severity = SdkErrorSeverity.WARNING,
        )
    )
}

private fun SdkErrorHandler.reportAttributeEntryError(message: String) {
    onError(
        SdkError.ApiMisuse(
            api = "resource.attributes",
            message = message,
            severity = SdkErrorSeverity.WARNING,
        )
    )
}

internal fun SdkErrorHandler.reportDetectionError(message: String) {
    runCatching {
        onError(
            SdkError.ApiMisuse(
                api = "resource.detection/development.detectors",
                message = message,
                severity = SdkErrorSeverity.WARNING,
            )
        )
    }
}
