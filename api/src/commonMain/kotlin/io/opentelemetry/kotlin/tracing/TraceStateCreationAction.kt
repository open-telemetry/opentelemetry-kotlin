package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.OpenTelemetryDsl

/**
 * Configures the entries of a [TraceState].
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
@OpenTelemetryDsl
public interface TraceStateCreationAction {

    /**
     * Adds an entry. Entries are kept in insertion order. If a key is added twice, its value is
     * replaced and its position is kept. Entries that fail W3C validation, or that would exceed
     * the maximum number of entries, are ignored.
     */
    public fun put(key: String, value: String)

    /**
     * Adds an entry, equivalent to calling [put]: `"vendor" to "value"`.
     *
     * Inside this DSL block, `to` adds an entry instead of creating a [Pair].
     */
    public infix fun String.to(value: String)
}
