package io.opentelemetry.kotlin.config.yaml

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.PropagatorBehavior
import io.opentelemetry.kotlin.behavior.PropagatorType
import io.opentelemetry.kotlin.config.schema.model.Propagator
import io.opentelemetry.kotlin.config.schema.model.TextMapPropagator
import io.opentelemetry.kotlin.error.GuardedSdkErrorHandler
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity

/**
 * Maps the `propagator` section of a declarative config file onto the behavior it supplies.
 *
 * https://github.com/open-telemetry/opentelemetry-configuration/blob/main/schema/propagator.yaml
 */
@OptIn(ExperimentalApi::class)
fun Propagator.toBehavior(sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler): PropagatorBehavior {
    val fromComposite = composite.orEmpty().flatMap { it.toTypes() }
    val fromList = compositeList?.let { parseCompositeList(it, sdkErrorHandler) }.orEmpty()
    return PropagatorBehavior.Composite((fromComposite + fromList).distinct())
}

private fun TextMapPropagator.toTypes(): List<PropagatorType> = listOfNotNull(
    tracecontext?.let { PropagatorType.TRACE_CONTEXT },
    baggage?.let { PropagatorType.BAGGAGE },
    b3?.let { PropagatorType.B3 },
    b3multi?.let { PropagatorType.B3_MULTI },
)

private fun parseCompositeList(value: String, sdkErrorHandler: SdkErrorHandler): List<PropagatorType> {
    val names = value.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() && it != NONE }
    val unknown = names.filterNot(KNOWN_PROPAGATORS::containsKey).distinct()
    if (unknown.isNotEmpty()) {
        GuardedSdkErrorHandler(sdkErrorHandler).onError(
            SdkError.ApiMisuse(
                api = "propagator.composite_list",
                message = "Unknown propagators ${unknown.joinToString { "'$it'" }}; ignoring",
                severity = SdkErrorSeverity.WARNING,
            )
        )
    }
    return names.mapNotNull(KNOWN_PROPAGATORS::get)
}

private const val NONE = "none"

@OptIn(ExperimentalApi::class)
private val KNOWN_PROPAGATORS = mapOf(
    "tracecontext" to PropagatorType.TRACE_CONTEXT,
    "baggage" to PropagatorType.BAGGAGE,
    "b3" to PropagatorType.B3,
    "b3multi" to PropagatorType.B3_MULTI,
)
