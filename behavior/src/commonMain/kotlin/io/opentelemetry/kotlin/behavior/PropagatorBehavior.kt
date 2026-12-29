package io.opentelemetry.kotlin.behavior

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.propagation.TextMapPropagator

/**
 * The context propagators the SDK installs.
 *
 * https://opentelemetry.io/docs/specs/otel/context/api-propagators/
 */
@OptIn(ExperimentalApi::class)
sealed class PropagatorBehavior : Behavior<PropagatorBehavior> {

    /**
     * Runs each of [propagators] in order. Each propagator appears at most once. An empty list
     * installs no propagator, which is what `none` means.
     *
     * https://opentelemetry.io/docs/specs/otel/context/api-propagators/#composite-propagator
     */
    data class Composite(val propagators: List<PropagatorType>) : PropagatorBehavior()

    /** A [TextMapPropagator] supplied directly by the host application. */
    data class Custom(val supplier: () -> TextMapPropagator) : PropagatorBehavior()

    override fun mergeWith(higher: PropagatorBehavior): PropagatorBehavior = higher
}

/**
 * A propagator that config can select by name.
 */
enum class PropagatorType {
    /** W3C Trace Context. */
    TRACE_CONTEXT,

    /** W3C Baggage. */
    BAGGAGE,

    /** B3 single-header format. */
    B3,

    /** B3 multi-header format. */
    B3_MULTI,
}
