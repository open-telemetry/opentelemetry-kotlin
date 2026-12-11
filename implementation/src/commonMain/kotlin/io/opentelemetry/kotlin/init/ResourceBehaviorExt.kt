package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.behavior.ResourceBehavior
import io.opentelemetry.kotlin.behavior.ResourceDetectionBehavior
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.factory.ResourceFactory
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.resource.ResourceDetector
import io.opentelemetry.kotlin.resource.ResourceImpl
import io.opentelemetry.kotlin.resource.detectResource
import io.opentelemetry.kotlin.resource.toResourceAttributesModel
import io.opentelemetry.kotlin.semconv.ServiceAttributes

/**
 * Builds the [Resource] that this behavior describes, where [ResourceBehavior.serviceName] takes
 * precedence over any `service.name` in [ResourceBehavior.attributes].
 */
internal fun ResourceBehavior.toResource(): Resource {
    val attrs = attributes.orEmpty().toMutableMap()
    serviceName?.let { attrs[ServiceAttributes.SERVICE_NAME] = it }
    return ResourceImpl(
        schemaUrl = schemaUrl,
        container = attrs.toResourceAttributesModel("resource.attributes"),
    )
}

/**
 * Runs the configured [ResourceDetector]s and applies any attribute include/exclude filters from
 * [detection].
 */
internal fun detectConfiguredResource(
    registeredDetectors: List<ResourceDetector>,
    detection: ResourceDetectionBehavior?,
    resourceFactory: ResourceFactory,
    errorHandler: SdkErrorHandler,
): Resource {
    val detectorsToRun = when (val names = detection?.detectorNames) {
        null -> {
            registeredDetectors
        }
        else -> {
            val byName = registeredDetectors.groupBy { it.name }
            names.flatMap { name ->
                val matches = byName[name]
                if (matches == null) {
                    errorHandler.reportError(
                        SdkError.ApiMisuse(
                            api = "resource.detection/development.detectors",
                            message = "Resource detector '$name' is not registered; ignoring detector.",
                            severity = SdkErrorSeverity.WARNING,
                        )
                    )
                    emptyList()
                } else {
                    matches
                }
            }
        }
    }
    return detectorsToRun
        .detectResource(resourceFactory, errorHandler)
        .filterAttributes(detection?.includedAttributes, detection?.excludedAttributes)
}

internal fun Resource.filterAttributes(
    included: List<String>?,
    excluded: List<String>?,
): Resource {
    if (included == null && excluded == null) {
        return this
    }
    val filtered = attributes.filterKeys { key ->
        val isIncluded = included == null || included.any { pattern -> matchesGlob(pattern, key) }
        val isExcluded = excluded != null && excluded.any { pattern -> matchesGlob(pattern, key) }
        isIncluded && !isExcluded
    }
    if (filtered.size == attributes.size) {
        return this
    }
    return ResourceImpl(
        container = filtered.toResourceAttributesModel("resource.detection/development.attributes"),
        schemaUrl = schemaUrl,
    )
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
        if (p < pattern.length && (pattern[p] == '?' || pattern[p] == value[v])) {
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
