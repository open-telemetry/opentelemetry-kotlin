package io.opentelemetry.kotlin.context

/**
 * [Scope] returned when attaching a [Context] did not change the current context.
 */
internal object UnattachedScope : Scope {
    override fun detach(): Boolean = true
}
