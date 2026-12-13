package io.opentelemetry.kotlin.attributes

import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.identityHashCode

internal actual fun <T : Any> identitySet(): IdentitySet<T> = NativeIdentitySet()

@OptIn(ExperimentalNativeApi::class)
private class IdentityKey<T : Any>(val value: T) {
    override fun equals(other: Any?): Boolean = other is IdentityKey<*> && value === other.value

    override fun hashCode(): Int = value.identityHashCode()
}

private class NativeIdentitySet<T : Any> : IdentitySet<T> {
    private val set = HashSet<IdentityKey<T>>()

    override val size: Int
        get() = set.size

    override fun add(element: T): Boolean = set.add(IdentityKey(element))

    override fun remove(element: T): Boolean = set.remove(IdentityKey(element))

    override fun contains(element: T): Boolean = set.contains(IdentityKey(element))
}
