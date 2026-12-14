package io.opentelemetry.kotlin.baggage

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ThreadSafe
import io.opentelemetry.kotlin.context.Context

/**
 * An immutable set of name/value pairs that can be propagated across process boundaries.
 *
 * All mutating operations return a new [Baggage] instance, leaving the original unchanged.
 *
 * Use [Baggage.create] to create a [Baggage], or [Baggage.empty] for the empty [Baggage].
 *
 * https://opentelemetry.io/docs/specs/otel/baggage/api/
 */
@ExperimentalApi
@ThreadSafe
public interface Baggage {

    /**
     * Returns the value associated with [name], or null if [name] is not present.
     */
    public fun getValue(name: String): String?

    /**
     * Returns all baggage entries as an immutable map keyed by entry name.
     */
    public fun asMap(): Map<String, BaggageEntry>

    /**
     * Returns a new [Baggage] containing the given [name]/[value] pair with [metadata].
     *
     * [metadata] is the raw metadata string per the OpenTelemetry specification; an empty string
     * indicates no metadata. If an entry for [name] already exists its value and metadata are
     * replaced.
     */
    public fun put(name: String, value: String, metadata: String = ""): Baggage

    /**
     * Returns a new [Baggage] without the entry for [name].
     *
     * If [name] is not present the same [Baggage] instance is returned.
     */
    public fun remove(name: String): Baggage

    public companion object {

        /**
         * The empty [Baggage], which contains no entries.
         *
         * This does not require an [io.opentelemetry.kotlin.OpenTelemetry] instance: the Baggage
         * API is fully functional in the absence of an installed SDK.
         *
         * https://opentelemetry.io/docs/specs/otel/baggage/api/
         */
        @ExperimentalApi
        public val empty: Baggage
            get() = emptyBaggage()

        /**
         * Creates a [Baggage] by configuring entries inside the [action] DSL block. Omitting
         * [action] returns [empty]. If [action] throws, [empty] is returned and the exception is
         * reported.
         *
         * This does not require an [io.opentelemetry.kotlin.OpenTelemetry] instance: the Baggage
         * API is fully functional in the absence of an installed SDK.
         *
         * https://opentelemetry.io/docs/specs/otel/baggage/api/
         */
        @ExperimentalApi
        public fun create(action: (BaggageCreationAction.() -> Unit)? = null): Baggage =
            createBaggageImpl(action)

        /**
         * Returns the [Baggage] stored in [context], or [empty] if none is present.
         *
         * https://opentelemetry.io/docs/specs/otel/baggage/api/#context-interaction
         */
        @ExperimentalApi
        public fun fromContext(context: Context): Baggage = baggageFromContext(context)

        /**
         * Returns a new [Context] derived from [context] with [baggage] stored under a
         * pre-defined key. Any [Baggage] already in [context] is replaced.
         *
         * https://opentelemetry.io/docs/specs/otel/baggage/api/#context-interaction
         */
        @ExperimentalApi
        public fun storeInContext(context: Context, baggage: Baggage): Context =
            storeBaggageInContext(context, baggage)

        /**
         * Returns a new [Context] derived from [context] with all baggage entries removed.
         *
         * https://opentelemetry.io/docs/specs/otel/baggage/api/#clear-baggage-in-the-context
         */
        @ExperimentalApi
        public fun clearFromContext(context: Context): Context = clearBaggageFromContext(context)

        /**
         * Returns the [Baggage] stored in [Context.current], or [empty] if none is present.
         *
         * https://opentelemetry.io/docs/specs/otel/baggage/api/#context-interaction
         */
        @ExperimentalApi
        public fun current(): Baggage = fromContext(Context.current())
    }
}
