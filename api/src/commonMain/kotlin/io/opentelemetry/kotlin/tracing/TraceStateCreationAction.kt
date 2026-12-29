package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.OpenTelemetryDsl

/**
 * Configures the entries of a [TraceState].
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@OpenTelemetryDsl
public interface TraceStateCreationAction {

    /**
     * Adds an entry. Entries are kept in insertion order, up to a maximum of 32 entries. If a key
     * is added twice, its value is replaced and its position is kept. Entries that fail W3C
     * validation, or new keys added after 32 entries are already present, are ignored. The first
     * entry in the process that fails W3C validation is reported to the SDK error handler as API
     * misuse; later ones are not.
     */
    public fun put(key: String, value: String)

    /**
     * Adds an entry, equivalent to calling [put]: `"vendor" to "value"`.
     *
     * Inside this DSL block, `to` adds an entry instead of creating a [Pair].
     */
    public infix fun String.to(value: String)
}
