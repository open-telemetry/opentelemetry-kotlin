package io.opentelemetry.kotlin.tracing.sampling

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.aliases.OtelJavaAttributes
import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaLinkData
import io.opentelemetry.kotlin.aliases.OtelJavaSampler
import io.opentelemetry.kotlin.aliases.OtelJavaSamplingDecision
import io.opentelemetry.kotlin.aliases.OtelJavaSamplingResult
import io.opentelemetry.kotlin.aliases.OtelJavaSpanKind
import io.opentelemetry.kotlin.aliases.OtelJavaTraceState
import io.opentelemetry.kotlin.attributes.CompatAttributesModel
import io.opentelemetry.kotlin.attributes.EmptyAttributeContainer
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.context.FakeContext
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.userCode
import io.opentelemetry.kotlin.factory.hexToByteArray
import io.opentelemetry.kotlin.tracing.SpanContext
import io.opentelemetry.kotlin.tracing.SpanKind
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

@OptIn(ExperimentalApi::class)
internal class SamplerAdapterTest {

    @Test
    fun `empty java attributes yield the shared empty container`() {
        val adapter = SamplerAdapter(
            javaSampler(OtelJavaAttributes.empty())
        )

        val first = adapter.sample()
        val second = adapter.sample()

        assertEquals(
            SamplingResult.Decision.RECORD_AND_SAMPLE,
            first.decision,
        )
        assertSame(EmptyAttributeContainer, first.attributes)
        assertSame(first.attributes, second.attributes)
    }

    @Test
    fun `non-empty java attributes are surfaced`() {
        val javaAttributes = OtelJavaAttributes.builder()
            .put("key", "value")
            .build()

        val adapter = SamplerAdapter(javaSampler(javaAttributes))

        val result = adapter.sample()

        assertIs<CompatAttributesModel>(result.attributes)
        assertEquals(
            mapOf("key" to "value"),
            result.attributes.attributes,
        )
    }

    @Test
    fun `throwing java sampler returns DROP and reports SDK error`() {
        val errorHandler = FakeSdkErrorHandler()

        val adapter = SamplerAdapter(
            throwingJavaSampler(),
            errorHandler,
        )

        val result = adapter.sample()

        assertEquals(SamplingResult.Decision.DROP, result.decision)
        assertSame(EmptyAttributeContainer, result.attributes)
        assertEquals(1, errorHandler.errors.size)

        val reportedError = errorHandler.sdkCodeErrors.single()

        assertEquals(
            "Sampler.shouldSample failed",
            reportedError.message,
        )
        assertEquals("boom", reportedError.cause.message)
    }

    @Test
    fun `sampler failure preserves parent trace state`() {
        val errorHandler = FakeSdkErrorHandler()

        val parentSpanContext = SpanContext.create(
            traceId = "0af7651916cd43dd8448eb211c80319c",
            spanId = "b7ad6b7169203331",
        ) {
            traceState {
                put("vendor", "original")
            }
        }

        val parentContext = Context.root()
            .storeSpanContext(parentSpanContext)

        val adapter = SamplerAdapter(
            throwingJavaSampler(),
            errorHandler,
        )

        val result = adapter.shouldSample(
            context = parentContext,
            traceIdBytes = "000000000000000000ffffffffffffff".hexToByteArray(),
            name = "child",
            spanKind = SpanKind.INTERNAL,
            attributes = CompatAttributesModel(),
            links = emptyList(),
        )

        assertEquals(SamplingResult.Decision.DROP, result.decision)
        assertSame(EmptyAttributeContainer, result.attributes)

        assertEquals(
            parentSpanContext.traceState.asMap(),
            result.traceState.asMap(),
        )
        assertEquals(
            "original",
            result.traceState.get("vendor"),
        )

        assertEquals(1, errorHandler.sdkCodeErrors.size)
    }

