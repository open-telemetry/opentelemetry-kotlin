package io.opentelemetry.kotlin.attributes

import io.opentelemetry.kotlin.internal.codePointCount
import io.opentelemetry.kotlin.internal.takeCodePoints
import io.opentelemetry.kotlin.toDecimalDouble
import io.opentelemetry.kotlin.toLongOrDoubleOrNull

/**
 * A typed, immutable attribute value. There is one corresponding type per [AttributesMutator]
 * setter except for byte arrays that are implemented as an [AnyValue.BytesValue] inside [Value].
 *
 * Values are deep-copied on construction. Cases that hold strings or bytes take a `lengthLimit`
 * beyond which values are truncated to the limit. A negative limit means no limit.
 *
 * Two values are equal when they are the same case and their [toAny] forms are equal.
 *
 * https://opentelemetry.io/docs/specs/otel/common/#attribute
 */
public sealed class AttributeValue {

    /**
     * Returns the value in the form exposed by [AttributeContainer.attributes]. Primitives are
     * unwrapped, lists are returned as [List] and [Value] returns its [AnyValue].
     */
    public abstract fun toAny(): Any

    /**
     * Sets this value on [mutator] under [key] using the setter that matches its type.
     */
    public abstract fun applyTo(key: String, mutator: AttributesMutator)

    override fun equals(other: Any?): Boolean =
        other is AttributeValue && this::class == other::class && toAny() == other.toAny()

    override fun hashCode(): Int = toAny().hashCode()

    override fun toString(): String = "${this::class.simpleName}(value=${toAny()})"

    public class Str(value: String, lengthLimit: Int = NO_LIMIT) : AttributeValue() {
        public val value: String = value.truncate(lengthLimit)

        override fun toAny(): Any = value

        override fun applyTo(key: String, mutator: AttributesMutator) {
            mutator.setStringAttribute(key, value)
        }
    }

    public class Bool(public val value: Boolean) : AttributeValue() {
        override fun toAny(): Any = value

        override fun applyTo(key: String, mutator: AttributesMutator) {
            mutator.setBooleanAttribute(key, value)
        }
    }

    public class Long(public val value: kotlin.Long) : AttributeValue() {
        override fun toAny(): Any = value

        override fun applyTo(key: String, mutator: AttributesMutator) {
            mutator.setLongAttribute(key, value)
        }
    }

    public class Double(public val value: kotlin.Double) : AttributeValue() {
        override fun toAny(): Any = value

        override fun applyTo(key: String, mutator: AttributesMutator) {
            mutator.setDoubleAttribute(key, value)
        }
    }

    public class StrList(value: List<String>, lengthLimit: Int = NO_LIMIT) : AttributeValue() {
        public val value: List<String> = value.map { it.truncate(lengthLimit) }

        override fun toAny(): Any = value

        override fun applyTo(key: String, mutator: AttributesMutator) {
            mutator.setStringListAttribute(key, value)
        }
    }

    public class BoolList(value: List<Boolean>) : AttributeValue() {
        public val value: List<Boolean> = value.toList()

        override fun toAny(): Any = value

        override fun applyTo(key: String, mutator: AttributesMutator) {
            mutator.setBooleanListAttribute(key, value)
        }
    }

    public class LongList(value: List<kotlin.Long>) : AttributeValue() {
        public val value: List<kotlin.Long> = value.toList()

        override fun toAny(): Any = value

        override fun applyTo(key: String, mutator: AttributesMutator) {
            mutator.setLongListAttribute(key, value)
        }
    }

    public class DoubleList(value: List<kotlin.Double>) : AttributeValue() {
        public val value: List<kotlin.Double> = value.toList()

        override fun toAny(): Any = value

        override fun applyTo(key: String, mutator: AttributesMutator) {
            mutator.setDoubleListAttribute(key, value)
        }
    }

    /**
     * An [AnyValue], including byte arrays as [AnyValue.BytesValue]. Nested strings and bytes are
     * truncated too. Nesting deeper than [transform]'s default depth, and containers that contain
     * themselves, are replaced with [AnyValue.NullValue].
     */
    public class Value(value: AnyValue, lengthLimit: Int = NO_LIMIT) : AttributeValue() {
        @Suppress("MemberNameEqualsClassName") // consistent with every other case's value
        public val value: AnyValue = value.transform { leaf -> leaf.truncate(lengthLimit) }

        override fun toAny(): Any = value

        override fun applyTo(key: String, mutator: AttributesMutator) {
            when (value) {
                is AnyValue.BytesValue -> mutator.setByteArrayAttribute(key, value.value)
                else -> mutator.setAnyValueAttribute(key, value)
            }
        }
    }

