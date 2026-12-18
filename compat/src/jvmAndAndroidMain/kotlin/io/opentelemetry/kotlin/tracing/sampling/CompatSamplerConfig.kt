package io.opentelemetry.kotlin.tracing.sampling

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaAlwaysRecordSampler
import io.opentelemetry.kotlin.aliases.OtelJavaComposableSampler
import io.opentelemetry.kotlin.aliases.OtelJavaCompositeSampler
import io.opentelemetry.kotlin.aliases.OtelJavaSampler
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.attributes.CompatAttributesModel
import io.opentelemetry.kotlin.attributes.compatAttributes
import io.opentelemetry.kotlin.context.toOtelKotlinContext
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.init.ComposableRuleBasedConfigDsl
import io.opentelemetry.kotlin.init.SamplerConfigDsl
import io.opentelemetry.kotlin.tracing.ext.toOtelKotlinSpanKind
import io.opentelemetry.kotlin.tracing.ext.toOtelKotlinSpanLink
import io.opentelemetry.sdk.extension.incubator.trace.samplers.SamplingPredicate as OtelJavaSamplingPredicate

/**
 * Provides the built-in samplers backed by opentelemetry-java.
 */
@OptIn(ExperimentalApi::class)
internal class CompatSamplerConfig(private val sdkErrorHandler: SdkErrorHandler) : SamplerConfigDsl {

    override fun alwaysOn(): Sampler = SamplerAdapter(OtelJavaSampler.alwaysOn())

    override fun alwaysOff(): Sampler = SamplerAdapter(OtelJavaSampler.alwaysOff())

    override fun alwaysRecord(root: Sampler): Sampler =
        SamplerAdapter(OtelJavaAlwaysRecordSampler.create(root.toOtelJavaSampler(sdkErrorHandler)))

    override fun probability(ratio: Double): Sampler {
        // opentelemetry-java does not reject out-of-range ratios, but silently drops spans.
        // fail here so we can fallback to the default sampler.
        require(ratio in 0.0..1.0) { "ratio must be between 0 and 1, got $ratio" }
        return SamplerAdapter(OtelJavaCompositeSampler.wrap(OtelJavaComposableSampler.probability(ratio)))
    }

    override fun parentBased(
        root: Sampler,
        remoteParentSampled: Sampler,
        remoteParentNotSampled: Sampler,
        localParentSampled: Sampler,
        localParentNotSampled: Sampler,
    ): Sampler = SamplerAdapter(
        OtelJavaSampler.parentBasedBuilder(root.toOtelJavaSampler(sdkErrorHandler))
            .setRemoteParentSampled(remoteParentSampled.toOtelJavaSampler(sdkErrorHandler))
            .setRemoteParentNotSampled(remoteParentNotSampled.toOtelJavaSampler(sdkErrorHandler))
            .setLocalParentSampled(localParentSampled.toOtelJavaSampler(sdkErrorHandler))
            .setLocalParentNotSampled(localParentNotSampled.toOtelJavaSampler(sdkErrorHandler))
            .build()
    )

    override fun composite(block: SamplerConfigDsl.() -> ComposableSampler): Sampler =
        SamplerAdapter(OtelJavaCompositeSampler.wrap(block().toOtelJavaComposableSampler(sdkErrorHandler)))

    override fun composableAlwaysOn(): ComposableSampler =
        OtelJavaBackedComposableSampler(OtelJavaComposableSampler.alwaysOn())

    override fun composableAlwaysOff(): ComposableSampler =
        OtelJavaBackedComposableSampler(OtelJavaComposableSampler.alwaysOff())

    override fun composableProbability(ratio: Double): ComposableSampler {
        // opentelemetry-java does not reject out-of-range ratios, but silently drops spans.
        // fail here so we can fallback to the default sampler.
        require(ratio in 0.0..1.0) { "ratio must be between 0 and 1, got $ratio" }
        return OtelJavaBackedComposableSampler(OtelJavaComposableSampler.probability(ratio))
    }

    override fun composableParentThreshold(root: ComposableSampler): ComposableSampler =
        OtelJavaBackedComposableSampler(OtelJavaComposableSampler.parentThreshold(root.toOtelJavaComposableSampler(sdkErrorHandler)))

    override fun composableAnnotating(
        delegate: ComposableSampler,
        attributes: AttributesMutator.() -> Unit,
    ): ComposableSampler = OtelJavaBackedComposableSampler(
        OtelJavaComposableSampler.annotating(
            delegate.toOtelJavaComposableSampler(sdkErrorHandler),
            compatAttributes(attributes).otelJavaAttributes(),
        )
    )

    override fun composableRuleBased(block: ComposableRuleBasedConfigDsl.() -> Unit): ComposableSampler =
        OtelJavaBackedComposableSampler(CompatComposableRuleBasedConfig(this, sdkErrorHandler).apply(block).build())
}

@OptIn(ExperimentalApi::class)
private class CompatComposableRuleBasedConfig(
    private val dsl: SamplerConfigDsl,
    private val sdkErrorHandler: SdkErrorHandler,
) : ComposableRuleBasedConfigDsl, SamplerConfigDsl by dsl {

    private val builder = OtelJavaComposableSampler.ruleBasedBuilder()

    override fun rule(predicate: SamplingPredicate, sampler: SamplerConfigDsl.() -> ComposableSampler) {
        builder.add(
            predicate.toOtelJavaSamplingPredicate(sdkErrorHandler),
            dsl.sampler().toOtelJavaComposableSampler(sdkErrorHandler),
        )
    }

    fun build(): OtelJavaComposableSampler = builder.build()
}

private fun SamplingPredicate.toOtelJavaSamplingPredicate(sdkErrorHandler: SdkErrorHandler): OtelJavaSamplingPredicate =
    OtelJavaSamplingPredicate { parentContext, name, spanKind, attributes, parentLinks ->
        sdkErrorHandler.guardOrDefault(false, "SamplingPredicate.matches failed") {
            matches(
                parentContext.toOtelKotlinContext(),
                name,
                spanKind.toOtelKotlinSpanKind(),
                CompatAttributesModel(attributes.toBuilder()),
                parentLinks.map { it.toOtelKotlinSpanLink() },
            )
        }
    }

private fun Sampler.toOtelJavaSampler(sdkErrorHandler: SdkErrorHandler): OtelJavaSampler = when (this) {
    is SamplerAdapter -> impl
    else -> OtelJavaSamplerAdapter(this, sdkErrorHandler)
}

private fun ComposableSampler.toOtelJavaComposableSampler(sdkErrorHandler: SdkErrorHandler): OtelJavaComposableSampler =
    when (this) {
        is OtelJavaBackedComposableSampler -> impl
        else -> KotlinComposableSamplerAdapter(this, sdkErrorHandler)
    }
