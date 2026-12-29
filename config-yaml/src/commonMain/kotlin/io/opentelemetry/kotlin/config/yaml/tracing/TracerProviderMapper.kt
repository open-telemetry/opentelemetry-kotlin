package io.opentelemetry.kotlin.config.yaml.tracing

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.tracing.TracerProviderBehavior
import io.opentelemetry.kotlin.config.schema.model.TracerProvider
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps the `tracer_provider` section onto its behavior.
 */
@OptIn(ExperimentalApi::class)
fun TracerProvider.toBehavior(sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler): TracerProviderBehavior {
    val behavior = TracerProviderBehavior(
        spanLimits = limits?.toBehavior(sdkErrorHandler),
        processors = processors.toBehavior(sdkErrorHandler),
        sampler = sampler?.toBehavior(sdkErrorHandler),
        idGenerator = idGenerator?.toBehavior(),
    )
    return behavior
}