    @Test
    fun `tagged user code failure is reported as user code error`() {
        val errorHandler = FakeSdkErrorHandler()

        val sampler = object : OtelJavaSampler {
            override fun shouldSample(
                parentContext: OtelJavaContext,
                traceId: String,
                name: String,
                spanKind: OtelJavaSpanKind,
                attributes: OtelJavaAttributes,
                parentLinks: List<OtelJavaLinkData>,
            ): OtelJavaSamplingResult = userCode {
                error("boom")
            }

            override fun getDescription(): String = "UserCodeSampler"
        }

        val adapter = SamplerAdapter(sampler, errorHandler)
        val result = adapter.sample()

        assertEquals(SamplingResult.Decision.DROP, result.decision)
        assertSame(EmptyAttributeContainer, result.attributes)

        assertEquals(1, errorHandler.userCodeErrors.size)
        assertEquals(0, errorHandler.sdkCodeErrors.size)

        val reportedError = errorHandler.userCodeErrors.single()

        assertEquals(
            "Sampler.shouldSample failed",
            reportedError.message,
        )
        assertEquals("boom", reportedError.cause.message)
    }

    @Test
    fun `successful sampler preserves updated trace state`() {
        val errorHandler = FakeSdkErrorHandler()

        val updatedTraceState = OtelJavaTraceState.builder()
            .put("vendor", "updated")
            .build()

        val sampler = object : OtelJavaSampler {
            override fun shouldSample(
                parentContext: OtelJavaContext,
                traceId: String,
                name: String,
                spanKind: OtelJavaSpanKind,
                attributes: OtelJavaAttributes,
                parentLinks: List<OtelJavaLinkData>,
            ): OtelJavaSamplingResult =
                object : OtelJavaSamplingResult {
                    override fun getDecision(): OtelJavaSamplingDecision =
                        OtelJavaSamplingDecision.RECORD_AND_SAMPLE

                    override fun getAttributes(): OtelJavaAttributes =
                        OtelJavaAttributes.empty()

                    override fun getUpdatedTraceState(
                        parentTraceState: OtelJavaTraceState,
                    ): OtelJavaTraceState = updatedTraceState
                }

            override fun getDescription(): String = "UpdatingSampler"
        }

        val adapter = SamplerAdapter(sampler, errorHandler)
        val result = adapter.sample()

        assertEquals(
            SamplingResult.Decision.RECORD_AND_SAMPLE,
            result.decision,
        )
        assertEquals(
            "updated",
            result.traceState.get("vendor"),
        )
        assertEquals(0, errorHandler.errors.size)
    }

    private fun SamplerAdapter.sample(): SamplingResult = shouldSample(
        context = FakeContext(),
        traceIdBytes = "000000000000000000ffffffffffffff".hexToByteArray(),
        name = "span",
        spanKind = SpanKind.INTERNAL,
        attributes = CompatAttributesModel(),
        links = emptyList(),
    )

    private fun javaSampler(
        samplerAttributes: OtelJavaAttributes,
    ): OtelJavaSampler = object : OtelJavaSampler {

        override fun shouldSample(
            parentContext: OtelJavaContext,
            traceId: String,
            name: String,
            spanKind: OtelJavaSpanKind,
            attributes: OtelJavaAttributes,
            parentLinks: List<OtelJavaLinkData>,
        ): OtelJavaSamplingResult = OtelJavaSamplingResult.create(
            OtelJavaSamplingDecision.RECORD_AND_SAMPLE,
            samplerAttributes,
        )

        override fun getDescription(): String = "FakeOtelJavaSampler"
    }

    private fun throwingJavaSampler(): OtelJavaSampler =
        object : OtelJavaSampler {

            override fun shouldSample(
                parentContext: OtelJavaContext,
                traceId: String,
                name: String,
                spanKind: OtelJavaSpanKind,
                attributes: OtelJavaAttributes,
                parentLinks: List<OtelJavaLinkData>,
            ): OtelJavaSamplingResult = error("boom")

            override fun getDescription(): String = "ThrowingSampler"
        }
}
