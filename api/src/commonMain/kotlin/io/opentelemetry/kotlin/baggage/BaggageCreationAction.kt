package io.opentelemetry.kotlin.baggage

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.OpenTelemetryDsl

/**
 * DSL receiver for assembling a [Baggage] instance.
 *
 * Obtained via [Baggage.create]; callers configure entries using [put] and [remove] inside the
 * DSL block. The resulting [Baggage] is returned by [Baggage.create] once the block completes.
 *
 * https://opentelemetry.io/docs/specs/otel/baggage/api/#baggage-builder
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
@OpenTelemetryDsl
public interface BaggageCreationAction {

    /**
     * Adds an entry to the baggage. If [name] already has an entry, its value and
     * metadata are replaced.
     *
     * [metadata] is the raw metadata string per the OpenTelemetry specification; an
     * empty string indicates no metadata.
     */
    public fun put(name: String, value: String, metadata: String = "")

    /**
     * Removes the entry for [name], if present.
     */
    public fun remove(name: String)
}
