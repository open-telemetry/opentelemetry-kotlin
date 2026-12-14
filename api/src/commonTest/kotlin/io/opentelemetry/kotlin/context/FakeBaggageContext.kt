package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.ExperimentalApi

/**
 * Minimal immutable [Context] that only supports storing values.
 */
@OptIn(ExperimentalApi::class)
internal class FakeBaggageContext(
    private val values: Map<ContextKey<*>, Any?> = emptyMap(),
) : Context {

    override fun <T> set(key: ContextKey<T>, value: T?): Context =
        FakeBaggageContext(values + (key to value))

    @Suppress("UNCHECKED_CAST")
    override fun <T> get(key: ContextKey<T>): T? = values[key] as T?

    override fun attach(): Scope = error("Not supported")
}
