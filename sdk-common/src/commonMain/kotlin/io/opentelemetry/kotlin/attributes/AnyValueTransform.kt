package io.opentelemetry.kotlin.attributes

/**
 * Returns a deep copy of this [AnyValue] that doesn't share any mutable state with the original.
 *
 * - [AnyValue.ListValue], [AnyValue.MapValue], and [AnyValue.BytesValue] are always copied.
 * - [leaf] is applied to every [AnyValue.StringValue] and [AnyValue.BytesValue], e.g. to truncate them.
 *   If it returns its input unchanged then bytes are copied; otherwise the returned value is used as-is
 *   and must not share mutable state with its input.
 * - Immutable values are returned as-is.
 * - Any [AnyValue.ListValue] or [AnyValue.MapValue] nested deeper than [maxDepth] container levels,
 *   or any container that is already on the current path (compared by reference), is replaced with
 *   [AnyValue.NullValue]. A negative [maxDepth] disables depth truncation while keeping cycle
 *   detection.
 */
public fun AnyValue.transform(
    maxDepth: Int = DEFAULT_ATTRIBUTE_VALUE_DEPTH_LIMIT,
    leaf: (AnyValue) -> AnyValue = { it },
): AnyValue = transform(maxDepth, leaf, ArrayList())

public const val DEFAULT_ATTRIBUTE_VALUE_DEPTH_LIMIT: Int = 64

private fun AnyValue.transform(
    maxDepth: Int,
    sanitize: (AnyValue) -> AnyValue,
    path: MutableList<AnyValue>,
): AnyValue = when (this) {
    is AnyValue.ListValue -> when {
        path.any { it === this } || (maxDepth >= 0 && path.size >= maxDepth) -> AnyValue.NullValue
        else -> path.visit(this) {
            AnyValue.ListValue(value.map { it.transform(maxDepth, sanitize, path) })
        }
    }
    is AnyValue.MapValue -> when {
        path.any { it === this } || (maxDepth >= 0 && path.size >= maxDepth) -> AnyValue.NullValue
        else -> path.visit(this) {
            AnyValue.MapValue(value.mapValues { it.value.transform(maxDepth, sanitize, path) })
        }
    }
    is AnyValue.BytesValue -> sanitize(this).let { result ->
        when {
            result === this -> AnyValue.BytesValue(value.copyOf())
            else -> result
        }
    }
    is AnyValue.StringValue -> sanitize(this)
    else -> this
}

private inline fun MutableList<AnyValue>.visit(container: AnyValue, block: () -> AnyValue): AnyValue {
    add(container)
    val result = block()
    removeAt(lastIndex)
    return result
}
