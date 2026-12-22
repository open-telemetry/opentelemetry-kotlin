package io.opentelemetry.kotlin.tracing.sampling

import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.behavior.tracing.SamplerBehavior
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.factory.hexToByteArray
import io.opentelemetry.kotlin.init.SamplerConfigImpl
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.sampling.SamplingResult.Decision
import kotlin.test.Test
import kotlin.test.assertEquals

internal class SamplerBehaviorMappingTest {

    private val samplerDsl = SamplerConfigImpl()

    private fun contextWithParent(sampled: Boolean, isRemote: Boolean): Context {
        val parentSpanContext = SpanContext.create("12345678901234567890123456789012", "1234567890123456") {
            isSampled = sampled
            this.isRemote = isRemote
        }
        val parentSpan = Span.nonRecording(parentSpanContext)
        return Span.storeInContext(Context.root(), parentSpan)
    }

    private fun sample(
        sampler: Sampler,
        context: Context = Context.root(),
    ): SamplingResult = sampler.shouldSample(
        context = context,
        traceIdBytes = ZERO_TRACE_ID,
        name = "span",
        spanKind = SpanKind.INTERNAL,
        attributes = AttributesModel(),
        links = emptyList(),
    )

    /** Maps [SamplerBehavior.AlwaysOn] to AlwaysOnSampler. */
    @Test
    fun alwaysOnMapsToAlwaysOnSampler() {
        val sampler = samplerDsl.toSampler(SamplerBehavior.AlwaysOn)
        assertEquals("AlwaysOnSampler", sampler.description)
        assertEquals(Decision.RECORD_AND_SAMPLE, sample(sampler).decision)
    }

    /** Maps [SamplerBehavior.AlwaysOff] to AlwaysOffSampler. */
    @Test
    fun alwaysOffMapsToAlwaysOffSampler() {
        val sampler = samplerDsl.toSampler(SamplerBehavior.AlwaysOff)
        assertEquals("AlwaysOffSampler", sampler.description)
        assertEquals(Decision.DROP, sample(sampler).decision)
    }

    /** Maps [SamplerBehavior.Probability] to a sampler that keeps every span at ratio 1.0. */
    @Test
    fun probabilityMapsToProbabilitySampler() {
        val sampler = samplerDsl.toSampler(SamplerBehavior.Probability(1.0))
        assertEquals(Decision.RECORD_AND_SAMPLE, sample(sampler).decision)
        assertEquals(Decision.DROP, sample(samplerDsl.toSampler(SamplerBehavior.Probability(0.0))).decision)
    }

    /**
     * An empty [SamplerBehavior.ParentBased] fills each child with the spec default
     * (AlwaysOn for sampled/root, AlwaysOff for not-sampled).
     */
    @Test
    fun emptyParentBasedUsesSchemaChildDefaults() {
        val sampler = samplerDsl.toSampler(SamplerBehavior.ParentBased())
        assertEquals(parentBasedDescription(root = "AlwaysOnSampler"), sampler.description)
    }

    /**
     * A [SamplerBehavior.ParentBased] that sets only `root` keeps the spec defaults for
     * all other parent-based scenarios (remote/local and sampled/not sampled).
     */
    @Test
    fun omittedParentBasedChildrenKeepDefaults() {
        val sampler = samplerDsl.toSampler(
            SamplerBehavior.ParentBased(root = SamplerBehavior.AlwaysOff)
        )
        assertEquals(parentBasedDescription(root = "AlwaysOffSampler"), sampler.description)
    }

    /**
     * Each ParentBased child maps even when it is the opposite of the spec default,
     * which `shouldSample` then honors for all five parent cases.
     */
    @Test
    fun invertedParentBasedChildrenAreMapped() {
        val sampler = samplerDsl.toSampler(
            SamplerBehavior.ParentBased(
                root = SamplerBehavior.AlwaysOff,
                remoteParentSampled = SamplerBehavior.AlwaysOff,
                remoteParentNotSampled = SamplerBehavior.AlwaysOn,
                localParentSampled = SamplerBehavior.AlwaysOff,
                localParentNotSampled = SamplerBehavior.AlwaysOn,
            )
        )

        assertEquals(
            parentBasedDescription(
                root = "AlwaysOffSampler",
                remoteParentSampled = "AlwaysOffSampler",
                remoteParentNotSampled = "AlwaysOnSampler",
                localParentSampled = "AlwaysOffSampler",
                localParentNotSampled = "AlwaysOnSampler",
            ),
            sampler.description
        )
        assertEquals(Decision.DROP, sample(sampler).decision)
        assertEquals(
            Decision.DROP,
            sample(sampler, contextWithParent(sampled = true, isRemote = true)).decision,
        )
        assertEquals(
            Decision.RECORD_AND_SAMPLE,
            sample(sampler, contextWithParent(sampled = false, isRemote = true)).decision,
        )
        assertEquals(
            Decision.DROP,
            sample(sampler, contextWithParent(sampled = true, isRemote = false)).decision,
        )
        assertEquals(
            Decision.RECORD_AND_SAMPLE,
            sample(sampler, contextWithParent(sampled = false, isRemote = false)).decision,
        )
    }

