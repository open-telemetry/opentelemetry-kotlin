package io.opentelemetry.kotlin.context

/**
 * The [Scope] returned when the underlying storage failed to attach.
 */
internal object FallbackScope : Scope {
    override fun detach(): Boolean = true
}
