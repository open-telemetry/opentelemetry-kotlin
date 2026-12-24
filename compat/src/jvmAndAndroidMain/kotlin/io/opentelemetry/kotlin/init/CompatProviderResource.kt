package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaResource
import io.opentelemetry.kotlin.attributes.CompatAttributesModel
import io.opentelemetry.kotlin.attributes.attrsFromMap
import io.opentelemetry.kotlin.resource.Resource
import io.opentelemetry.kotlin.resource.ResourceAdapter
import io.opentelemetry.kotlin.semconv.ServiceAttributes

@OptIn(ExperimentalApi::class)
internal fun Resource.buildProviderResource(
    resourceAttrs: CompatAttributesModel,
    schemaUrl: String?,
    serviceName: String?,
): OtelJavaResource? {
    val resource = ResourceAdapter(OtelJavaResource.create(resourceAttrs.otelJavaAttributes(), schemaUrl))
    val merged = merge(resource)
    // Apply the explicit name last so DSL call order cannot change its precedence.
    val attributes = if (serviceName == null) {
        merged.attributes
    } else {
        merged.attributes + (ServiceAttributes.SERVICE_NAME to serviceName)
    }
    if (attributes.isEmpty() && merged.schemaUrl == null) {
        return null
    }
    return OtelJavaResource.create(attrsFromMap(attributes), merged.schemaUrl)
}
