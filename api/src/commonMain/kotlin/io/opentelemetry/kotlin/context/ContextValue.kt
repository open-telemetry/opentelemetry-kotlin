package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.baggage.Baggage

@OptIn(ExperimentalApi::class)
private val BAGGAGE_KEY: ContextKey<Baggage> = ContextKey.create("otel-kotlin-baggage")

@OptIn(ExperimentalApi::class)
private val EMPTY_BAGGAGE: Baggage = Baggage.empty

/**
 * Immutable [Context] backed by a map. Equality is by reference.
 *
 * [attach] dispatches to the storage that [storageSource] supplies. Derived contexts share the
 * same [storageSource] instance.
 */
@OptIn(ExperimentalApi::class)
internal class ContextValue(
    private val storageSource: CurrentContextStorageSource,
    private val values: Map<ContextKey<*>, Any?> = emptyMap(),
) : Context {

    override fun <T> set(key: ContextKey<T>, value: T?): Context =
        ContextValue(storageSource, values + (key to value))

    @Suppress("UNCHECKED_CAST")
    override fun <T> get(key: ContextKey<T>): T? = values[key] as? T

    override fun attach(): Scope = storageSource.installed()?.attach(this) ?: UnattachedScope

    override fun storeBaggage(baggage: Baggage): Context = set(BAGGAGE_KEY, baggage)

    override val baggage: Baggage
        get() = get(BAGGAGE_KEY) ?: EMPTY_BAGGAGE

    override fun clearBaggage(): Context = set(BAGGAGE_KEY, null)
}
