package io.opentelemetry.kotlin.attributes

import io.opentelemetry.kotlin.internal.codePointCount
import io.opentelemetry.kotlin.internal.takeCodePoints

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
     * truncated too. When [depthLimit] is non-negative, [AnyValue.ListValue] and [AnyValue.MapValue]
     * containers nested deeper than [depthLimit], and containers that contain themselves, are
     * replaced with [AnyValue.NullValue]. A negative [depthLimit] means no depth limit.
     */
    public class Value(
        value: AnyValue,
        lengthLimit: Int = NO_LIMIT,
        depthLimit: Int = NO_LIMIT,
    ) : AttributeValue() {
        @Suppress("MemberNameEqualsClassName") // consistent with every other case's value
        public val value: AnyValue = value.transform(maxDepth = depthLimit) { leaf -> leaf.truncate(lengthLimit) }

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
         * - Other numbers are widened to [Long] when whole, and to [Double] otherwise.
         * - A [ByteArray] is copied into an [AnyValue.BytesValue].
         * - A [Map] is recorded as an [AnyValue.MapValue] wrapped in [Value], with keys converted via [toString].
         *   When several keys convert to the same string, the last entry is kept.
         * - Primitive arrays become the matching typed list.
         * - A homogeneous collection or array maps to the matching list case, with numbers widened
         *   as above. An empty one is a [StrList]. A collection containing nulls or mixed types
         *   becomes an [AnyValue.ListValue] wrapped in [Value], with [AnyValue.NullValue] for each null
         *   and [AnyValue.BytesValue] for [ByteArray] elements.
         * - Anything else is converted via toString().
         */
        public fun fromPublic(value: Any): AttributeValue = when (value) {
            is AttributeValue -> value
            is AnyValue -> Value(value)
            is String -> Str(value)
            is Boolean -> Bool(value)
            is kotlin.Long -> Long(value)
            is kotlin.Double -> Double(value)
            is Number -> fromNumber(value)
            is ByteArray -> Value(AnyValue.BytesValue(value))
            is BooleanArray -> BoolList(value.toList())
            is LongArray -> LongList(value.toList())
            is IntArray -> LongList(value.map { it.toLong() })
            is ShortArray -> LongList(value.map { it.toLong() })
            is DoubleArray -> DoubleList(value.toList())
            is FloatArray -> DoubleList(value.map { it.toDouble() })
            is CharArray -> StrList(value.map { it.toString() })
            is Map<*, *> -> Value(value.toAnyValue())
            is Collection<*> -> fromList(value, value.toList())
            is Array<*> -> fromList(value, value.toList())
            else -> Str(value.toString())
        }

        private fun fromNumber(value: Number): AttributeValue = if (value.isWholeNumber()) {
            Long(value.toLong())
        } else {
            Double(value.toDouble())
        }

        // cast after type check to avoid a second copy
        @Suppress("UNCHECKED_CAST")
        private fun fromList(root: Any, values: List<*>): AttributeValue = when {
            values.isEmpty() -> StrList(emptyList())
            values.any { it == null } -> Value(AnyValue.ListValue(values.map { it.toAnyValue(listOf(root)) }))
            values.all { it is String } -> StrList(values as List<String>)
            values.all { it is Boolean } -> BoolList(values as List<Boolean>)
            values.all { it is kotlin.Long } -> LongList(values as List<kotlin.Long>)
            values.all { it is kotlin.Double } -> DoubleList(values as List<kotlin.Double>)
            values.all { it is Number } -> fromNumberList(values as List<Number>)
            else -> Value(AnyValue.ListValue(values.map { it.toAnyValue(listOf(root)) }))
        }

        private fun fromNumberList(values: List<Number>): AttributeValue =
            if (values.all { it.isWholeNumber() }) {
                LongList(values.map { it.toLong() })
            } else {
                DoubleList(values.map { it.toDouble() })
            }

        private fun Number.isWholeNumber(): Boolean {
            val doubleValue = toDouble()
            return doubleValue.isFinite() && doubleValue == toLong().toDouble()
        }

        /**
         * One open container on the conversion stack. Children are visited by index and the
         * converted container is assembled incrementally, so no recursion is needed.
         */
        private class ConversionFrame(
            val keys: List<String>?,
            val values: List<Any?>,
        ) {
            val rebuiltList = ArrayList<AnyValue>()
            val rebuiltMap = LinkedHashMap<String, AnyValue>()
            var index = 0

            fun add(value: AnyValue) {
                val key = keys?.get(index)
                index++
                when {
                    key != null -> rebuiltMap[key] = value
                    else -> rebuiltList.add(value)
                }
            }

            fun build(): AnyValue = when {
                keys == null -> AnyValue.ListValue(rebuiltList)
                else -> AnyValue.MapValue(rebuiltMap)
            }
        }

        /**
         * Converts this raw value into an [AnyValue] without a depth bound so that the receiving
         * [AttributeValue.Value] stays in control of depth truncation. Traversal is iterative, so a
         * deeply nested acyclic input doesn't overflow the stack, and containers already on the
         * current path (compared by reference) still convert to [AnyValue.NullValue].
         * [seedAncestors] carries the containers the caller already consumed into the traversal's
         * initial path.
         */
        private fun Any?.toAnyValue(seedAncestors: List<Any> = emptyList()): AnyValue {
            if (this == null) {
                return AnyValue.NullValue
            }
            val frames = ArrayDeque<ConversionFrame>()
            val path = ArrayList<Any>(seedAncestors)
            var current: Any? = this

            while (true) {
                var value: AnyValue = AnyValue.NullValue
                var descend: Any? = null
                var hasDescend = false
                when {
                    current == null || path.any { it === current } -> value = AnyValue.NullValue
                    else -> when (current) {
                        is AnyValue -> {
                            value = current
                        }
                        is String -> {
                            value = AnyValue.StringValue(current)
                        }
                        is Boolean -> {
                            value = AnyValue.BoolValue(current)
                        }
                        is kotlin.Long -> {
                            value = AnyValue.LongValue(current)
                        }
                        is kotlin.Double -> {
                            value = AnyValue.DoubleValue(current)
                        }
                        is Number -> {
                            value = when {
                                current.isWholeNumber() -> AnyValue.LongValue(current.toLong())
                                else -> AnyValue.DoubleValue(current.toDouble())
                            }
                        }
                        is ByteArray -> {
                            value = AnyValue.BytesValue(current.copyOf())
                        }
                        is BooleanArray -> {
                            value = AnyValue.ListValue(current.map { AnyValue.BoolValue(it) })
                        }
                        is LongArray -> {
                            value = AnyValue.ListValue(current.map { AnyValue.LongValue(it) })
                        }
                        is IntArray -> {
                            value = AnyValue.ListValue(current.map { AnyValue.LongValue(it.toLong()) })
                        }
                        is ShortArray -> {
                            value = AnyValue.ListValue(current.map { AnyValue.LongValue(it.toLong()) })
                        }
                        is DoubleArray -> {
                            value = AnyValue.ListValue(current.map { AnyValue.DoubleValue(it) })
                        }
                        is FloatArray -> {
                            value = AnyValue.ListValue(current.map { AnyValue.DoubleValue(it.toDouble()) })
                        }
                        is CharArray -> {
                            value = AnyValue.ListValue(current.map { AnyValue.StringValue(it.toString()) })
                        }
                        is Map<*, *> -> {
                            val entries = current.entries.toList()
                            when {
                                entries.isEmpty() -> {
                                    value = AnyValue.MapValue(LinkedHashMap())
                                }
                                else -> {
                                    frames.addLast(ConversionFrame(entries.map { it.key.toString() }, entries.map { it.value }))
                                    path.add(current)
                                    descend = entries.first().value
                                    hasDescend = true
                                }
                            }
                        }
                        is Collection<*> -> {
                            val children = current.toList()
                            when {
                                children.isEmpty() -> {
                                    value = AnyValue.ListValue(emptyList())
                                }
                                else -> {
                                    frames.addLast(ConversionFrame(null, children))
                                    path.add(current)
                                    descend = children.first()
                                    hasDescend = true
                                }
                            }
                        }
                        is Array<*> -> {
                            val children = current.toList()
                            when {
                                children.isEmpty() -> {
                                    value = AnyValue.ListValue(emptyList())
                                }
                                else -> {
                                    frames.addLast(ConversionFrame(null, children))
                                    path.add(current)
                                    descend = children.first()
                                    hasDescend = true
                                }
                            }
                        }
                        else -> {
                            value = AnyValue.StringValue(current.toString())
                        }
                    }
                }

                when {
                    !hasDescend -> {
                        var finalValue: AnyValue = value
                        var resumed = false
                        while (frames.isNotEmpty()) {
                            val frame = frames.last()
                            frame.add(finalValue)
                            when {
                                frame.index < frame.values.size -> {
                                    current = frame.values[frame.index]
                                    resumed = true
                                    break
                                }
                                else -> {
                                    frames.removeLast()
                                    path.removeAt(path.lastIndex)
                                    finalValue = frame.build()
                                }
                            }
                        }
                        when {
                            !resumed -> return finalValue
                        }
                    }
                    else -> {
                        current = descend
                    }
                }
            }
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
