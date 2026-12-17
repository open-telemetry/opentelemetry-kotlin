package io.opentelemetry.kotlin.context

import io.opentelemetry.kotlin.OpenTelemetry
import io.opentelemetry.kotlin.aliases.OtelJavaContext
import io.opentelemetry.kotlin.aliases.OtelJavaOpenTelemetrySdk
import io.opentelemetry.kotlin.aliases.OtelJavaReadWriteSpan
import io.opentelemetry.kotlin.aliases.OtelJavaReadableSpan
import io.opentelemetry.kotlin.aliases.OtelJavaSampler
import io.opentelemetry.kotlin.aliases.OtelJavaSdkTracerProvider
import io.opentelemetry.kotlin.aliases.OtelJavaSpan
import io.opentelemetry.kotlin.aliases.OtelJavaSpanContext
import io.opentelemetry.kotlin.aliases.OtelJavaSpanData
import io.opentelemetry.kotlin.aliases.OtelJavaSpanKind
import io.opentelemetry.kotlin.aliases.OtelJavaSpanProcessor
import io.opentelemetry.kotlin.aliases.OtelJavaStatusCode
import io.opentelemetry.kotlin.aliases.OtelJavaTraceFlags
import io.opentelemetry.kotlin.aliases.OtelJavaTraceState
import io.opentelemetry.kotlin.framework.SdkTracker
import io.opentelemetry.kotlin.toOtelKotlinApi
import io.opentelemetry.kotlin.tracing.Span
import io.opentelemetry.kotlin.tracing.SpanKind
import io.opentelemetry.kotlin.tracing.StatusData
import io.opentelemetry.kotlin.tracing.model.SpanAdapter
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Asserts that Kotlin code can write to a span that Java code made current (#1937).
 */
internal class CompatJavaCurrentSpanTest {

    private val sdks = SdkTracker()
    private val ended = mutableListOf<OtelJavaSpanData>()

    private val javaSdk = javaSdk(OtelJavaSampler.alwaysOn())
    private val kotlinApi: OpenTelemetry = javaSdk.toOtelKotlinApi().also(sdks::track)
    private val javaTracer = javaSdk.getTracer("java")

    @After
    fun tearDown() {
        try {
            assertEquals(OtelJavaContext.root(), OtelJavaContext.current(), "Test leaked a scope")
        } finally {
            OtelJavaContext.root().makeCurrent()
            sdks.shutdownAll()
        }
    }

    @Test
    fun `kotlin writes to a span made current with the java api`() {
        val javaSpan = javaTracer.spanBuilder("java").startSpan()
        javaSpan.makeCurrent().use {
            val span = Span.current()
            assertTrue(span.isRecording())
            assertEquals(javaSpan.spanContext.spanId, span.spanContext.spanId)
            writeFromKotlin(span)
        }
        javaSpan.end()

        assertWrittenFromKotlin(ended.single())
    }

    @Test
    fun `kotlin writes to a span made current with SpanAdapter makeCurrent`() {
        val span = kotlinApi.tracerProvider.getTracer("kotlin").startSpan("kotlin")
        checkNotNull((span as SpanAdapter).makeCurrent()).use {
            val current = Span.current()
            assertTrue(current.isRecording())
            assertEquals(span, current)
            writeFromKotlin(current)
        }
        span.end()

        assertWrittenFromKotlin(ended.single())
    }

    @Test
    fun `span from a java context keeps the kind and parent of the java span`() {
        val parent = javaTracer.spanBuilder("parent").startSpan()
        val child = parent.makeCurrent().use {
            javaTracer.spanBuilder("child").setSpanKind(OtelJavaSpanKind.SERVER).startSpan()
        }
        child.makeCurrent().use {
            val span = Span.current() as SpanAdapter
            assertEquals(SpanKind.SERVER, span.spanKind)
            assertEquals(parent.spanContext.spanId, span.parent.spanId)
        }
        child.end()
        parent.end()
    }

    @Test
    fun `a java span that does not record is not recording in kotlin`() {
        val javaSpan = javaSdk(OtelJavaSampler.alwaysOff()).getTracer("java").spanBuilder("java").startSpan()
        javaSpan.makeCurrent().use {
            assertFalse(javaSpan.isRecording)
            assertFalse(Span.current().isRecording())
            assertEquals(javaSpan.spanContext.spanId, Span.current().spanContext.spanId)
        }
    }

    @Test
    fun `a remote java span context stays a non-recording span`() {
        val remote = OtelJavaSpanContext.createFromRemoteParent(
            "0af7651916cd43dd8448eb211c80319c",
            "b7ad6b7169203331",
            OtelJavaTraceFlags.getSampled(),
            OtelJavaTraceState.getDefault(),
        )
        OtelJavaSpan.wrap(remote).makeCurrent().use {
            val span = Span.current()
            assertFalse(span.isRecording())
            assertFalse(span is SpanAdapter)
            assertEquals(remote.spanId, span.spanContext.spanId)
            assertTrue(span.spanContext.isRemote)
        }
    }

    @Test
    fun `an invalid java span stays a non-recording span`() {
        OtelJavaSpan.getInvalid().makeCurrent().use {
            val span = Span.current()
            assertFalse(span.isRecording())
            assertFalse(span.spanContext.isValid)
        }
    }

    @Test
    fun `the same java span gives equal kotlin spans`() {
        val javaSpan = javaTracer.spanBuilder("java").startSpan()
        val first = javaSpan.makeCurrent().use { Span.current() }
        val second = javaSpan.makeCurrent().use { Span.current() }
        javaSpan.end()
        assertEquals(first, second)
        assertSame((first as SpanAdapter).impl, (second as SpanAdapter).impl)
    }

    private fun writeFromKotlin(span: Span) {
        span.setStringAttribute("k", "v")
        span.addEvent("event")
        span.setStatus(StatusData.Error("failed"))
    }

    private fun assertWrittenFromKotlin(data: OtelJavaSpanData) {
        assertEquals("v", data.attributes.asMap().entries.single { it.key.key == "k" }.value)
        assertEquals(listOf("event"), data.events.map { it.name })
        assertEquals(OtelJavaStatusCode.ERROR, data.status.statusCode)
        assertEquals("failed", data.status.description)
    }

    private fun javaSdk(sampler: OtelJavaSampler): OtelJavaOpenTelemetrySdk =
        OtelJavaOpenTelemetrySdk.builder()
            .setTracerProvider(
                OtelJavaSdkTracerProvider.builder()
                    .setSampler(sampler)
                    .addSpanProcessor(RecordingProcessor())
                    .build()
            )
            .build()

    private inner class RecordingProcessor : OtelJavaSpanProcessor {
        override fun onStart(parentContext: OtelJavaContext, span: OtelJavaReadWriteSpan) = Unit
        override fun isStartRequired(): Boolean = false
        override fun onEnd(span: OtelJavaReadableSpan) {
            ended.add(span.toSpanData())
        }
        override fun isEndRequired(): Boolean = true
    }
}
