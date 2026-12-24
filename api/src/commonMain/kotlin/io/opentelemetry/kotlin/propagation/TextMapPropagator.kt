package io.opentelemetry.kotlin.propagation

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ThreadSafe
import io.opentelemetry.kotlin.context.Context

/**
 * Injects and extracts cross-cutting concern values as string key/value pairs into
 * carriers that travel across process boundaries.
 *
 * https://opentelemetry.io/docs/specs/otel/context/api-propagators/#textmap-propagator
 */
@ThreadSafe
public interface TextMapPropagator {

    /**
     * Returns the field names this propagator reads and writes.
     * Used by callers to extract relevant fields from carriers.
     */
    public fun fields(): Collection<String>

    /**
     * Injects propagated fields from [context] into [carrier] using [setter].
     */
    @OptIn(ExperimentalApi::class)
    public fun <T> inject(context: Context, carrier: T, setter: TextMapSetter<T>)

    /**
     * Extracts propagated fields from [carrier] using [getter] and returns a new
     * [Context] with those values merged in.
     */
    @OptIn(ExperimentalApi::class)
    public fun <T> extract(context: Context, carrier: T, getter: TextMapGetter<T>): Context

    public companion object {

        /**
         * A [TextMapPropagator] that injects and extracts the
         * [io.opentelemetry.kotlin.tracing.SpanContext] of the current span using the W3C Trace Context
         * `traceparent` and `tracestate` headers.
         *
         * This does not require an [io.opentelemetry.kotlin.OpenTelemetry] instance. It doesn't consult
         * [io.opentelemetry.kotlin.OpenTelemetry.propagator], so it keeps working when the SDK is disabled.
         *
         * https://www.w3.org/TR/trace-context/
         */
        public val w3cTraceContext: TextMapPropagator = W3CTraceContextPropagator.guarded()

        /**
         * A [TextMapPropagator] that injects and extracts [io.opentelemetry.kotlin.baggage.Baggage]
         * using the W3C Baggage `baggage` header.
         *
         * This does not require an [io.opentelemetry.kotlin.OpenTelemetry] instance. It doesn't consult
         * [io.opentelemetry.kotlin.OpenTelemetry.propagator], so it keeps working when the SDK is disabled.
         *
         * https://www.w3.org/TR/baggage/
         */
        public val w3cBaggage: TextMapPropagator = W3CBaggagePropagator.guarded()

        /**
         * A [TextMapPropagator] that injects nothing, extracts nothing (returning the supplied
         * context unchanged) and declares no fields.
         *
         * This does not require an [io.opentelemetry.kotlin.OpenTelemetry] instance. It doesn't consult
         * [io.opentelemetry.kotlin.OpenTelemetry.propagator], so it keeps working when the SDK is disabled.
         *
         * https://opentelemetry.io/docs/specs/otel/context/api-propagators/#global-propagators
         */
        public val noop: TextMapPropagator = NoopTextMapPropagator

        /**
         * Returns a [TextMapPropagator] that sequentially delegates to each of [propagators]. Injection
         * invokes every delegate in order, extraction threads the context through each delegate in order,
         * and the declared fields are the de-duplicated union of each delegate's fields. If a delegate
         * throws, it is skipped and the remaining delegates still run.
         *
         * This does not require an [io.opentelemetry.kotlin.OpenTelemetry] instance. It doesn't consult
         * [io.opentelemetry.kotlin.OpenTelemetry.propagator], so it keeps working when the SDK is disabled.
         *
         * https://opentelemetry.io/docs/specs/otel/context/api-propagators/#composite-propagator
         */
        public fun composite(vararg propagators: TextMapPropagator): TextMapPropagator =
            CompositeTextMapPropagator(propagators.map(TextMapPropagator::guarded))
    }
}
