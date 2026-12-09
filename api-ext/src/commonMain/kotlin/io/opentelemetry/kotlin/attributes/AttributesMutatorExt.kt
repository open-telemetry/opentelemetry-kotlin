package io.opentelemetry.kotlin.attributes

import io.opentelemetry.kotlin.ThreadSafe

/**
 * Sets attributes on an [io.opentelemetry.kotlin.attributes.AttributesMutator] from a [Map],
 * dispatching each value to the setter that matches its runtime type.
 *
 * Values of a type that the OpenTelemetry API cannot represent are recorded as their [toString]
 * rather than dropped. In particular:
 *
 * - a collection containing nulls or mixed types is recorded as an [AnyValue.ListValue], with
 *   [AnyValue.NullValue] for each null
 * - an empty collection is recorded as an empty list of strings
 * - a [Map] is recorded as an [AnyValue.MapValue], with keys converted via [toString]; when several
 *   keys convert to the same string, the last entry is kept
 * - primitive arrays become the matching typed list
 * - [ByteArray] elements inside lists become [AnyValue.BytesValue]
 * - a [Number] other than a [Long] is widened to a long when its value is whole, and to a double
 *   otherwise.
 *
 * https://opentelemetry.io/docs/specs/otel/common/#attribute
 */
@ThreadSafe
public fun AttributesMutator.setAttributes(attributes: Map<String, Any>) {
    attributes.forEach {
        when (val input = it.value) {
            is AnyValue -> setAnyValueAttribute(it.key, input)
            is String -> setStringAttribute(it.key, input)
            is Boolean -> setBooleanAttribute(it.key, input)
            is Long -> setLongAttribute(it.key, input)
            is Number -> setNumericAttribute(it.key, input)
            is ByteArray -> setByteArrayAttribute(it.key, input)
            is BooleanArray -> setBooleanListAttribute(it.key, input.toList())
            is LongArray -> setLongListAttribute(it.key, input.toList())
            is IntArray -> setLongListAttribute(it.key, input.map { n -> n.toLong() })
            is ShortArray -> setLongListAttribute(it.key, input.map { n -> n.toLong() })
            is DoubleArray -> setDoubleListAttribute(it.key, input.toList())
            is FloatArray -> setDoubleListAttribute(it.key, input.map { n -> n.toDouble() })
            is CharArray -> setStringListAttribute(it.key, input.map { c -> c.toString() })
            is Map<*, *> -> setAnyValueAttribute(it.key, input.toAnyValue())
            is Collection<*> -> handleCollection(it.key, input, input.toList())
            is Array<*> -> handleCollection(it.key, input, input.toList())
            else -> setStringAttribute(it.key, input.toString())
        }
    }
}

private fun AttributesMutator.setNumericAttribute(key: String, value: Number) {
    if (value.isWholeNumber()) {
        setLongAttribute(key, value.toLong())
    } else {
        setDoubleAttribute(key, value.toDouble())
    }
}

@Suppress("UNCHECKED_CAST")
private fun AttributesMutator.handleCollection(key: String, root: Any, input: List<*>) {
    when {
        input.isEmpty() -> setStringListAttribute(key, emptyList())
        input.any { it == null } -> setAnyValueAttribute(
            key,
            AnyValue.ListValue(input.map { it.toAnyValue(listOf(root)) })
        )
        input.all { it is String } -> setStringListAttribute(key, input as List<String>)
        input.all { it is Boolean } -> setBooleanListAttribute(key, input as List<Boolean>)
        input.all { it is Long } -> setLongListAttribute(key, input as List<Long>)
        input.all { it is Number } -> setNumericListAttribute(
            key,
            input.filterIsInstance<Number>()
        )
        else -> setAnyValueAttribute(
            key,
            AnyValue.ListValue(input.map { it.toAnyValue(listOf(root)) })
        )
    }
}

private fun AttributesMutator.setNumericListAttribute(key: String, values: List<Number>) {
    if (values.all { it.isWholeNumber() }) {
        setLongListAttribute(key, values.map { it.toLong() })
    } else {
        setDoubleListAttribute(key, values.map { it.toDouble() })
    }
}

private fun Number.isWholeNumber(): Boolean {
    val doubleValue = toDouble()
    return doubleValue.isFinite() && doubleValue == toLong().toDouble()
}

/**
 * One open container on the conversion stack. Children are visited by index and the converted
 * container is assembled incrementally, so no recursion is needed.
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
 * [AttributesMutator] stays in control of depth truncation. Traversal is iterative, so a deeply
 * nested acyclic input doesn't overflow the stack, and containers already on the current path
 * (compared by reference) still convert to [AnyValue.NullValue]. [seedAncestors] carries the
 * containers the caller already consumed into the traversal's initial path.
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
                is Long -> {
                    value = AnyValue.LongValue(current)
                }
                is Double -> {
                    value = AnyValue.DoubleValue(current)
                }
                is Number -> {
                    value = when {
                        current.isWholeNumber() -> {
                            AnyValue.LongValue(current.toLong())
                        }
                        else -> {
                            AnyValue.DoubleValue(current.toDouble())
                        }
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
