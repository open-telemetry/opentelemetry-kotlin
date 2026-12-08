package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.ThreadSafe

/**
 * A key that identifies a value in a [Context].
 *
 * Keys are compared by reference, so [ContextKey.create] returns a distinct key on every call even
 * when given the same name. The name is used for debugging only and does not identify the
 * value.
 *
 * In practice, this means you MUST retain the [ContextKey] instance and use it as a shared constant.
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ThreadSafe
public interface ContextKey<T> {

    public companion object {

        /**
         * Creates a new [ContextKey] with the given name. The name is used for debugging and does NOT
         * uniquely identify values - use the [ContextKey] itself for that.
         *
         * [T] represents the type of the value that is stored in the context.
         *
         * https://opentelemetry.io/docs/specs/otel/context/#create-a-key
         */
        public fun <T> create(name: String): ContextKey<T> = NamedContextKey(name)
    }
}

private class NamedContextKey<T>(private val name: String) : ContextKey<T> {
    override fun toString() = name
}
