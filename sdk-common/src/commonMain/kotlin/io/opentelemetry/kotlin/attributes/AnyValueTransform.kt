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
 *
 * Traversal is iterative, so a value nested arbitrarily deeper than [maxDepth] doesn't overflow the
 * stack.
 */
public fun AnyValue.transform(
    maxDepth: Int = DEFAULT_ATTRIBUTE_VALUE_DEPTH_LIMIT,
    leaf: (AnyValue) -> AnyValue = { it },
): AnyValue = transformAll(maxDepth, sanitize = leaf)

public const val DEFAULT_ATTRIBUTE_VALUE_DEPTH_LIMIT: Int = 64

/**
 * One open container on the transformation stack. Children are visited by index and the rebuilt
 * container is assembled incrementally, so no recursion is needed.
 */
private class Frame(
    val source: AnyValue,
    val keys: List<String>?,
    values: List<AnyValue>,
) {
    val values: List<AnyValue> = values.toList()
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

private fun AnyValue.transformAll(maxDepth: Int, sanitize: (AnyValue) -> AnyValue): AnyValue {
    val frames = ArrayDeque<Frame>()
    val activePath = identitySet<AnyValue>()
    var current: AnyValue = this

    while (true) {
        var value: AnyValue = current
        var descend: AnyValue? = null
        when (current) {
            is AnyValue.ListValue -> when {
                current in activePath || (maxDepth >= 0 && activePath.size >= maxDepth) -> {
                    value = AnyValue.NullValue
                }
                else -> {
                    // Snapshot first: iterating here keeps hostile inputs throwing inside the caller's
                    // guard, exactly like the previous recursive `value.map` did.
                    val children: List<AnyValue> = current.value.toList()
                    when {
                        children.isEmpty() -> {
                            value = AnyValue.ListValue(emptyList())
                        }
                        else -> {
                            frames.addLast(Frame(source = current, keys = null, values = children))
                            activePath.add(current)
                            descend = children.first()
                        }
                    }
                }
            }
            is AnyValue.MapValue -> when {
                current in activePath || (maxDepth >= 0 && activePath.size >= maxDepth) -> {
                    value = AnyValue.NullValue
                }
                else -> {
                    val entries: List<Map.Entry<String, AnyValue>> = current.value.entries.toList()
                    when {
                        entries.isEmpty() -> {
                            value = AnyValue.MapValue(emptyMap())
                        }
                        else -> {
                            frames.addLast(Frame(source = current, keys = entries.map { it.key }, values = entries.map { it.value }))
                            activePath.add(current)
                            descend = entries.first().value
                        }
                    }
                }
            }
            is AnyValue.BytesValue -> sanitize(current).let { result ->
                value = when {
                    result === current -> AnyValue.BytesValue(current.value.copyOf())
                    else -> result
                }
            }
            is AnyValue.StringValue -> value = sanitize(current)
            else -> value = current
        }

        if (descend == null) {
            // Unwind completed containers until one still has a pending child or the stack drains.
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
                        activePath.remove(frame.source)
                        finalValue = frame.build()
                    }
                }
            }
            when {
                !resumed -> return finalValue
            }
        } else {
            current = descend
        }
    }
}
