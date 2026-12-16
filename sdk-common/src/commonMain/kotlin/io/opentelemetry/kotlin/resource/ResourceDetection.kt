package io.opentelemetry.kotlin.resource

import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.factory.ResourceFactory

/**
 * Runs each [ResourceDetector] in order and merges the results into a single [Resource].
 * Later detectors take precedence over earlier ones where they set the same attribute key.
 *
 * A detector that throws is reported to [errorHandler] and contributes nothing.
 *
 * https://opentelemetry.io/docs/specs/otel/resource/sdk/#detecting-resource-information-from-the-environment
 */
public fun List<ResourceDetector>.detectResource(
    factory: ResourceFactory,
    errorHandler: SdkErrorHandler,
): Resource {
    val namedDetectors = mapNotNull { detector ->
        errorHandler.guardOrDefault(null, "Failed to read resource detector name, skipping detector") {
            detector.name to detector
        }
    }
    return namedDetectors.detectNamedResources(factory, errorHandler)
}

/**
 * Selects registered detectors matching [detectorNames] (or all detectors when [detectorNames] is
 * `null`), runs them, and filters the detected attributes using [includedAttributes] and
 * [excludedAttributes].
 */
public fun List<ResourceDetector>.detectResource(
    factory: ResourceFactory,
    errorHandler: SdkErrorHandler,
    detectorNames: List<String>?,
    includedAttributes: List<String>?,
    excludedAttributes: List<String>?,
): Resource {
    val namedDetectors = mapNotNull { detector ->
        errorHandler.guardOrDefault(null, "Failed to read resource detector name, skipping detector") {
            detector.name to detector
        }
    }
    val selected = when (detectorNames) {
        null -> {
            namedDetectors
        }
        else -> {
            val byName = namedDetectors.groupBy(
                keySelector = { (name, _) -> name },
                valueTransform = { (_, detector) -> detector },
            )
            detectorNames.distinct().flatMap { name ->
                val matches = byName[name]
                if (matches == null) {
                    errorHandler.reportError(
                        SdkError.ApiMisuse(
                            "resource.detection/development.detectors",
                            "Resource detector '$name' is not registered; ignoring detector.",
                            SdkErrorSeverity.WARNING,
                        )
                    )
                    emptyList()
                } else {
                    matches.map { name to it }
                }
            }
        }
    }
    return selected
        .detectNamedResources(factory, errorHandler)
        .filterAttributes(includedAttributes, excludedAttributes)
}

private fun List<Pair<String, ResourceDetector>>.detectNamedResources(
    factory: ResourceFactory,
    errorHandler: SdkErrorHandler,
): Resource {
    reportDuplicateNames(errorHandler)

    return fold(factory.empty) { detected, (name, detector) ->
        try {
            val detectedResource = with(detector) { factory.detect() }
            val merged = detected.merge(detectedResource)
            reportSchemaUrlConflict(detected, detectedResource, name, errorHandler)
            merged
        } catch (exc: Throwable) {
            errorHandler.reportError(
                SdkError.UserCodeError(
                    exc,
                    "Resource detector '$name' failed",
                    SdkErrorSeverity.ERROR,
                )
            )
            detected
        }
    }
}

private fun Resource.filterAttributes(
    included: List<String>?,
    excluded: List<String>?,
): Resource {
    if (included == null && excluded == null) {
        return this
    }
    val shouldRetain: (String) -> Boolean = { key ->
        val isIncluded = included == null || included.any { pattern -> matchesGlob(pattern, key) }
        val isExcluded = excluded != null && excluded.any { pattern -> matchesGlob(pattern, key) }
        isIncluded && !isExcluded
    }
    if (attributes.keys.all(shouldRetain)) {
        return this
    }
    return asNewResource {
        attributes.keys.removeAll { key -> !shouldRetain(key) }
    }
}

/**
 * Case-sensitive wildcard matcher where `?` matches any single character and `*` matches any
 * sequence of zero or more characters.
 */
internal fun matchesGlob(pattern: String, value: String): Boolean {
    var p = 0
    var v = 0
    var starIdx = -1
    var matchIdx = 0

    while (v < value.length) {
        if (p < pattern.length && matchesSingleChar(pattern[p], value[v])) {
            p++
            v++
        } else if (p < pattern.length && pattern[p] == '*') {
            starIdx = p
            matchIdx = v
            p++
        } else if (starIdx != -1) {
            p = starIdx + 1
            matchIdx++
            v = matchIdx
        } else {
            return false
        }
    }
    while (p < pattern.length && pattern[p] == '*') {
        p++
    }
    return p == pattern.length
}

private fun matchesSingleChar(patternChar: Char, valueChar: Char): Boolean =
    patternChar == '?' || (patternChar != '*' && patternChar == valueChar)

/**
 * The OTel specification requires that detector names are unique, so that they can be referenced
 * unambiguously in configuration. Duplicates are reported but not rejected - every detector still
 * runs.
 */
private fun List<Pair<String, ResourceDetector>>.reportDuplicateNames(errorHandler: SdkErrorHandler) {
    groupBy { (name, _) -> name }
        .filterValues { it.size > 1 }
        .keys
        .forEach { name ->
            errorHandler.reportError(
                SdkError.ApiMisuse(
                    "ResourceDetector",
                    "Multiple resource detectors are named '$name'",
                    SdkErrorSeverity.WARNING,
                )
            )
        }
}

/**
 * Reports an error when combining detectors with different non-empty schema URLs.
 * The spec requires this to be an error condition.
 *
 * https://opentelemetry.io/docs/specs/otel/resource/sdk/#resource-detector
 */
private fun reportSchemaUrlConflict(
    detected: Resource,
    newResource: Resource,
    detectorName: String,
    errorHandler: SdkErrorHandler,
) {
    val detectedSchema = detected.schemaUrl
    val newSchema = newResource.schemaUrl

    // Treat empty strings as absent (no schema URL)
    val detectedSchemaEffective = detectedSchema?.takeIf { it.isNotEmpty() }
    val newSchemaEffective = newSchema?.takeIf { it.isNotEmpty() }

    // Only report conflict if both are non-empty and different
    if (detectedSchemaEffective != null && newSchemaEffective != null && detectedSchemaEffective != newSchemaEffective) {
        errorHandler.reportError(
            SdkError.ApiMisuse(
                "ResourceDetector",
                "Resource detector '$detectorName' has conflicting schema URL: " +
                    "'$newSchemaEffective' does not match detected resource schema URL '$detectedSchemaEffective'",
                SdkErrorSeverity.ERROR,
            )
        )
    }
}
