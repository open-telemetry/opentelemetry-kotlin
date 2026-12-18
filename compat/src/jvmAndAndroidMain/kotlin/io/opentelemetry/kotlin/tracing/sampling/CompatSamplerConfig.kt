package io.opentelemetry.kotlin.tracing.sampling

import io.opentelemetry.kotlin.COMPAT_DEFAULT_TIMEOUT_MS
import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaAlwaysRecordSampler
import io.opentelemetry.kotlin.aliases.OtelJavaCompletableResultCode
import io.opentelemetry.kotlin.aliases.OtelJavaComposableSampler
import io.opentelemetry.kotlin.aliases.OtelJavaCompositeSampler
import io.opentelemetry.kotlin.aliases.OtelJavaSampler
import io.opentelemetry.kotlin.attributes.AttributesMutator
import io.opentelemetry.kotlin.attributes.CompatAttributesModel
import io.opentelemetry.kotlin.attributes.compatAttributes
import io.opentelemetry.kotlin.context.toOtelKotlinContext
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.init.ComposableRuleBasedConfigDsl
import io.opentelemetry.kotlin.init.SamplerConfigDsl
import io.opentelemetry.kotlin.tracing.ext.toOtelKotlinSpanKind
import io.opentelemetry.kotlin.tracing.ext.toOtelKotlinSpanLink
import java.util.IdentityHashMap
import io.opentelemetry.sdk.extension.incubator.trace.samplers.SamplingPredicate as OtelJavaSamplingPredicate

/**
 * Provides the built-in samplers backed by opentelemetry-java.
 */
@OptIn(ExperimentalApi::class)
internal class CompatSamplerConfig(
    private val sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
    private val timeoutMsProvider: () -> Long = { COMPAT_DEFAULT_TIMEOUT_MS },
) : SamplerConfigDsl {

    private val adaptersBySampler = IdentityHashMap<Sampler, OtelJavaSampler>()

    override fun alwaysOn(): Sampler = SamplerAdapter(OtelJavaSampler.alwaysOn())

    override fun alwaysOff(): Sampler = SamplerAdapter(OtelJavaSampler.alwaysOff())

    override fun alwaysRecord(root: Sampler): Sampler {
        val javaRoot = root.toOtelJavaSampler()
        return SamplerAdapter(
            ShutdownForwardingOtelJavaSampler(
                OtelJavaAlwaysRecordSampler.create(javaRoot),
                listOf(javaRoot),
            ),
            timeoutMsProvider,
        )
    }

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
    ): Sampler {
        val javaRoot = root.toOtelJavaSampler()
        val javaRemoteSampled = remoteParentSampled.toOtelJavaSampler()
        val javaRemoteNotSampled = remoteParentNotSampled.toOtelJavaSampler()
        val javaLocalSampled = localParentSampled.toOtelJavaSampler()
        val javaLocalNotSampled = localParentNotSampled.toOtelJavaSampler()
        val built = OtelJavaSampler.parentBasedBuilder(javaRoot)
            .setRemoteParentSampled(javaRemoteSampled)
            .setRemoteParentNotSampled(javaRemoteNotSampled)
            .setLocalParentSampled(javaLocalSampled)
            .setLocalParentNotSampled(javaLocalNotSampled)
            .build()
        return SamplerAdapter(
            ShutdownForwardingOtelJavaSampler(
                built,
                listOf(
                    javaRoot,
                    javaRemoteSampled,
                    javaRemoteNotSampled,
                    javaLocalSampled,
                    javaLocalNotSampled,
                ),
            ),
            timeoutMsProvider,
        )
    }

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

    private fun Sampler.toOtelJavaSampler(): OtelJavaSampler = when (this) {
        is SamplerAdapter -> impl
        else -> adaptersBySampler.getOrPut(this) {
            OtelJavaSamplerAdapter(this, sdkErrorHandler, timeoutMsProvider)
        }
    }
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

private class IdentityKey(val value: Any) {
    override fun equals(other: Any?): Boolean = other is IdentityKey && value === other.value
    override fun hashCode(): Int = System.identityHashCode(value)
}

private class ShutdownForwardingOtelJavaSampler(
    private val delegate: OtelJavaSampler,
    delegates: List<OtelJavaSampler>,
) : OtelJavaSampler by delegate {
    internal val leafDelegates: List<OtelJavaSampler> = delegates
        .flatMap { (it as? ShutdownForwardingOtelJavaSampler)?.leafDelegates ?: listOf(it) }
        .distinctBy { IdentityKey((it as? OtelJavaSamplerAdapter)?.delegate ?: it) }

    override fun shutdown(): OtelJavaCompletableResultCode =
        OtelJavaCompletableResultCode.ofAll(leafDelegates.map { it.shutdown() })
}

private fun ComposableSampler.toOtelJavaComposableSampler(sdkErrorHandler: SdkErrorHandler): OtelJavaComposableSampler =
    when (this) {
        is OtelJavaBackedComposableSampler -> impl
        else -> KotlinComposableSamplerAdapter(this, sdkErrorHandler)
    }
