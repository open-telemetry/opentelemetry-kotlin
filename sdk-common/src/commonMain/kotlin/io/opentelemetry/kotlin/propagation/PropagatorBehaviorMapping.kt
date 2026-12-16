package io.opentelemetry.kotlin.propagation

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.PropagatorBehavior
import io.opentelemetry.kotlin.behavior.PropagatorType
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.guardOrDefault

/**
 * Creates the [TextMapPropagator] described by this behavior. Returns [noop] when no propagator is
 * configured, no listed propagator is supported, or a custom supplier throws.
 *
 * A custom propagator is wrapped so that failures in user code are reported to [sdkErrorHandler]
 * instead of throwing.
 */
@OptIn(ExperimentalApi::class)
public fun PropagatorBehavior?.toTextMapPropagator(
    sdkErrorHandler: SdkErrorHandler,
    noop: TextMapPropagator = TextMapPropagator.noop,
): TextMapPropagator = when (this) {
    null -> noop
    is PropagatorBehavior.Custom ->
        sdkErrorHandler.guardOrDefault(noop, "Failed to create TextMapPropagator, using noop") {
            supplier().guarded(sdkErrorHandler)
        }
    is PropagatorBehavior.Composite -> toTextMapPropagator(sdkErrorHandler, noop)
}

@Suppress("SpreadOperator")
@OptIn(ExperimentalApi::class)
private fun PropagatorBehavior.Composite.toTextMapPropagator(
    sdkErrorHandler: SdkErrorHandler,
    noop: TextMapPropagator,
): TextMapPropagator {
    val delegates = propagators.distinct().mapNotNull { it.toTextMapPropagator(sdkErrorHandler) }
    return when (delegates.size) {
        0 -> noop
        1 -> delegates.single()
        else -> TextMapPropagator.composite(*delegates.toTypedArray())
    }
}

@OptIn(ExperimentalApi::class)
private fun PropagatorType.toTextMapPropagator(sdkErrorHandler: SdkErrorHandler): TextMapPropagator? =
    when (this) {
        PropagatorType.TRACE_CONTEXT -> TextMapPropagator.w3cTraceContext
        PropagatorType.BAGGAGE -> TextMapPropagator.w3cBaggage
        PropagatorType.B3, PropagatorType.B3_MULTI -> reportUnsupported(sdkErrorHandler)
    }

private fun PropagatorType.reportUnsupported(sdkErrorHandler: SdkErrorHandler): TextMapPropagator? {
    sdkErrorHandler.onError(
        SdkError.ApiMisuse(
            api = "propagator",
            message = "Ignoring propagator $this: B3 cannot be selected by name yet. Add the " +
                "propagator-b3 artifact and configure propagator { TextMapPropagator.b3() } instead.",
            severity = SdkErrorSeverity.WARNING,
        )
    )
    return null
}
