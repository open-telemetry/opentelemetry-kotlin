package io.opentelemetry.kotlin.init

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.ImplementationRestricted
import io.opentelemetry.kotlin.tracing.TracerConfigurator
import io.opentelemetry.kotlin.tracing.export.SpanProcessor
import io.opentelemetry.kotlin.tracing.sampling.Sampler

/**
 * Defines configuration for the [io.opentelemetry.kotlin.tracing.TracerProvider].
 */
@SubclassOptInRequired(ImplementationRestricted::class)
@ExperimentalApi
@ConfigDsl
public interface TracerProviderConfigDsl : ResourceConfigDsl {

    /**
     * The span limits configuration for this tracer provider.
     */
    public fun spanLimits(action: SpanLimitsConfigDsl.() -> Unit)

    /**
     * Configures how spans should be processed and exported. If this is called more than once, the last call is
     * used and a warning is reported. Combine several processors with `compositeSpanProcessor`.
     */
    public fun export(action: ExportConfigDsl.() -> SpanProcessor)

    /**
     * Configures the strategy that should be used for sampling.
     */
    public fun sampler(action: SamplerConfigDsl.() -> Sampler)

    /**
     * Configures behavior of the tracer.
     */
    public fun tracerConfigurator(configurator: TracerConfigurator)
}
