package io.opentelemetry.kotlin.propagation

import io.opentelemetry.kotlin.ExperimentalApi

@OptIn(ExperimentalApi::class)
internal object MapTextMapGetter : TextMapGetter<Map<String, String>> {
    override fun keys(carrier: Map<String, String>): Collection<String> = carrier.keys

    override fun get(carrier: Map<String, String>, key: String): String? =
        carrier.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value

    override fun getAll(carrier: Map<String, String>, key: String): List<String> =
        carrier.entries.filter { it.key.equals(key, ignoreCase = true) }.map { it.value }
}

@OptIn(ExperimentalApi::class)
internal object MutableMapTextMapSetter : TextMapSetter<MutableMap<String, String>> {
    override fun set(carrier: MutableMap<String, String>, key: String, value: String) {
        carrier[key] = value
    }
}
