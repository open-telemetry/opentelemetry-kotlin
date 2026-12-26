package io.opentelemetry.kotlin.metrics.view

import io.opentelemetry.kotlin.attributes.AttributesModel

/**
 * Applies a View's attribute filtering before attributes form an aggregation key.
 *
 * Cardinality limits are evaluated after this processing so excluded attributes cannot create
 * additional metric points.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#stream-configuration
 */
internal sealed interface AttributesProcessor {

    fun process(attributes: AttributesModel): AttributesModel

    /** Retains the selected keys. */
    data class AllowList(private val keys: Set<String>) : AttributesProcessor {
        override fun process(attributes: AttributesModel) = attributes.copyRetainingKeys(keys)
    }

    data object Noop : AttributesProcessor {
        override fun process(attributes: AttributesModel): AttributesModel = attributes
    }
}
