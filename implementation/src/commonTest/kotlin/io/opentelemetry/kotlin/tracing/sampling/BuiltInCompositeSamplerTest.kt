package io.opentelemetry.kotlin.tracing.sampling

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.attributes.AttributeContainer
import io.opentelemetry.kotlin.attributes.AttributesModel
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.factory.hexToByteArray
import io.opentelemetry.kotlin.init.SamplerConfigImpl
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.TraceState
import io.opentelemetry.kotlin.tracing.model.SpanLink
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class BuiltInCompositeSamplerTest {

    private val samplerDsl = SamplerConfigImpl()

    private val traceId = "000000000000000000ffffffffffffff"

    @Test
    fun `composable probability quantizes original probability for decisions and tracestate`() {
        val sampler = samplerDsl.composite { composableProbability(65544.25 / (1L shl 56)) }
        val sampled = sampler.sample(traceId = "000000000000000000fffffffffefff0")
        assertEquals(SamplingResult.Decision.RECORD_AND_SAMPLE, sampled.decision)
        assertEquals("th:fffffffffefff", sampled.traceState.get("ot"))

        val dropped = sampler.sample(traceId = "000000000000000000fffffffffeffef")
        assertEquals(SamplingResult.Decision.DROP, dropped.decision)
        assertNull(dropped.traceState.get("ot"))
    }

    @Test
    fun `composable probability uses rounded threshold for decisions and tracestate`() {
        val sampler = samplerDsl.composite { composableProbability(0.1) }
        val sampled = sampler.sample(traceId = "000000000000000000e6660000000000")
        assertEquals(SamplingResult.Decision.RECORD_AND_SAMPLE, sampled.decision)
        assertEquals("th:e666", sampled.traceState.get("ot"))

        val dropped = sampler.sample(traceId = "000000000000000000e665ffffffffff")
        assertEquals(SamplingResult.Decision.DROP, dropped.decision)
        assertNull(dropped.traceState.get("ot"))
    }

    private fun contextWithParent(sampled: Boolean, isRemote: Boolean, otValue: String? = null): Context {
        val parentSpanContext = SpanContext.create("12345678901234567890123456789012", "1234567890123456") {
            isSampled = sampled
            this.isRemote = isRemote
            if (otValue != null) {
                traceState { put("ot", otValue) }
            }
        }
        val parentSpan = Span.nonRecording(parentSpanContext)
        return Span.storeInContext(Context.root(), parentSpan)
    }

    private fun Sampler.sample(
        context: Context = Context.root(),
        traceId: String = this@BuiltInCompositeSamplerTest.traceId,
    ): SamplingResult =
        shouldSample(context, traceId.hexToByteArray(), "span", SpanKind.INTERNAL, AttributesModel(), emptyList())

    private fun ComposableSampler.intent(context: Context = Context.root()): SamplingIntent =
        getSamplingIntent(context, "span", SpanKind.INTERNAL, AttributesModel(), emptyList())

    private fun fakeComposableSampler(intent: SamplingIntent): ComposableSampler =
        object : ComposableSampler {
            override fun getSamplingIntent(
                context: Context,
                name: String,
                spanKind: SpanKind,
                attributes: AttributeContainer,
                links: List<SpanLink>
            ) = intent

            override val description = "Fake"
        }

    @Test
    fun `always samples when delegate is composableAlwaysOn`() {
        val result = samplerDsl.composite { composableAlwaysOn() }.sample()
        assertEquals(SamplingResult.Decision.RECORD_AND_SAMPLE, result.decision)
        assertEquals("th:0", result.traceState.get("ot"))
        assertTrue(result.attributes.attributes.isEmpty())
    }

    @Test
    fun `records ot entry when parent tracestate already has 32 other entries`() {
        val parentSpanContext = SpanContext.create("12345678901234567890123456789012", "1234567890123456") {
            isSampled = true
            isRemote = true
            traceState {
                for (i in 1..32) {
                    put("k$i", "v$i")
                }
            }
        }
        val parentContext = Span.storeInContext(Context.root(), Span.nonRecording(parentSpanContext))
        val result = samplerDsl.composite { composableAlwaysOn() }.sample(context = parentContext)

        assertEquals(SamplingResult.Decision.RECORD_AND_SAMPLE, result.decision)
        assertEquals("th:0", result.traceState.get("ot"))
        assertEquals(32, result.traceState.asMap().size)
        assertNull(result.traceState.get("k32"))
    }

    @Test
    fun `never samples when delegate is composableAlwaysOff`() {
        val result = samplerDsl.composite { composableAlwaysOff() }.sample()
        assertEquals(SamplingResult.Decision.DROP, result.decision)
        assertNull(result.traceState.get("ot"))
        assertTrue(result.attributes.attributes.isEmpty())
    }

    @Test
    fun `composableProbability with ratio 0 behaves like composableAlwaysOff`() {
        val result = samplerDsl.composite { composableProbability(0.0) }.sample()
        assertEquals(SamplingResult.Decision.DROP, result.decision)
    }

    @Test
    fun `composableProbability below the minimum ratio behaves like composableAlwaysOff`() {
        listOf(1e-20, MIN_SAMPLING_RATIO / 2).forEach { ratio ->
            assertSame(ComposableAlwaysOffSampler, samplerDsl.composableProbability(ratio), "ratio $ratio")
            val result = samplerDsl.composite { composableProbability(ratio) }.sample()
            assertEquals(SamplingResult.Decision.DROP, result.decision, "ratio $ratio")
        }
    }

    @Test
    fun `composableProbability reports adjustedCountReliable true per spec`() {
        assertTrue(samplerDsl.composableProbability(0.5).intent().adjustedCountReliable)
    }

    @Test
    fun `always samples when delegate is composableProbability at ratio 1 and publishes threshold`() {
        val result = samplerDsl.composite { composableProbability(1.0) }.sample()
        assertEquals(SamplingResult.Decision.RECORD_AND_SAMPLE, result.decision)
        assertEquals("th:0", result.traceState.get("ot"))
    }

    @Test
    fun `samples using trace id derived randomness when delegate is composableProbability`() {
        val result = samplerDsl.composite { composableProbability(0.5) }
            .sample(traceId = "000000000000000000ffffffffffffff")
        assertEquals(SamplingResult.Decision.RECORD_AND_SAMPLE, result.decision)
        assertEquals("th:8", result.traceState.get("ot"))
    }

    @Test
    fun `drops using trace id derived randomness when delegate is composableProbability`() {
        val result = samplerDsl.composite { composableProbability(0.5) }
            .sample(traceId = "ffffffffffffffffff00000000000000")
        assertEquals(SamplingResult.Decision.DROP, result.decision)
        assertNull(result.traceState.get("ot"))
    }

    @Test
    fun `rewrites stale parent threshold when delegate is composableProbability`() {
        val result = samplerDsl.composite { composableProbability(0.5) }.sample(
            context = contextWithParent(sampled = true, isRemote = true, otValue = "th:123"),
            traceId = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
        )
        assertEquals("th:8", result.traceState.get("ot"))
    }

    @Test
    fun `decision matches injected randomness when delegate reports adjustedCountReliable false`() {
        val seed = 42L
        val threshold = thresholdFromRatio(0.5)
        val expectedRandomValue = Random(seed).nextLong() and 0x00FFFFFFFFFFFFFFL
        val expectedDecision = if (threshold <= expectedRandomValue) {
            SamplingResult.Decision.RECORD_AND_SAMPLE
        } else {
            SamplingResult.Decision.DROP
        }

        val unreliableDelegate = fakeComposableSampler(
            SamplingIntentImpl(threshold = threshold, adjustedCountReliable = false)
        )
        val result = CompositeSampler(unreliableDelegate, FakeSdkErrorHandler(), random = Random(seed)).sample()

        assertEquals(expectedDecision, result.decision)
        assertNull(result.traceState.get("ot"))
    }

    @Test
    fun `delegates to root when delegate is composableParentThreshold and there is no valid parent`() {
        val result = samplerDsl.composite { composableParentThreshold(root = composableAlwaysOn()) }.sample()
        assertEquals(SamplingResult.Decision.RECORD_AND_SAMPLE, result.decision)
    }

    @Test
    fun `propagates parent threshold when delegate is composableParentThreshold`() {
        val result = samplerDsl.composite { composableParentThreshold(root = composableAlwaysOff()) }
            .sample(context = contextWithParent(sampled = true, isRemote = true, otValue = "th:8"))
        assertEquals(SamplingResult.Decision.RECORD_AND_SAMPLE, result.decision)
        assertEquals("th:8", result.traceState.get("ot"))
    }

    @Test
    fun `propagates parent threshold consistent with the parent rv via composableParentThreshold`() {
        val result = samplerDsl.composite { composableParentThreshold(root = composableAlwaysOff()) }
            .sample(context = contextWithParent(sampled = true, isRemote = true, otValue = "rv:ffffffffffffff;th:f"))
        assertEquals(SamplingResult.Decision.RECORD_AND_SAMPLE, result.decision)
        assertEquals("rv:ffffffffffffff;th:f", result.traceState.get("ot"))
    }

    @Test
    fun `erases a parent threshold that disagrees with a sampled parent via composableParentThreshold`() {
        // The parent's randomness (0x90123456789012) is below th:f, so the threshold says "drop".
        val result = samplerDsl.composite { composableParentThreshold(root = composableAlwaysOff()) }
            .sample(context = contextWithParent(sampled = true, isRemote = true, otValue = "th:f"))
        assertEquals(SamplingResult.Decision.RECORD_AND_SAMPLE, result.decision)
        assertNull(result.traceState.get("ot"))
    }

    @Test
    fun `erases a parent threshold that disagrees with a dropped parent via composableParentThreshold`() {
        // The parent's randomness (0x90123456789012) is at least th:8, so the threshold says "sample".
        val result = samplerDsl.composite { composableParentThreshold(root = composableAlwaysOn()) }
            .sample(context = contextWithParent(sampled = false, isRemote = true, otValue = "th:8"))
        assertEquals(SamplingResult.Decision.DROP, result.decision)
        assertNull(result.traceState.get("ot"))
    }

    @Test
    fun `does not publish threshold when parent sampled without a threshold via composableParentThreshold`() {
        val result = samplerDsl.composite { composableParentThreshold(root = composableAlwaysOff()) }
            .sample(context = contextWithParent(sampled = true, isRemote = true))
        assertEquals(SamplingResult.Decision.RECORD_AND_SAMPLE, result.decision)
        assertNull(result.traceState.get("ot"))
    }

    @Test
    fun `drops when parent not sampled without a threshold via composableParentThreshold`() {
        val result = samplerDsl.composite { composableParentThreshold(root = composableAlwaysOn()) }
            .sample(context = contextWithParent(sampled = false, isRemote = true))
        assertEquals(SamplingResult.Decision.DROP, result.decision)
        assertNull(result.traceState.get("ot"))
    }

    @Test
    fun `annotates sampled spans via composableAnnotating`() {
        val annotating = samplerDsl.composableAnnotating(samplerDsl.composableProbability(0.5)) {
            setStringAttribute("sampling.rule", "half")
            setLongAttribute("sampling.priority", 1)
        }
        val result = samplerDsl.composite { annotating }.sample()

        assertEquals(SamplingResult.Decision.RECORD_AND_SAMPLE, result.decision)
        assertEquals("th:8", result.traceState.get("ot"))
        assertEquals(mapOf("sampling.rule" to "half", "sampling.priority" to 1L), result.attributes.attributes)
        assertTrue(annotating.intent().adjustedCountReliable)
    }

    @Test
    fun `does not annotate dropped spans via composableAnnotating`() {
        val result = samplerDsl.composite {
            composableAnnotating(composableAlwaysOff()) { setStringAttribute("sampling.rule", "off") }
        }.sample()
        assertEquals(SamplingResult.Decision.DROP, result.decision)
        assertTrue(result.attributes.attributes.isEmpty())
    }

    @Test
    fun `keeps sampled decision without attributes when attributesProvider throws`() {
        val errorHandler = FakeSdkErrorHandler()
        val delegate = fakeComposableSampler(
            SamplingIntentImpl(
                threshold = 0,
                adjustedCountReliable = true,
                attributesProvider = { error("boom") },
            )
        )
        val result = CompositeSampler(delegate, errorHandler).sample()
        assertEquals(SamplingResult.Decision.RECORD_AND_SAMPLE, result.decision)
        assertEquals("th:0", result.traceState.get("ot"))
        assertTrue(result.attributes.attributes.isEmpty())
        assertEquals("boom", errorHandler.userCodeErrors.single().cause.message)
    }

    @Test
    fun `keeps existing ot value when traceStateProvider throws`() {
        val errorHandler = FakeSdkErrorHandler()
        val delegate = fakeComposableSampler(
            SamplingIntentImpl(
                threshold = 0,
                adjustedCountReliable = false,
                traceStateProvider = { _, _ -> error("boom") },
            )
        )
        val result = CompositeSampler(delegate, errorHandler).sample(
            context = contextWithParent(sampled = true, isRemote = true, otValue = "rv:a0000000000000"),
        )
        assertEquals(SamplingResult.Decision.RECORD_AND_SAMPLE, result.decision)
        assertEquals("rv:a0000000000000", result.traceState.get("ot"))
        assertEquals("boom", errorHandler.userCodeErrors.single().cause.message)
    }

    @Test
    fun `keeps non-ot entries returned by traceStateProvider`() {
        val delegate = fakeComposableSampler(
            SamplingIntentImpl(
                threshold = 0,
                adjustedCountReliable = false,
                traceStateProvider = { traceState, _ -> traceState.put("vendor", "value") },
            )
        )
        val result = CompositeSampler(delegate, FakeSdkErrorHandler()).sample(
            context = contextWithParent(sampled = true, isRemote = true, otValue = "rv:a0000000000000"),
        )
        assertEquals("value", result.traceState.get("vendor"))
        assertEquals("rv:a0000000000000", result.traceState.get("ot"))
    }

    @Test
    fun `ignores ot changes made by traceStateProvider`() {
        val delegate = fakeComposableSampler(
            SamplingIntentImpl(
                threshold = 0,
                adjustedCountReliable = true,
                traceStateProvider = { traceState, _ -> traceState.put("ot", "rv:b0000000000000;th:4") },
            )
        )
        val result = CompositeSampler(delegate, FakeSdkErrorHandler()).sample(
            context = contextWithParent(sampled = true, isRemote = true, otValue = "rv:a0000000000000"),
        )
        assertEquals("rv:a0000000000000;th:0", result.traceState.get("ot"))
    }

    @Test
    fun `merges delegate attributes via composableAnnotating`() {
        val traceStateProvider: (TraceState, SamplingResult.Decision) -> TraceState =
            { traceState, _ -> traceState.put("vendor", "value") }
        val delegate = fakeComposableSampler(
            SamplingIntentImpl(
                threshold = 0,
                adjustedCountReliable = true,
                attributesProvider = {
                    AttributesModel().apply {
                        setStringAttribute("sampling.rule", "from-delegate")
                        setStringAttribute("delegate.only", "kept")
                    }
                },
                traceStateProvider = traceStateProvider,
            )
        )
        val annotating = ComposableAnnotatingSampler(delegate) {
            setStringAttribute("sampling.rule", "from-annotation")
        }
        val result = CompositeSampler(annotating, FakeSdkErrorHandler()).sample()

        assertEquals(
            mapOf("sampling.rule" to "from-annotation", "delegate.only" to "kept"),
            result.attributes.attributes,
        )
        assertSame(traceStateProvider, annotating.intent().traceStateProvider)
    }

    @Test
    fun `preserves whole doubles when merging via composableAnnotating`() {
        val delegate = fakeComposableSampler(
            SamplingIntentImpl(
                threshold = 0,
                adjustedCountReliable = true,
                attributesProvider = {
                    AttributesModel().apply { setDoubleAttribute("delegate.double", 2.0) }
                },
            )
        )
        val annotating = ComposableAnnotatingSampler(delegate) {
            setDoubleListAttribute("annotation.doubles", listOf(1.0, 2.0))
        }
        val result = CompositeSampler(annotating, FakeSdkErrorHandler()).sample()
        assertEquals(
            mapOf("delegate.double" to 2.0, "annotation.doubles" to listOf(1.0, 2.0)),
            result.attributes.attributes,
        )
    }
}
