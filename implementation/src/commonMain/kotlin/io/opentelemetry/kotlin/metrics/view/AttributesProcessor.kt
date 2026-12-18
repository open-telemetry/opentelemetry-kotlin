package io.opentelemetry.kotlin.metrics.view

import io.opentelemetry.kotlin.attributes.AttributeValue
import io.opentelemetry.kotlin.attributes.AttributesModel

/** Applies a View's attribute filtering before attributes form an aggregation key.

 * Cardinality limits are evaluated after this processing so excluded attributes cannot create
 * additional metric points.
 *
 * https://opentelemetry.io/docs/specs/otel/metrics/sdk/#stream-configuration
 */
internal sealed interface AttributesProcessor {

    fun process(attributes: AttributesModel): AttributesModel

    data object Noop : AttributesProcessor {
        override fun process(attributes: AttributesModel): AttributesModel = attributes
    }

    /**
     * Keeps only the attributes whose key is in [keys].
     *
     * The key set is snapshotted on creation so a later mutation of the caller's set cannot change
     * metric grouping or the stream's [io.opentelemetry.kotlin.metrics.MetricDescriptor] hash.
     */
    class AllowList(keys: Set<String>) : KeyFilter(keys) {
        override fun process(attributes: AttributesModel): AttributesModel =
            attributes.filtering { key, _ -> key in keys }
    }

    /**
     * Keeps every attribute except those whose key is in [keys].
     *
     * The key set is snapshotted on creation so a later mutation of the caller's set cannot change
     * metric grouping or the stream's [io.opentelemetry.kotlin.metrics.MetricDescriptor] hash.
     */
    class ExcludeList(keys: Set<String>) : KeyFilter(keys) {
        override fun process(attributes: AttributesModel): AttributesModel =
            attributes.filtering { key, _ -> key !in keys }
    }

    /** Base class for allow-list and exclude-list filters that share snapshot, equality, and hashing. */
    sealed class KeyFilter(keys: Set<String>) : AttributesProcessor {
        protected val keys: Set<String> = keys.toSet()

        override fun equals(other: Any?): Boolean =
            this === other || (other is KeyFilter && this::class == other::class && keys == other.keys)

        override fun hashCode(): Int = keys.hashCode()
    }
}

/**
 * Returns a copy of the receiver retaining only the entries that match [predicate]. The original is
 * left untouched because the same attribute set may feed other streams.
 */
private fun AttributesModel.filtering(
    predicate: (String, AttributeValue) -> Boolean,
): AttributesModel = AttributesModel(
    attrs = typedAttributes
        .filterTo(mutableMapOf()) { (key, value) -> predicate(key, value) },
)
