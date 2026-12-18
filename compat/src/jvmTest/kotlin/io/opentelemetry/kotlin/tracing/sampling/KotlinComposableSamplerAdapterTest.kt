package io.opentelemetry.kotlin.tracing.sampling

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaAttributeKey
import io.opentelemetry.kotlin.aliases.OtelJavaAttributes
import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaSamplingDecision
import io.opentelemetry.kotlin.aliases.OtelJavaSamplingIntent
import io.opentelemetry.kotlin.aliases.OtelJavaSpanKind
import io.opentelemetry.kotlin.aliases.OtelJavaTraceState
import io.opentelemetry.kotlin.attributes.AttributeContainer
import io.opentelemetry.kotlin.attributes.AttributeValue
import io.opentelemetry.kotlin.attributes.CompatAttributesModel
import io.opentelemetry.kotlin.attributes.TypedAttributeContainer
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.sdkGuard
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.TraceState
import io.opentelemetry.kotlin.tracing.ext.toOtelKotlinSpanKind
import io.opentelemetry.kotlin.tracing.ext.toOtelKotlinTraceState
import io.opentelemetry.kotlin.tracing.model.SpanLink
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val NEVER_SAMPLE_THRESHOLD: Long = 1L shl 56

@OptIn(ExperimentalApi::class)
internal class KotlinComposableSamplerAdapterTest {

    @Test
    fun `description delegates to the kotlin sampler`() {
        val delegate = FakeComposableSampler(description = "custom description")
        val adapter = KotlinComposableSamplerAdapter(delegate)

        assertEquals("custom description", adapter.getDescription())
    }

    @Test
    fun `null threshold maps to the never sample sentinel`() {
        val delegate = FakeComposableSampler(
            intent = FakeSamplingIntent(threshold = null),
        )
        val adapter = KotlinComposableSamplerAdapter(delegate)

        val intent = adapter.sample()

        assertEquals(NEVER_SAMPLE_THRESHOLD, intent.threshold)
    }

    @Test
    fun `non null threshold and reliability are preserved`() {
        val delegate = FakeComposableSampler(
            intent = FakeSamplingIntent(
                threshold = 7L,
                adjustedCountReliable = false,
            ),
        )
        val adapter = KotlinComposableSamplerAdapter(delegate)

        val intent = adapter.sample()

        assertEquals(7L, intent.threshold)
        assertFalse(intent.isAdjustedCountReliable)
    }

    @Test
    fun `missing attributes provider yields empty java attributes`() {
        val delegate = FakeComposableSampler(
            intent = FakeSamplingIntent(attributesProvider = null),
        )
        val adapter = KotlinComposableSamplerAdapter(delegate)

        val intent = adapter.sample()

        assertTrue(intent.attributes.isEmpty)
    }

    @Test
    fun `non compat attribute container from provider is converted to java attributes`() {
        val nonCompatAttributes = object : AttributeContainer {
            override val attributes: Map<String, Any> =
                mapOf("foo" to "bar")
        }

        val delegate = FakeComposableSampler(
            intent = FakeSamplingIntent(
                attributesProvider = { nonCompatAttributes },
            ),
        )

        val intent = KotlinComposableSamplerAdapter(delegate).sample()

        assertEquals(
            "bar",
            intent.attributes.get(OtelJavaAttributeKey.stringKey("foo")),
        )
    }

    @Test
    fun `compat attribute container from provider is forwarded`() {
        val compatAttributes = CompatAttributesModel()
        compatAttributes.setStringAttribute("foo", "bar")

        val delegate = FakeComposableSampler(
            intent = FakeSamplingIntent(
                attributesProvider = { compatAttributes },
            ),
        )

        val intent = KotlinComposableSamplerAdapter(delegate).sample()

        assertEquals(
            "bar",
            intent.attributes.get(OtelJavaAttributeKey.stringKey("foo")),
        )
    }

    @Test
    fun `typed container preserves empty long list type`() {
        val typedAttributes = object : TypedAttributeContainer {
            override val attributes: Map<String, Any> =
                mapOf("numbers" to emptyList<Long>())

            override val typedAttributes: Map<String, AttributeValue> =
                mapOf(
                    "numbers" to AttributeValue.LongList(emptyList()),
                )
        }

        val delegate = FakeComposableSampler(
            intent = FakeSamplingIntent(
                attributesProvider = { typedAttributes },
            ),
        )

        val intent = KotlinComposableSamplerAdapter(delegate).sample()

        assertEquals(
            emptyList<Long>(),
            intent.attributes.get(
                OtelJavaAttributeKey.longArrayKey("numbers"),
            ),
        )
    }

