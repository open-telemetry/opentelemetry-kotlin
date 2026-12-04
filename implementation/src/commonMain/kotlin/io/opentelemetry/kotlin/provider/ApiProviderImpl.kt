package io.opentelemetry.kotlin.provider

import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.InstrumentationScopeInfoImpl
import io.opentelemetry.kotlin.ThreadSafe
import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.attributes.DEFAULT_ATTRIBUTE_LIMIT
import io.opentelemetry.kotlin.attributes.DEFAULT_ATTRIBUTE_VALUE_DEPTH_LIMIT
import io.opentelemetry.kotlin.attributes.DEFAULT_ATTRIBUTE_VALUE_LENGTH_LIMIT
import io.opentelemetry.kotlin.behavior.AttributeLimitsBehavior
import io.opentelemetry.kotlin.error.userCode
import io.opentelemetry.kotlin.threadSafeMap

/**
 * Provides a tracer/logger implementation, creating a new instance via the supplier if nothing
 * matches the key.
 *
 * The OTel spec states that if any of the TracerProvider/LoggerProvider parameters differ,
 * a new Tracer/Logger instance should be returned.
 *
 * https://opentelemetry.io/docs/specs/otel/trace/api/#tracerprovider
 * https://opentelemetry.io/docs/specs/otel/logs/api/#loggerprovider
 */
@ThreadSafe
internal class ApiProviderImpl<T>(
    val supplier: (key: InstrumentationScopeInfo) -> T
) {

    private val map = threadSafeMap<InstrumentationScopeInfo, T>()

    fun getOrCreate(key: InstrumentationScopeInfo): T = map.getOrPut(key) {
        supplier(key)
    }

    fun createInstrumentationScopeInfo(
        name: String,
        version: String?,
        schemaUrl: String?,
        attributes: (AttributesMutator.() -> Unit)?,
        attributeLimits: AttributeLimitsBehavior,
    ): InstrumentationScopeInfo {
        if (attributes == null) {
            return InstrumentationScopeInfoImpl(name, version, schemaUrl, emptyMap())
        }
        val container = AttributesModel(
            attributeLimit = attributeLimits.attributeCountLimit ?: DEFAULT_ATTRIBUTE_LIMIT,
            attributeValueLengthLimit = attributeLimits.attributeValueLengthLimit ?: DEFAULT_ATTRIBUTE_VALUE_LENGTH_LIMIT,
            attributeValueDepthLimit = attributeLimits.attributeValueDepthLimit ?: DEFAULT_ATTRIBUTE_VALUE_DEPTH_LIMIT,
        )
        userCode { attributes(container) }
        return InstrumentationScopeInfoImpl(
            name = name,
            version = version,
            schemaUrl = schemaUrl,
            attributes = container.attributes,
            droppedAttributesCount = container.droppedAttributesCount,
        )
    }
}
