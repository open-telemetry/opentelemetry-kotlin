package io.opentelemetry.kotlin.resource

import io.opentelemetry.kotlin.attributes.toAttributeValues

/**
 * Checks merge compatibility independently of entity equality, which does not compare schema URLs.
 * Identifying attributes use the same value semantics as [EntityImpl], including byte array contents.
 */
internal fun canMerge(current: Entity, new: Entity): Boolean =
    current.type == new.type &&
        current.schemaUrl == new.schemaUrl &&
        current.id.toAttributeValues() == new.id.toAttributeValues()

/**
 * Merges compatible entities without modifying either input. New descriptive values take precedence.
 * Returns [current] unchanged when the entities are incompatible.
 *
 * https://opentelemetry.io/docs/specs/otel/entities/data-model/#merging-of-entities
 */
internal fun merge(current: Entity, new: Entity): Entity {
    if (!canMerge(current, new)) {
        return current
    }
    return EntityImpl(
        type = current.type,
        schemaUrl = current.schemaUrl,
        id = current.id,
        description = current.description + new.description,
    )
}
