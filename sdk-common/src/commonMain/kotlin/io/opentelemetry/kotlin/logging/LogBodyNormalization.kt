package io.opentelemetry.kotlin.logging

import io.opentelemetry.kotlin.attributes.AnyValue
import io.opentelemetry.kotlin.attributes.transform
import io.opentelemetry.kotlin.toDecimalDouble

private const val MAX_BODY_DEPTH = 16

/**
 * Converts a log record body into an immutable, well-typed value so that it can be safely
 * read on another thread at export time.
 *
 * - [String], [Boolean], [Long], and [Double] are returned as-is. Other integral types are widened
 *   to [Long] and [Float] to [Double]. On JS, where number types can't be distinguished at runtime,
 *   numbers other than [Long] are treated as [Double].
 * - [ByteArray], collections, arrays, maps and [AnyValue] are deep-copied into an [AnyValue].
 *   Map keys are converted via toString(), and when several keys convert to the same string only
 *   the last entry is kept. Nesting deeper than [MAX_BODY_DEPTH] or cyclic references are replaced
 *   with [AnyValue.NullValue].
 * - Anything else is converted via toString().
 *
 * This may run user code (e.g. toString()) so callers must guard against exceptions.
 */
public fun normalizeLogBody(body: Any?): Any? = when (body) {
    null -> null
    is String, is Boolean, is Long, is Double -> body
    is Float -> body.toDecimalDouble()
    is Int -> body.toLong()
    is Short -> body.toLong()
    is Byte -> body.toLong()
    is ByteArray, is BooleanArray, is LongArray, is IntArray, is ShortArray, is DoubleArray, is FloatArray, is CharArray,
    is Collection<*>, is Array<*>, is Map<*, *>, is AnyValue -> body.toImmutableAnyValue(emptyList())
    else -> body.toString()
}

private fun Any?.toImmutableAnyValue(ancestors: List<Any>): AnyValue {
    if (this == null || ancestors.size >= MAX_BODY_DEPTH || ancestors.any { it === this }) {
        return AnyValue.NullValue
    }
    val path = ancestors + this
    return when (this) {
        is AnyValue -> transform(maxDepth = MAX_BODY_DEPTH - ancestors.size)
        is String -> AnyValue.StringValue(this)
        is Boolean -> AnyValue.BoolValue(this)
        is Long -> AnyValue.LongValue(this)
        is Double -> AnyValue.DoubleValue(this)
        is Float -> AnyValue.DoubleValue(toDecimalDouble())
        is Int -> AnyValue.LongValue(toLong())
        is Short -> AnyValue.LongValue(toLong())
        is Byte -> AnyValue.LongValue(toLong())
        is ByteArray -> AnyValue.BytesValue(copyOf())
        is BooleanArray -> primitiveArrayBody(size, path.size) { AnyValue.BoolValue(this[it]) }
        is LongArray -> primitiveArrayBody(size, path.size) { AnyValue.LongValue(this[it]) }
        is IntArray -> primitiveArrayBody(size, path.size) { AnyValue.LongValue(this[it].toLong()) }
        is ShortArray -> primitiveArrayBody(size, path.size) { AnyValue.LongValue(this[it].toLong()) }
        is DoubleArray -> primitiveArrayBody(size, path.size) { AnyValue.DoubleValue(this[it]) }
        is FloatArray -> primitiveArrayBody(size, path.size) { AnyValue.DoubleValue(this[it].toDecimalDouble()) }
        is CharArray -> primitiveArrayBody(size, path.size) { AnyValue.StringValue(this[it].toString()) }
        is Collection<*> -> AnyValue.ListValue(map { it.toImmutableAnyValue(path) })
        is Array<*> -> AnyValue.ListValue(map { it.toImmutableAnyValue(path) })
        is Map<*, *> -> AnyValue.MapValue(
            entries.associate { (key, value) -> key.toString() to value.toImmutableAnyValue(path) }
        )
        else -> AnyValue.StringValue(toString())
    }
}

private inline fun primitiveArrayBody(
    size: Int,
    elementDepth: Int,
    valueAt: (Int) -> AnyValue,
): AnyValue.ListValue {
    val values = if (elementDepth >= MAX_BODY_DEPTH) {
        List(size) { AnyValue.NullValue }
    } else {
        List(size, valueAt)
    }
    return AnyValue.ListValue(values)
}
