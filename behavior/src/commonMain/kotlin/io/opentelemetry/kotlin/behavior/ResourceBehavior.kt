package io.opentelemetry.kotlin.behavior

import io.opentelemetry.kotlin.ExperimentalApi

/**
 * The service producing telemetry, which on a mobile platform is the app itself.
 *
 * https://opentelemetry.io/docs/specs/otel/resource/sdk/
 */
@OptIn(ExperimentalApi::class)
data class ResourceBehavior(

    /**
     * Logical name of the service, which takes precedence over any `service.name` supplied in
     * [attributes] by the same layer.
     */
    val serviceName: String? = null,

    /**
     * URL of the schema that [attributes] conform to.
     */
    val schemaUrl: String? = null,

    /**
     * Attributes describing the service producing telemetry.
     */
    val attributes: Map<String, Any>? = null,

    /**
     * Resource detection configuration (attribute filters and enabled detectors).
     */
    val detection: ResourceDetectionBehavior? = null,
) : Behavior<ResourceBehavior> {

    override fun mergeWith(higher: ResourceBehavior): ResourceBehavior = copy(
        serviceName = when {
            higher.serviceName != null -> higher.serviceName
            higher.attributes?.containsKey(SERVICE_NAME) == true -> null
            else -> serviceName
        },
        // An empty schema URL is treated as unset, so it does not override the lower layer.
        schemaUrl = higher.schemaUrl?.takeIf { it.isNotEmpty() } ?: schemaUrl,
        attributes = mergeMap(attributes, higher.attributes),
        detection = mergeNode(detection, higher.detection),
    )

    private companion object {
        const val SERVICE_NAME = "service.name"
    }
}