    @Test
    fun `missing trace state provider yields an identity updater`() {
        val delegate = FakeComposableSampler(
            intent = FakeSamplingIntent(traceStateProvider = null),
        )
        val adapter = KotlinComposableSamplerAdapter(delegate)

        val intent = adapter.sample()
        val defaultTraceState = OtelJavaTraceState.getDefault()

        assertEquals(
            defaultTraceState,
            intent.traceStateUpdater?.apply(
                defaultTraceState,
                OtelJavaSamplingDecision.DROP,
            ),
        )
    }

    @Test
    fun `trace state provider is applied through the updater`() {
        var observedTraceState: TraceState? = null
        var observedDecision: SamplingResult.Decision? = null

        val delegate = FakeComposableSampler(
            intent = FakeSamplingIntent(
                traceStateProvider = { traceState, decision ->
                    observedTraceState = traceState
                    observedDecision = decision
                    traceState.put("th", "1")
                },
            ),
        )

        val intent = KotlinComposableSamplerAdapter(delegate).sample()

        val result = intent.traceStateUpdater?.apply(
            OtelJavaTraceState.getDefault(),
            OtelJavaSamplingDecision.RECORD_ONLY,
        )

        assertEquals("1", result?.get("th"))
        assertEquals(
            SamplingResult.Decision.RECORD_ONLY,
            observedDecision,
        )
        assertEquals(emptyMap(), observedTraceState?.asMap())
    }

    @Test
    fun `context name and span kind are forwarded to the delegate`() {
        val delegate = FakeComposableSampler()
        val adapter = KotlinComposableSamplerAdapter(delegate)

        adapter.getSamplingIntent(
            OtelJavaContext.root(),
            "my-span",
            OtelJavaSpanKind.SERVER,
            OtelJavaAttributes.empty(),
            emptyList(),
        )

        assertEquals("my-span", delegate.lastName)
        assertEquals(
            OtelJavaSpanKind.SERVER.toOtelKotlinSpanKind(),
            delegate.lastSpanKind,
        )
    }

    @Test
    fun `throwing getSamplingIntent is reported as user code error`() {
        val delegate = object : ComposableSampler {
            override val description: String = "HostileComposableSampler"

            override fun getSamplingIntent(
                context: Context,
                name: String,
                spanKind: SpanKind,
                attributes: AttributeContainer,
                links: List<SpanLink>,
            ): SamplingIntent = error("boom")
        }

        val adapter = KotlinComposableSamplerAdapter(delegate)

        assertUserCodeFailure {
            adapter.sample()
        }
    }

    @Test
    fun `throwing sampling intent getter is reported as user code error`() {
        val hostileIntent = object : SamplingIntent by FakeSamplingIntent() {
            override val threshold: Long?
                get() = error("boom")
        }

        val adapter = KotlinComposableSamplerAdapter(
            FakeComposableSampler(intent = hostileIntent),
        )

        assertUserCodeFailure {
            adapter.sample()
        }
    }

    @Test
    fun `throwing attributes provider is reported as user code error`() {
        val delegate = FakeComposableSampler(
            intent = FakeSamplingIntent(
                attributesProvider = { error("boom") },
            ),
        )

        val adapter = KotlinComposableSamplerAdapter(delegate)

        assertUserCodeFailure {
            adapter.sample()
        }
    }

    @Test
    fun `throwing trace state provider is reported as user code error`() {
        val delegate = FakeComposableSampler(
            intent = FakeSamplingIntent(
                traceStateProvider = { _, _ -> error("boom") },
            ),
        )

        val adapter = KotlinComposableSamplerAdapter(delegate)

        assertUserCodeFailure {
            val intent = adapter.sample()

            intent.traceStateUpdater?.apply(
                OtelJavaTraceState.getDefault(),
                OtelJavaSamplingDecision.RECORD_ONLY,
            )
        }
    }

