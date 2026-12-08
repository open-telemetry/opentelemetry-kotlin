package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.InstrumentationScopeInfoImpl
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.export.MutableShutdownState
import io.opentelemetry.kotlin.factory.FakeIdGenerator
import io.opentelemetry.kotlin.resource.FakeResource
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import io.opentelemetry.kotlin.tracing.sampling.AlwaysOnSampler
import io.opentelemetry.kotlin.tracing.sampling.FakeSampler
import io.opentelemetry.kotlin.tracing.sampling.Sampler
import io.opentelemetry.kotlin.tracing.sampling.SamplingResult
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class SpanTypeTest {

    private lateinit var errorHandler: FakeSdkErrorHandler
    private lateinit var processor: FakeSpanProcessor
    private lateinit var tracer: TracerImpl

    @BeforeTest
    fun setUp() {
        errorHandler = FakeSdkErrorHandler()
        processor = FakeSpanProcessor()
        tracer = buildTracer()
    }

    private fun buildTracer(sampler: Sampler = AlwaysOnSampler) = TracerImpl(
        clock = FakeClock(),
        processor = processor,
        scope = InstrumentationScopeInfoImpl("key", null, null, emptyMap()),
        resource = FakeResource(),
        spanLimitConfig = fakeSpanLimitsConfig,
        idGenerator = FakeIdGenerator(),
        shutdownState = MutableShutdownState(),
        sampler = sampler,
        sdkErrorHandler = errorHandler,
    )

    @Test
    fun testSpanTypeDefaultsToNull() {
        val span = tracer.startSpan("test")
        assertNull(span.toReadableSpan().spanType)
        assertFalse(errorHandler.hasErrors())
    }

    @Test
    fun testEmptySpanTypeIsAbsent() {
        val span = tracer.startSpan("test", spanType = "")
        assertNull(span.toReadableSpan().spanType)
        assertFalse(errorHandler.hasErrors())
    }

    @Test
    fun testValidSpanTypes() {
        listOf(
            "http.client.request",
            "gen_ai.client.inference",
            "a",
            "A1_b.C",
            "a" + "b".repeat(254),
        ).forEach { spanType ->
            val span = tracer.startSpan("test", spanType = spanType)
            assertEquals(spanType, span.toReadableSpan().spanType)
            assertEquals(spanType, span.toReadableSpan().toSpanData().spanType)
        }
        assertFalse(errorHandler.hasErrors())
    }

    @Test
    fun testInvalidSpanTypesAreDropped() {
        listOf(
            "1http",
            "_http",
            ".http",
            "http-client",
            "http client",
            "http/client",
            "httpé",
            " http",
            "http\n",
            "http\u0000",
            "a" + "b".repeat(255),
        ).forEach { spanType ->
            val span = tracer.startSpan("test", spanType = spanType)
            assertTrue(span.isRecording())
            assertNull(span.toReadableSpan().spanType, "expected '$spanType' to be rejected")
        }
    }

    @Test
    fun testInvalidSpanTypeReportedOnce() {
        tracer.startSpan("test", spanType = "1http")
        tracer.startSpan("test", spanType = "http-client")
        tracer.startSpan("test", spanType = "1http")

        val misuse = errorHandler.apiMisuses.single()
        assertEquals(1, errorHandler.errors.size)
        assertEquals("Tracer.startSpan", misuse.api)
        assertEquals(SdkErrorSeverity.WARNING, misuse.severity)
        assertTrue(misuse.message.contains("'1http'"))
        assertTrue(misuse.message.contains("'key'"))
    }

    @Test
    fun testReportedSpanTypeIsTruncated() {
        val spanType = "1" + "a".repeat(1000)
        tracer.startSpan("test", spanType = spanType)
        val message = errorHandler.apiMisuses.single().message
        assertTrue(message.contains("'${spanType.take(64)}'"))
        assertFalse(message.contains(spanType.take(65)))
    }

    @Test
    fun testSpanTypeVisibleToProcessor() {
        tracer.startSpan("test", spanType = "db.client.operation").end()

        assertEquals("db.client.operation", processor.startCalls.single().spanType)
        assertEquals("db.client.operation", processor.endingCalls.single().spanType)
        assertEquals("db.client.operation", processor.endCalls.single().spanType)
        assertEquals("db.client.operation", processor.endCalls.single().toSpanData().spanType)
    }

    @Test
    fun testInvalidSpanTypeReportedWhenDropped() {
        val span = buildTracer(FakeSampler(SamplingResult.Decision.DROP))
            .startSpan("test", spanType = "1http")
        assertFalse(span.isRecording())
        assertEquals(1, errorHandler.apiMisuses.size)
    }

    @Test
    fun testValidSpanTypeWhenDropped() {
        val span = buildTracer(FakeSampler(SamplingResult.Decision.DROP))
            .startSpan("test", spanType = "http.client.request")
        assertFalse(span.isRecording())
        assertTrue(processor.startCalls.isEmpty())
        assertFalse(errorHandler.hasErrors())
    }

    @Test
    fun testSpanTypeKeptWhenRecordOnly() {
        val span = buildTracer(FakeSampler(SamplingResult.Decision.RECORD_ONLY))
            .startSpan("test", spanType = "http.client.request")
        assertTrue(span.isRecording())
        assertFalse(span.spanContext.traceFlags.isSampled)
        assertEquals("http.client.request", span.toReadableSpan().spanType)
    }
}
