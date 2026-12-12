package io.opentelemetry.kotlin

import io.opentelemetry.kotlin.attributes.AnyValue

data class InstrumentationScopeInfoImpl(
    override val name: String,
    override val version: String?,
    override val schemaUrl: String?,
    override val attributes: Map<String, Any>,
    override val droppedAttributesCount: Int = 0,
) : InstrumentationScopeInfo {

    override fun equals(other: Any?): Boolean {
        if (this === other) {
            return true
        }
        if (other !is InstrumentationScopeInfoImpl) {
            return false
        }
        return name == other.name &&
            version == other.version &&
            schemaUrl == other.schemaUrl &&
            droppedAttributesCount == other.droppedAttributesCount &&
            attributesEqual(attributes, other.attributes)
    }

    override fun hashCode(): Int {
        var result = name.hashCode()
        result = 31 * result + (version?.hashCode() ?: 0)
        result = 31 * result + (schemaUrl?.hashCode() ?: 0)
        result = 31 * result + droppedAttributesCount
        result = 31 * result + attributesHashCode(attributes)
        return result
    }

    private fun attributesEqual(left: Map<String, Any>, right: Map<String, Any>): Boolean {
        if (left.size != right.size) {
            return false
        }
        for ((key, value) in left) {
            val otherValue = right[key] ?: return false
            val equal = when {
                value is ByteArray && otherValue is ByteArray -> value.contentEquals(otherValue)
                value is AnyValue && otherValue is AnyValue -> anyValueEquals(value, otherValue)
                value is AnyValue || otherValue is AnyValue -> false
                else -> value == otherValue
            }
            if (!equal) {
                return false
            }
        }
        return true
    }

    private fun attributesHashCode(attributes: Map<String, Any>): Int {
        var result = 0
        for ((key, value) in attributes) {
            val valueHashCode = when (value) {
                is ByteArray -> value.contentHashCode()
                is AnyValue -> anyValueHashCode(value)
                else -> value.hashCode()
            }
            result += key.hashCode() xor valueHashCode
        }
        return result
    }
}

private sealed class HashFrame {
    class ListFrame(val elements: List<AnyValue>) : HashFrame() {
        var index = 0
        var acc = 1
    }

    class MapFrame(val entries: List<Map.Entry<String, AnyValue>>) : HashFrame() {
        var index = 0
        var acc = 0
        var pendingKeyHash = 0
    }
}

private fun anyValueHashCode(root: AnyValue): Int {
    val frames = ArrayDeque<HashFrame>()
    var current = root

    while (true) {
        var hash = 0
        var descend: AnyValue? = null
        when (current) {
            is AnyValue.ListValue -> {
                if (current.value.isEmpty()) {
                    hash = 1
                } else {
                    frames.addLast(HashFrame.ListFrame(current.value))
                    descend = current.value[0]
                }
            }
            is AnyValue.MapValue -> {
                if (current.value.isEmpty()) {
                    hash = 0
                } else {
                    val entries = current.value.entries.toList()
                    val frame = HashFrame.MapFrame(entries)
                    frame.pendingKeyHash = entries[0].key.hashCode()
                    frames.addLast(frame)
                    descend = entries[0].value
                }
            }
            is AnyValue.NullValue,
            is AnyValue.StringValue,
            is AnyValue.BoolValue,
            is AnyValue.LongValue,
            is AnyValue.DoubleValue,
            is AnyValue.BytesValue,
            -> {
                hash = current.hashCode()
            }
        }

        if (descend != null) {
            current = descend
            continue
        }

        var resumed = false
        while (frames.isNotEmpty()) {
            when (val frame = frames.last()) {
                is HashFrame.ListFrame -> {
                    frame.acc = 31 * frame.acc + hash
                    frame.index++
                    if (frame.index < frame.elements.size) {
                        current = frame.elements[frame.index]
                        resumed = true
                    } else {
                        frames.removeLast()
                        hash = frame.acc
                    }
                }
                is HashFrame.MapFrame -> {
                    frame.acc += frame.pendingKeyHash xor hash
                    frame.index++
                    if (frame.index < frame.entries.size) {
                        val next = frame.entries[frame.index]
                        frame.pendingKeyHash = next.key.hashCode()
                        current = next.value
                        resumed = true
                    } else {
                        frames.removeLast()
                        hash = frame.acc
                    }
                }
            }
            if (resumed) {
                break
            }
        }
        if (!resumed) {
            return hash
        }
    }
}

/**
 * One open container pair on the equality stack. Children are compared one pair at a time by
 * index/iterator, so comparing wide containers allocates no per-sibling state and a difference in
 * the first child is detected without touching the rest.
 */
private sealed class EqualsFrame {
    class ListFrame(val left: List<AnyValue>, val right: List<AnyValue>) : EqualsFrame() {
        var index = 0
    }

    class MapFrame(left: Map<String, AnyValue>, val right: Map<String, AnyValue>) : EqualsFrame() {
        val leftEntries: Iterator<Map.Entry<String, AnyValue>> = left.entries.iterator()
    }
}

private fun anyValueEquals(left: AnyValue, right: AnyValue): Boolean {
    val frames = ArrayDeque<EqualsFrame>()
    var a: AnyValue = left
    var b: AnyValue = right

    while (true) {
        when {
            a === b -> {}
            a is AnyValue.ListValue && b is AnyValue.ListValue -> {
                if (a.value.size != b.value.size) {
                    return false
                }
                if (a.value.isNotEmpty()) {
                    frames.addLast(EqualsFrame.ListFrame(a.value, b.value))
                }
            }
            a is AnyValue.MapValue && b is AnyValue.MapValue -> {
                if (a.value.size != b.value.size) {
                    return false
                }
                if (a.value.isNotEmpty()) {
                    frames.addLast(EqualsFrame.MapFrame(a.value, b.value))
                }
            }
            a is AnyValue.ListValue || b is AnyValue.ListValue ||
                a is AnyValue.MapValue || b is AnyValue.MapValue -> {
                return false
            }
            else -> {
                if (a != b) {
                    return false
                }
            }
        }

        var resumed = false
        while (frames.isNotEmpty()) {
            when (val frame = frames.last()) {
                is EqualsFrame.ListFrame -> {
                    val index = frame.index
                    if (index < frame.left.size) {
                        frame.index = index + 1
                        a = frame.left[index]
                        b = frame.right[index]
                        resumed = true
                    } else {
                        frames.removeLast()
                    }
                }
                is EqualsFrame.MapFrame -> {
                    if (frame.leftEntries.hasNext()) {
                        val entry = frame.leftEntries.next()
                        val other = frame.right[entry.key]
                        if (other == null) {
                            return false
                        }
                        a = entry.value
                        b = other
                        resumed = true
                    } else {
                        frames.removeLast()
                    }
                }
            }
            if (resumed) {
                break
            }
        }
        if (!resumed) {
            return true
        }
    }
}
