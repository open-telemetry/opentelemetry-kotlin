package io.opentelemetry.kotlin.behavior

import io.opentelemetry.kotlin.ExperimentalApi

/**
 * Resource detection settings supplied by configuration (e.g. `resource.detection/development`).
 *
 * https://opentelemetry.io/docs/specs/otel/configuration/sdk/#supported-sdk-plugin-components
 */
@OptIn(ExperimentalApi::class)
data class ResourceDetectionBehavior(

    /**
     * Glob patterns (`?` and `*`) of detector attribute keys to include.
     * `null` means include all detected attributes.
     */
    val includedAttributes: List<String>? = null,

    /**
     * Glob patterns (`?` and `*`) of detector attribute keys to exclude.
     * Applied after [includedAttributes]. `null` means exclude none.
     */
    val excludedAttributes: List<String>? = null,

    /**
     * Ordered names of enabled resource detectors (e.g. `"host"`, `"container"`, `"process"`, `"service"`).
     * `null` means omitted in this layer.
     */
    val detectorNames: List<String>? = null,
) : Behavior<ResourceDetectionBehavior> {

    override fun mergeWith(higher: ResourceDetectionBehavior): ResourceDetectionBehavior = copy(
        includedAttributes = higher.includedAttributes ?: includedAttributes,
        excludedAttributes = higher.excludedAttributes ?: excludedAttributes,
        detectorNames = higher.detectorNames ?: detectorNames,
    )
}
