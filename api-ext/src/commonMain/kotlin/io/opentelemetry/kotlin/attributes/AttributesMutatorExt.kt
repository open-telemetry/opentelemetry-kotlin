package io.opentelemetry.kotlin.attributes

import io.opentelemetry.kotlin.ThreadSafe
import io.opentelemetry.kotlin.toDecimalDouble
import io.opentelemetry.kotlin.toLongOrDoubleOrNull

/**
 * Sets attributes on an [io.opentelemetry.kotlin.attributes.AttributesMutator] from a [Map],
 * converting each value as described in [setAttribute].
 *
 * Attribute values that are collections (such as lists), arrays (including byte arrays),
 * or maps can be slower to record than simple values such as strings or numbers.
 * Use simple attribute values when you can.
 *
 * https://opentelemetry.io/docs/specs/otel/common/#attribute
 */
@ThreadSafe
public fun AttributesMutator.setAttributes(attributes: Map<String, Any>) {
    var failure: Throwable? = null
    attributes.forEach {
        try {
            setAttribute(it.key, it.value)
        } catch (exc: Throwable) {
            failure = failure ?: exc
        }
    }
    failure?.let { throw it }
}

/**
 * Sets a single attribute, dispatching [value] to the setter that matches its runtime type.
 *
 * Values of a type that the OpenTelemetry API cannot represent are recorded as their [toString]
 * rather than dropped. In particular:
 *
 * - a [Byte], [Short], [Int], [UByte], [UShort], [UInt], or [ULong] up to [Long.MAX_VALUE] is
 *   widened to a long; a larger [ULong] is recorded as its decimal string
 * - a [Double] or [Float] is always recorded as a double, even when its value is whole. A [Float]
 *   keeps its decimal representation, so `1.1f` is recorded as `1.1`.
 * - any other [Number], such as a `BigDecimal`, is recorded as its [toString] so that no precision
 *   is lost
 * - a collection of the numeric types above is recorded as a list of doubles if it contains any
 *   [Double] or [Float], and as a list of longs otherwise
 * - a collection containing nulls or mixed types is recorded as an [AnyValue.ListValue], with
 *   [AnyValue.NullValue] for each null
 * - an empty collection is recorded as an empty list of strings
 * - a [Map] is recorded as an [AnyValue.MapValue], with keys converted via [toString]; when several
 *   keys convert to the same string, the last entry is kept
 * - primitive arrays become the matching typed list
 * - [ByteArray] elements inside lists become [AnyValue.BytesValue]
 *
 * On JS, where number types can't be distinguished at runtime, any number other than a [Long] is
 * recorded as a double.
 *
 * An exception thrown by [value], for example from its [toString], is propagated to the caller.
 *
 * https://opentelemetry.io/docs/specs/otel/common/#attribute
 */
@ThreadSafe
public fun AttributesMutator.setAttribute(key: String, value: Any) {
    when (value) {
        is AnyValue -> setAnyValueAttribute(key, value)
        is String -> setStringAttribute(key, value)
        is Boolean -> setBooleanAttribute(key, value)
        is Number, is UByte, is UShort, is UInt, is ULong -> setNumericAttribute(key, value)
        is ByteArray -> setByteArrayAttribute(key, value)
        is BooleanArray -> setBooleanListAttribute(key, value.toList())
        is LongArray -> setLongListAttribute(key, value.toList())
        is IntArray -> setLongListAttribute(key, value.map { it.toLong() })
        is ShortArray -> setLongListAttribute(key, value.map { it.toLong() })
        is DoubleArray -> setDoubleListAttribute(key, value.toList())
        is FloatArray -> setDoubleListAttribute(key, value.map { it.toDecimalDouble() })
        is CharArray -> setStringListAttribute(key, value.map { it.toString() })
        is Map<*, *> -> setAnyValueAttribute(key, value.toAnyValueMap())
        is Collection<*> -> handleCollection(key, value, value.toList())
        is Array<*> -> handleCollection(key, value, value.toList())
        else -> setStringAttribute(key, value.toString())
    }
}

private fun AttributesMutator.setNumericAttribute(key: String, value: Any) {
    when (val number = value.toLongOrDoubleOrNull()) {
        null -> setStringAttribute(key, value.toString())
        is Long -> setLongAttribute(key, number)
        else -> setDoubleAttribute(key, number.toDouble())
    }
}

@Suppress("UNCHECKED_CAST")
private fun AttributesMutator.handleCollection(key: String, root: Any, input: List<*>) {
    when {
        input.isEmpty() -> setStringListAttribute(key, emptyList())
        input.all { it is String } -> setStringListAttribute(key, input as List<String>)
        input.all { it is Boolean } -> setBooleanListAttribute(key, input as List<Boolean>)
        else -> setNumericOrMixedList(key, root, input)
    }
}

@Suppress("UNCHECKED_CAST")
private fun AttributesMutator.setNumericOrMixedList(key: String, root: Any, input: List<*>) {
    val numbers = input.mapNotNull { it?.toLongOrDoubleOrNull() }
    when {
        numbers.size != input.size -> setAnyValueAttribute(
            key,
            AnyValue.ListValue(input.map { it.toAnyValue(listOf(root)) })
        )
        numbers.all { it is Long } -> setLongListAttribute(key, numbers as List<Long>)
        else -> setDoubleListAttribute(key, numbers.map { it.toDouble() })
    }
}

private const val MAX_DEPTH = 16

private fun Any?.toAnyValue(ancestors: List<Any> = emptyList()): AnyValue {
    if (this == null || ancestors.size >= MAX_DEPTH || ancestors.any { it === this }) {
        return AnyValue.NullValue
    }
    val path = ancestors + this
    return when (this) {
        is AnyValue -> this
        is String -> AnyValue.StringValue(this)
        is Boolean -> AnyValue.BoolValue(this)
        is Number, is UByte, is UShort, is UInt, is ULong -> when (val number = toLongOrDoubleOrNull()) {
            null -> AnyValue.StringValue(toString())
            is Long -> AnyValue.LongValue(number)
            else -> AnyValue.DoubleValue(number.toDouble())
        }
        is ByteArray -> AnyValue.BytesValue(copyOf())
        is BooleanArray -> AnyValue.ListValue(map { AnyValue.BoolValue(it) })
        is LongArray -> AnyValue.ListValue(map { AnyValue.LongValue(it) })
        is IntArray -> AnyValue.ListValue(map { AnyValue.LongValue(it.toLong()) })
        is ShortArray -> AnyValue.ListValue(map { AnyValue.LongValue(it.toLong()) })
        is DoubleArray -> AnyValue.ListValue(map { AnyValue.DoubleValue(it) })
        is FloatArray -> AnyValue.ListValue(map { AnyValue.DoubleValue(it.toDecimalDouble()) })
        is CharArray -> AnyValue.ListValue(map { AnyValue.StringValue(it.toString()) })
        is Map<*, *> -> toAnyValueMap(ancestors)
        is Collection<*> -> AnyValue.ListValue(map { it.toAnyValue(path) })
        is Array<*> -> AnyValue.ListValue(map { it.toAnyValue(path) })
        else -> AnyValue.StringValue(toString())
    }
}

private fun Map<*, *>.toAnyValueMap(ancestors: List<Any> = emptyList()): AnyValue.MapValue {
    val path = ancestors + this
    return AnyValue.MapValue(
        entries.associate { (key, value) -> key.toString() to value.toAnyValue(path) }
    )
}
