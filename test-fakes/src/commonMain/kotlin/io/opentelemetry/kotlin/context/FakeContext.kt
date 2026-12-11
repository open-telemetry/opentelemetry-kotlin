package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.baggage.Baggage
import io.opentelemetry.kotlin.baggage.FakeBaggage

class FakeContext(
    val attrs: Map<ContextKey<*>, Any?> = emptyMap(),
    private val onAttach: () -> Unit = {},
    private val onDetach: () -> Boolean = { true },
) : Context {

    override fun <T> set(key: ContextKey<T>, value: T?): Context {
        return FakeContext(attrs + (key to value), onAttach, onDetach)
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T> get(key: ContextKey<T>): T? = attrs[key] as T?

    override fun attach(): Scope {
        onAttach()
        return FakeScope(onDetach)
    }

    override fun storeBaggage(baggage: Baggage): Context =
        FakeContext(attrs, onAttach, onDetach)

    override val baggage: Baggage
        get() = FakeBaggage()

    override fun clearBaggage(): Context = FakeContext(attrs, onAttach, onDetach)
}