    @Test
    fun `throwing attribute container getter is reported as user code error`() {
        val hostileAttributes = object : AttributeContainer {
            override val attributes: Map<String, Any>
                get() = error("boom")
        }

        val delegate = FakeComposableSampler(
            intent = FakeSamplingIntent(
                attributesProvider = { hostileAttributes },
            ),
        )

        val adapter = KotlinComposableSamplerAdapter(delegate)

        assertUserCodeFailure {
            adapter.sample()
        }
    }

    @Test
    fun `throwing attribute map iterator is reported as user code error`() {
        val hostileMap = object : AbstractMap<String, Any>() {
            override val entries: Set<Map.Entry<String, Any>>
                get() = error("boom")
        }

        val hostileAttributes = object : AttributeContainer {
            override val attributes: Map<String, Any> = hostileMap
        }

        val delegate = FakeComposableSampler(
            intent = FakeSamplingIntent(
                attributesProvider = { hostileAttributes },
            ),
        )

        val adapter = KotlinComposableSamplerAdapter(delegate)

        assertUserCodeFailure {
            adapter.sample()
        }
    }

    @Test
    fun `throwing attribute value toString is reported as user code error`() {
        val hostileValue = object {
            override fun toString(): String = error("boom")
        }

        val hostileAttributes = object : AttributeContainer {
            override val attributes: Map<String, Any> =
                mapOf("hostile" to hostileValue)
        }

        val delegate = FakeComposableSampler(
            intent = FakeSamplingIntent(
                attributesProvider = { hostileAttributes },
            ),
        )

        val adapter = KotlinComposableSamplerAdapter(delegate)

        assertUserCodeFailure {
            adapter.sample()
        }
    }

    @Test
    fun `throwing trace state asMap is reported as user code error`() {
        val originalState = OtelJavaTraceState.getDefault()
            .toOtelKotlinTraceState()

        val hostileState = object : TraceState by originalState {
            override fun asMap(): Map<String, String> =
                error("boom")
        }

        val delegate = FakeComposableSampler(
            intent = FakeSamplingIntent(
                traceStateProvider = { _, _ -> hostileState },
            ),
        )

        val adapter = KotlinComposableSamplerAdapter(delegate)

        assertUserCodeFailure {
            val intent = adapter.sample()

            intent.traceStateUpdater?.apply(
                OtelJavaTraceState.getDefault(),
                OtelJavaSamplingDecision.RECORD_ONLY,
            )
        }
    }

    @Test
    fun `throwing trace state map iterator is reported as user code error`() {
        val originalState = OtelJavaTraceState.getDefault()
            .toOtelKotlinTraceState()

        val hostileMap = object : AbstractMap<String, String>() {
            override val entries: Set<Map.Entry<String, String>> =
                object : AbstractSet<Map.Entry<String, String>>() {
                    override val size: Int = 1

                    override fun iterator(): Iterator<Map.Entry<String, String>> =
                        error("boom")
                }
        }

        val hostileState = object : TraceState by originalState {
            override fun asMap(): Map<String, String> = hostileMap
        }

        val delegate = FakeComposableSampler(
            intent = FakeSamplingIntent(
                traceStateProvider = { _, _ -> hostileState },
            ),
        )

        val adapter = KotlinComposableSamplerAdapter(delegate)

        assertUserCodeFailure {
            val intent = adapter.sample()

            intent.traceStateUpdater?.apply(
                OtelJavaTraceState.getDefault(),
                OtelJavaSamplingDecision.RECORD_ONLY,
            )
        }
    }

    private fun KotlinComposableSamplerAdapter.sample(): OtelJavaSamplingIntent =
        getSamplingIntent(
            OtelJavaContext.root(),
            "span",
            OtelJavaSpanKind.CLIENT,
            OtelJavaAttributes.empty(),
            emptyList(),
        )

    private fun assertUserCodeFailure(action: () -> Unit) {
        val errorHandler = FakeSdkErrorHandler()

        errorHandler.sdkGuard("Composable sampler callback failed") {
            action()
        }

        assertEquals(1, errorHandler.errors.size)
        assertEquals(0, errorHandler.sdkCodeErrors.size)

        val error = errorHandler.userCodeErrors.single()

        assertEquals(
            "Composable sampler callback failed",
            error.message,
        )
        assertEquals("boom", error.cause.message)
    }
}
