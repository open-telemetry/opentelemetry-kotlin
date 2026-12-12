package io.opentelemetry.kotlin.attributes

@JsName("Set")
private external class JsSet {
    val size: Int
    fun add(value: Any?): JsSet
    fun delete(value: Any?): Boolean
    fun has(value: Any?): Boolean
}

internal actual fun <T : Any> identitySet(): IdentitySet<T> = JsIdentitySet()

private class JsIdentitySet<T : Any> : IdentitySet<T> {
    private val set = JsSet()

    override val size: Int
        get() = set.size

    override fun add(element: T): Boolean {
        if (set.has(element)) {
            return false
        }
        set.add(element)
        return true
    }

    override fun remove(element: T): Boolean = set.delete(element)

    override fun contains(element: T): Boolean = set.has(element)
}
