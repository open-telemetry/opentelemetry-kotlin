package io.opentelemetry.kotlin.tracing.sampling

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaAttributeKey
import io.opentelemetry.kotlin.aliases.OtelJavaAttributes
import io.opentelemetry.kotlin.aliases.OtelJavaAttributesBuilder
import io.opentelemetry.kotlin.aliases.OtelJavaComposableSampler
import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaLinkData
import io.opentelemetry.kotlin.aliases.OtelJavaSamplingDecision
import io.opentelemetry.kotlin.aliases.OtelJavaSamplingIntent
import io.opentelemetry.kotlin.aliases.OtelJavaSpanKind
import io.opentelemetry.kotlin.aliases.OtelJavaTraceState
import io.opentelemetry.kotlin.attributes.AttributeContainer
import io.opentelemetry.kotlin.attributes.CompatAttributesModel
import io.opentelemetry.kotlin.attributes.EmptyAttributeContainer
import io.opentelemetry.kotlin.context.FakeContext
import io.opentelemetry.kotlin.context.toOtelKotlinContext
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.userCode
import io.opentelemetry.kotlin.fakes.otel.java.FakeOtelJavaComposableSampler
import io.opentelemetry.kotlin.fakes.otel.java.FakeOtelJavaSamplingIntent
import io.opentelemetry.kotlin.tracing.FakeTraceState
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.ext.toOtelJavaSpanKind
import org.junit.Test
import java.util.function.BiFunction
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class OtelJavaBackedComposableSamplerTest {

    @Test
    fun `description delegates to impl`() {
        val impl = FakeOtelJavaComposableSampler()
        val wrapper = OtelJavaBackedComposableSampler(impl)

        assertEquals(impl.getDescription(), wrapper.description)
    }

    @Test
    fun `valid threshold and reliable count are preserved`() {
        val impl = FakeOtelJavaComposableSampler(
            intent = FakeOtelJavaSamplingIntent(
                threshold = 42L,
                thresholdReliable = true,
            ),
        )
        val wrapper = OtelJavaBackedComposableSampler(impl)

        val intent = wrapper.sample()

        assertEquals(42L, intent.threshold)
        assertTrue(intent.adjustedCountReliable)
    }

    @Test
    fun `threshold outside valid range maps to null`() {
        val impl = FakeOtelJavaComposableSampler(
            intent = FakeOtelJavaSamplingIntent(
                threshold = 1L shl 56,
                thresholdReliable = false,
            ),
        )
        val wrapper = OtelJavaBackedComposableSampler(impl)

        val intent = wrapper.sample()

        assertNull(intent.threshold)
        assertFalse(intent.adjustedCountReliable)
    }

    @Test
    fun `empty java attributes yield null attributesProvider`() {
        val impl = FakeOtelJavaComposableSampler(
            intent = FakeOtelJavaSamplingIntent(
                attributes = OtelJavaAttributes.empty(),
            ),
        )
        val wrapper = OtelJavaBackedComposableSampler(impl)

        assertNull(wrapper.sample().attributesProvider)
    }

    @Test
    fun `non-empty java attributes are exposed via attributesProvider`() {
        val javaAttrs = OtelJavaAttributes.builder()
            .put("foo", "bar")
            .build()

        val impl = FakeOtelJavaComposableSampler(
            intent = FakeOtelJavaSamplingIntent(attributes = javaAttrs),
        )
        val wrapper = OtelJavaBackedComposableSampler(impl)

        assertEquals(
            mapOf("foo" to "bar"),
            wrapper.sample().attributesProvider?.invoke()?.attributes,
        )
    }

    @Test
    fun `null trace state updater yields null traceStateProvider`() {
        val impl = FakeOtelJavaComposableSampler(
            intent = FakeOtelJavaSamplingIntent(
                traceStateUpdater = null,
            ),
        )
        val wrapper = OtelJavaBackedComposableSampler(impl)

        assertNull(wrapper.sample().traceStateProvider)
    }

    @Test
    fun `trace state updater is applied through the provider`() {
        val updater =
            BiFunction<OtelJavaTraceState, OtelJavaSamplingDecision, OtelJavaTraceState> {
                    state, decision ->
                state.toBuilder()
                    .put("th", decision.name.lowercase())
                    .build()
            }

        val impl = FakeOtelJavaComposableSampler(
            intent = FakeOtelJavaSamplingIntent(
                traceStateUpdater = updater,
            ),
        )
        val wrapper = OtelJavaBackedComposableSampler(impl)

        val result = wrapper.sample().traceStateProvider?.invoke(
            FakeTraceState(emptyMap()),
            SamplingResult.Decision.RECORD_ONLY,
        )

        assertEquals("record_only", result?.get("th"))
    }

    @Test
    fun `non compat attribute containers are converted and forwarded`() {
        val impl = FakeOtelJavaComposableSampler()
        val wrapper = OtelJavaBackedComposableSampler(impl)

        val nonCompatAttributes = object : AttributeContainer {
            override val attributes: Map<String, Any> =
                mapOf("foo" to "bar")
        }

        wrapper.getSamplingIntent(
            FakeContext(),
            "span",
            SpanKind.CLIENT,
            nonCompatAttributes,
            emptyList(),
        )

        assertEquals(
            "bar",
            impl.lastAttributes?.get(
                OtelJavaAttributeKey.stringKey("foo"),
            ),
        )
    }

    @Test
    fun `context name and spanKind are forwarded to impl`() {
        val impl = FakeOtelJavaComposableSampler()
        val wrapper = OtelJavaBackedComposableSampler(impl)
        val context = FakeContext()

        wrapper.getSamplingIntent(
            context,
            "my-span",
            SpanKind.SERVER,
            CompatAttributesModel(),
            emptyList(),
        )

        assertEquals(context, impl.lastContext?.toOtelKotlinContext())
        assertEquals("my-span", impl.lastName)
        assertEquals(
            SpanKind.SERVER.toOtelJavaSpanKind(),
            impl.lastSpanKind,
        )
    }

    @Test
    fun `throwing java sampler returns fallback intent and reports sdk error`() {
        val errorHandler = FakeSdkErrorHandler()
        val cause = IllegalStateException("boom")

        val wrapper = OtelJavaBackedComposableSampler(
            throwingJavaSampler { throw cause },
            errorHandler,
        )

        val intent = wrapper.sample()

        assertNull(intent.threshold)
        assertFalse(intent.adjustedCountReliable)
        assertNull(intent.attributesProvider)
        assertNull(intent.traceStateProvider)

        assertEquals(1, errorHandler.errors.size)
        assertTrue(errorHandler.userCodeErrors.isEmpty())

        val error = errorHandler.sdkCodeErrors.single()
        assertEquals(
            "ComposableSampler.getSamplingIntent failed",
            error.message,
        )
        assertSame(cause, error.cause)
    }

    @Test
    fun `tagged callback failure returns fallback and reports user code error`() {
        val errorHandler = FakeSdkErrorHandler()
        val cause = IllegalStateException("boom")

        val wrapper = OtelJavaBackedComposableSampler(
            throwingJavaSampler {
                userCode { throw cause }
            },
            errorHandler,
        )

        val intent = wrapper.sample()

        assertNull(intent.threshold)
        assertFalse(intent.adjustedCountReliable)
        assertNull(intent.attributesProvider)
        assertNull(intent.traceStateProvider)

        assertEquals(1, errorHandler.errors.size)
        assertTrue(errorHandler.sdkCodeErrors.isEmpty())

        val error = errorHandler.userCodeErrors.single()
        assertEquals(
            "ComposableSampler.getSamplingIntent failed",
            error.message,
        )
        assertSame(cause, error.cause)
    }

    @Test
    fun `throwing java trace state updater is reported and preserves original state`() {
        val errorHandler = FakeSdkErrorHandler()
        val cause = IllegalStateException("boom")

        val updater =
            BiFunction<OtelJavaTraceState, OtelJavaSamplingDecision, OtelJavaTraceState> {
                    _, _ ->
                throw cause
            }

        val impl = FakeOtelJavaComposableSampler(
            intent = FakeOtelJavaSamplingIntent(
                traceStateUpdater = updater,
            ),
        )

        val wrapper = OtelJavaBackedComposableSampler(
            impl,
            errorHandler,
        )

        val intent = wrapper.sample()
        val originalState = FakeTraceState(
            mapOf("existing" to "value"),
        )

        val result = intent.traceStateProvider?.invoke(
            originalState,
            SamplingResult.Decision.RECORD_AND_SAMPLE,
        )

        assertSame(originalState, result)
        assertEquals("value", result?.get("existing"))

        assertEquals(1, errorHandler.errors.size)
        assertTrue(errorHandler.userCodeErrors.isEmpty())

        val error = errorHandler.sdkCodeErrors.single()

        assertEquals(
            "ComposableSampler.traceStateProvider failed",
            error.message,
        )
        assertSame(cause, error.cause)
    }

    @Test
    fun `throwing description returns safe fallback and reports sdk error`() {
        val errorHandler = FakeSdkErrorHandler()
        val cause = IllegalStateException("boom")

        val impl = object : OtelJavaComposableSampler {
            override fun getDescription(): String = throw cause

            override fun getSamplingIntent(
                context: OtelJavaContext,
                name: String,
                spanKind: OtelJavaSpanKind,
                attributes: OtelJavaAttributes,
                links: List<OtelJavaLinkData>,
            ): OtelJavaSamplingIntent = FakeOtelJavaSamplingIntent()
        }

        val wrapper = OtelJavaBackedComposableSampler(
            impl,
            errorHandler,
        )

        assertEquals(
            "OtelJavaBackedComposableSampler",
            wrapper.description,
        )
        assertEquals(1, errorHandler.errors.size)

        val error = errorHandler.sdkCodeErrors.single()
        assertEquals(
            "ComposableSampler.description failed",
            error.message,
        )
        assertSame(cause, error.cause)
    }

    @Test
    fun `throwing attributes conversion returns empty attributes and reports sdk error`() {
        val errorHandler = FakeSdkErrorHandler()
        val cause = IllegalStateException("boom")

        val originalAttributes = OtelJavaAttributes.builder()
            .put("foo", "bar")
            .build()

        val hostileAttributes = object : OtelJavaAttributes by originalAttributes {
            override fun toBuilder(): OtelJavaAttributesBuilder =
                throw cause
        }

        val impl = FakeOtelJavaComposableSampler(
            intent = FakeOtelJavaSamplingIntent(
                attributes = hostileAttributes,
            ),
        )

        val wrapper = OtelJavaBackedComposableSampler(
            impl,
            errorHandler,
        )

        val provider = wrapper.sample().attributesProvider

        assertEquals(0, errorHandler.errors.size)

        val attributes = provider?.invoke()

        assertSame(EmptyAttributeContainer, attributes)
        assertEquals(1, errorHandler.errors.size)
        assertTrue(errorHandler.userCodeErrors.isEmpty())

        val error = errorHandler.sdkCodeErrors.single()

        assertEquals(
            "ComposableSampler.attributesProvider failed",
            error.message,
        )
        assertSame(cause, error.cause)
    }

    private fun OtelJavaBackedComposableSampler.sample(): SamplingIntent =
        getSamplingIntent(
            FakeContext(),
            "span",
            SpanKind.CLIENT,
            CompatAttributesModel(),
            emptyList(),
        )

    private fun throwingJavaSampler(
        action: () -> OtelJavaSamplingIntent,
    ): OtelJavaComposableSampler =
        object : OtelJavaComposableSampler {

            override fun getSamplingIntent(
                context: OtelJavaContext,
                name: String,
                spanKind: OtelJavaSpanKind,
                attributes: OtelJavaAttributes,
                links: List<OtelJavaLinkData>,
            ): OtelJavaSamplingIntent = action()

            override fun getDescription(): String =
                "ThrowingJavaComposableSampler"
        }
}
