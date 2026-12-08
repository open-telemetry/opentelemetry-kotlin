package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ThreadSafe
import io.opentelemetry.kotlin.context.Context

/**
 * A Tracer is responsible for creating spans.
 *
 * https://opentelemetry.io/docs/specs/otel/trace/api/#tracer
 */
@ExperimentalApi
@ThreadSafe
public interface Tracer {

    /**
     * Returns whether a span should be created based on the provided parameters.
     *
     * This method allows callers to avoid the cost of creating spans that will be dropped by
     * returning false if a span shouldn't be created. This should be invoked each time before
     * calling [startSpan] to ensure an up-to-date response.
     *
     * @return true if a span should be created
     *
     * https://opentelemetry.io/docs/specs/otel/trace/api/#enabled
     */
    public fun enabled(): Boolean

    /**
     * Creates a new span. A span must have a non-empty, non-blank name, and can optionally include:
     *
     * @param parentContext - a context object containing the parent span. If this is not set
     * explicitly, the current context via [io.opentelemetry.kotlin.context.Context.current] will be used.
     * @param spanKind - the kind of span. Defaults to [SpanKind.INTERNAL].
     * @param startTimestamp - the start time of the span in nanoseconds since the Unix epoch. Defaults to 0,
     * which means the current time. Any value <= 0 is treated as the current time.
     * @param spanType - optional identifier of the class of span, as defined by semantic conventions
     * (e.g. `http.client.request`). It is expected to uniquely identify the structure of the span
     * (name format, kind, attributes, error conditions, operation scope) and MUST have low cardinality.
     * It MUST conform to the [span type syntax](https://opentelemetry.io/docs/specs/otel/trace/api/#span-type-syntax):
     * a case-sensitive ASCII string of at most 255 characters that starts with a letter and only contains
     * letters, digits, `_` and `.`.
     * An empty value is equivalent to null, which means no span type.
     * @param action - an action that allows attributes, links, and events to be added to the span. It
     * is possible to add these after span creation too, but it is preferred to add them before if possible.
     *
     * https://opentelemetry.io/docs/specs/otel/trace/api/#span
     */
    public fun startSpan(
        name: String,
        parentContext: Context? = null,
        spanKind: SpanKind = SpanKind.INTERNAL,
        startTimestamp: Long = 0,
        spanType: String? = null,
        action: (SpanCreationAction.() -> Unit)? = null
    ): Span
}
