package io.opentelemetry.kotlin.attributes

import java.util.IdentityHashMap

internal actual fun <T : Any> identitySet(): IdentitySet<T> = JvmIdentitySet()

private class JvmIdentitySet<T : Any> : IdentitySet<T> {
    private val map = IdentityHashMap<T, Unit>()

    override val size: Int
        get() = map.size

    override fun add(element: T): Boolean = map.put(element, Unit) == null

    override fun remove(element: T): Boolean = map.remove(element) != null

    override fun contains(element: T): Boolean = map.containsKey(element)
}
