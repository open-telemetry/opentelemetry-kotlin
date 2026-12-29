package io.opentelemetry.kotlin.resource

import io.opentelemetry.kotlin.attributes.AttributeContainer
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError

internal class ResourceImpl(
    container: AttributeContainer,
    override val schemaUrl: String?,
) : Resource {

    override val attributes: Map<String, Any> = container.attributes

    override fun asNewResource(action: MutableResource.() -> Unit): Resource {
        val impl = MutableResourceImpl(attributes.toMutableMap(), schemaUrl)
        impl.apply(action)
        val container = impl.attributes.toResourceAttributesModel("Resource.asNewResource")
        return ResourceImpl(container, impl.schemaUrl)
    }

    override fun merge(other: Resource): Resource {
        val mergedAttrs = (attributes + other.attributes).toResourceAttributesModel("Resource.merge")
        // The spec treats an empty schema URL as unset, so it must never replace an existing one.
        val mergedSchema = when {
            other.schemaUrl.isNullOrEmpty() -> schemaUrl
            schemaUrl.isNullOrEmpty() -> other.schemaUrl
            schemaUrl == other.schemaUrl -> schemaUrl
            else -> other.schemaUrl.also { reportSchemaUrlConflict(schemaUrl, it) }
        }
        return ResourceImpl(mergedAttrs, mergedSchema)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) {
            return true
        }
        if (other !is ResourceImpl) {
            return false
        }
        return attributes == other.attributes && schemaUrl == other.schemaUrl
    }

    override fun hashCode(): Int {
        var result = attributes.hashCode()
        result = 31 * result + (schemaUrl?.hashCode() ?: 0)
        return result
    }
}

private fun reportSchemaUrlConflict(base: String?, other: String?) {
    if (base.isNullOrEmpty() || other.isNullOrEmpty()) {
        return
    }
    reportError(
        SdkError.ApiMisuse(
            "Resource.merge",
            "Conflicting schema URLs '$base' and '$other', using '$other'.",
            SdkErrorSeverity.WARNING,
        )
    )
}