    public companion object {

        /**
         * Converts a value read from [AttributeContainer.attributes] into an [AttributeValue]. This
         * is the only place that infers an attribute's type from its runtime type, and it reproduces
         * the semantics of `setAttributes`.
         *
         * - [AttributeValue] is returned as-is
         * - [AnyValue] is wrapped in [Value].
         * - [String], [Boolean], [kotlin.Long] and [kotlin.Double] map to their own case. On JS,
         *   where number types can't be distinguished at runtime, any number other than a
         *   [kotlin.Long] is a [kotlin.Double].
         * - Narrower integers ([Byte], [Short], [Int]) and unsigned integers ([UByte], [UShort],
         *   [UInt], and [ULong] up to [kotlin.Long.MAX_VALUE]) are widened to [Long]; a larger
         *   [ULong] becomes its decimal string. A [Float] is always a [Double] that keeps its
         *   decimal representation, so `1.1f` becomes `1.1`.
         * - Any other [Number], such as a `BigDecimal`, is converted via toString() so that no
         *   precision is lost.
         * - A [ByteArray] is copied into an [AnyValue.BytesValue].
         * - A [Map] is recorded as an [AnyValue.MapValue] wrapped in [Value], with keys converted via [toString].
         *   When several keys convert to the same string, the last entry is kept.
         * - Primitive arrays become the matching typed list.
         * - A homogeneous collection or array maps to the matching list case, with numbers widened
         *   as above, or all to [Double] if any of them is one. An empty one is a [StrList]. A
         *   collection containing nulls or mixed types becomes an [AnyValue.ListValue] wrapped in
         *   [Value], with [AnyValue.NullValue] for each null and [AnyValue.BytesValue] for
         *   [ByteArray] elements.
         * - Anything else is converted via toString().
         */
        public fun fromPublic(value: Any): AttributeValue = when (value) {
            is AttributeValue -> value
            is AnyValue -> Value(value)
            is String -> Str(value)
            is Boolean -> Bool(value)
            is Number, is UByte, is UShort, is UInt, is ULong -> fromNumber(value)
            is ByteArray -> Value(AnyValue.BytesValue(value))
            is BooleanArray -> BoolList(value.toList())
            is LongArray -> LongList(value.toList())
            is IntArray -> LongList(value.map { it.toLong() })
            is ShortArray -> LongList(value.map { it.toLong() })
            is DoubleArray -> DoubleList(value.toList())
            is FloatArray -> DoubleList(value.map { it.toDecimalDouble() })
            is CharArray -> StrList(value.map { it.toString() })
            is Map<*, *> -> Value(value.toAnyValueMap())
            is Collection<*> -> fromList(value, value.toList())
            is Array<*> -> fromList(value, value.toList())
            else -> Str(value.toString())
        }

        private fun fromNumber(value: Any): AttributeValue =
            when (val number = value.toLongOrDoubleOrNull()) {
                null -> Str(value.toString())
                is kotlin.Long -> Long(number)
                else -> Double(number.toDouble())
            }

        // cast after type check to avoid a second copy
        @Suppress("UNCHECKED_CAST")
        private fun fromList(root: Any, values: List<*>): AttributeValue = when {
            values.isEmpty() -> StrList(emptyList())
            values.all { it is String } -> StrList(values as List<String>)
            values.all { it is Boolean } -> BoolList(values as List<Boolean>)
            else -> fromNumericOrMixedList(root, values)
        }

        @Suppress("UNCHECKED_CAST")
        private fun fromNumericOrMixedList(root: Any, values: List<*>): AttributeValue {
            val numbers = values.mapNotNull { it?.toLongOrDoubleOrNull() }
            return when {
                numbers.size != values.size ->
                    Value(AnyValue.ListValue(values.map { it.toAnyValue(listOf(root)) }))
                numbers.all { it is kotlin.Long } -> LongList(numbers as List<kotlin.Long>)
                else -> DoubleList(numbers.map { it.toDouble() })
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
                    is kotlin.Long -> AnyValue.LongValue(number)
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
    }
}

private const val NO_LIMIT: Int = -1

/**
 * Truncates to at most [limit] Unicode code points without splitting a surrogate pair. A string
 * whose UTF-16 length is within [limit] can't exceed it in code points, so it's returned as-is.
 */
private fun String.truncate(limit: Int): String = when {
    limit !in indices || codePointCount() <= limit -> this
    else -> takeCodePoints(limit)
}

/**
 * Truncates a string or bytes leaf, returning it unchanged when it's within [limit] so that
 * [transform] can skip the allocation for strings and make its own copy of bytes.
 */
private fun AnyValue.truncate(limit: Int): AnyValue = when {
    this is AnyValue.StringValue -> when (val truncated = value.truncate(limit)) {
        value -> this
        else -> AnyValue.StringValue(truncated)
    }
    this is AnyValue.BytesValue && limit in value.indices -> AnyValue.BytesValue(value.copyOf(limit))
    else -> this
}
