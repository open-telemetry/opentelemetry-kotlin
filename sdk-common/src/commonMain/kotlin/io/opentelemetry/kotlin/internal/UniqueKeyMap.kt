package io.opentelemetry.kotlin.internal

import io.opentelemetry.kotlin.attributes.AnyValue

internal fun Map<*, *>.toUniqueKeyMap(convertValue: (Any?) -> AnyValue): Map<String, AnyValue> {
    val result = LinkedHashMap<String, AnyValue>(size)
    val nextSuffix = mutableMapOf<String, Int>()
    for ((key, value) in this) {
        val baseKey = key.toString()
        var candidateKey = baseKey
        var counter = nextSuffix[baseKey] ?: 1
        while (result.containsKey(candidateKey)) {
            candidateKey = "${baseKey}_$counter"
            counter++
        }
        nextSuffix[baseKey] = counter
        result[candidateKey] = convertValue(value)
    }
    return result
}
