package io.opentelemetry.kotlin.attributes

/**
 * Set keyed strictly by reference identity (`===`) without invoking structural `equals` or
 * `hashCode`.
 */
internal interface IdentitySet<T : Any> {
    val size: Int
    fun add(element: T): Boolean
    fun remove(element: T): Boolean
    operator fun contains(element: T): Boolean
}

internal expect fun <T : Any> identitySet(): IdentitySet<T>