    /**
     * Nested [SamplerBehavior.ParentBased] is mapped recursively: the inner root
     * decides when there is no parent; outer child defaults still apply with a parent.
     */
    @Test
    fun nestedParentBasedMapsRecursively() {
        val sampler = samplerDsl.toSampler(
            SamplerBehavior.ParentBased(
                root = SamplerBehavior.ParentBased(root = SamplerBehavior.AlwaysOff)
            )
        )

        assertEquals(
            parentBasedDescription(
                root = parentBasedDescription(root = "AlwaysOffSampler")
            ),
            sampler.description
        )
        assertEquals(Decision.DROP, sample(sampler).decision)
        assertEquals(
            Decision.RECORD_AND_SAMPLE,
            sample(sampler, contextWithParent(sampled = true, isRemote = true)).decision,
        )
    }

    /** Maps AlwaysOnSampler to [SamplerBehavior.AlwaysOn]. */
    @Test
    fun alwaysOnSamplerMapsToAlwaysOnBehavior() {
        assertEquals(
            SamplerBehavior.AlwaysOn,
            samplerDsl.mapToBehavior(AlwaysOnSampler, NoopSdkErrorHandler)
        )
    }

    /** Maps AlwaysOffSampler to [SamplerBehavior.AlwaysOff]. */
    @Test
    fun alwaysOffSamplerMapsToAlwaysOffBehavior() {
        assertEquals(
            SamplerBehavior.AlwaysOff,
            samplerDsl.mapToBehavior(AlwaysOffSampler, NoopSdkErrorHandler)
        )
    }

    /** Maps a sampler that keeps every span at ratio 1.0 to a [SamplerBehavior.Probability] . */
    @Test
    fun probabilitySamplerMapsToProbabilityBehavior() {
        assertEquals(
            SamplerBehavior.Probability(1.0),
            samplerDsl.mapToBehavior(
                ProbabilitySampler(1.0, NoopSdkErrorHandler),
                NoopSdkErrorHandler
            ),
        )
    }

    @Test
    fun parentBasedSamplerMapsToParentBasedBehavior() {
        assertEquals(
            SamplerBehavior.ParentBased(
                root = SamplerBehavior.AlwaysOn,
                remoteParentSampled = SamplerBehavior.AlwaysOff,
                remoteParentNotSampled = SamplerBehavior.AlwaysOn,
                localParentSampled = SamplerBehavior.AlwaysOff,
                localParentNotSampled = SamplerBehavior.AlwaysOn,
            ),
            samplerDsl.mapToBehavior(
                ParentBasedSampler(
                    root = AlwaysOnSampler,
                    remoteParentSampled = AlwaysOffSampler,
                    remoteParentNotSampled = AlwaysOnSampler,
                    localParentSampled = AlwaysOffSampler,
                    localParentNotSampled = AlwaysOnSampler,
                ),
                NoopSdkErrorHandler
            ),
        )
    }

    private companion object {
        val ZERO_TRACE_ID = "00000000000000000000000000000000".hexToByteArray()

        fun parentBasedDescription(
            root: String,
            remoteParentSampled: String = "AlwaysOnSampler",
            remoteParentNotSampled: String = "AlwaysOffSampler",
            localParentSampled: String = "AlwaysOnSampler",
            localParentNotSampled: String = "AlwaysOffSampler",
        ): String =
            "ParentBased{" +
                "root:$root," +
                "remoteParentSampled:$remoteParentSampled," +
                "remoteParentNotSampled:$remoteParentNotSampled," +
                "localParentSampled:$localParentSampled," +
                "localParentNotSampled:$localParentNotSampled" +
                "}"
    }
}
