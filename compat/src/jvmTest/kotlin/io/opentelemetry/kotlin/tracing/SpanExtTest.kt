package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.aliases.OtelJavaIdGenerator
import io.opentelemetry.kotlin.aliases.OtelJavaSpan
import io.opentelemetry.kotlin.aliases.OtelJavaSpanContext
import io.opentelemetry.kotlin.aliases.OtelJavaTraceFlags
import io.opentelemetry.kotlin.aliases.OtelJavaTraceState
import io.opentelemetry.kotlin.assertions.assertSpanContextsMatch
import io.opentelemetry.kotlin.context.Context
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.tracing.model.SpanAdapter
import kotlin.test.Test
import kotlin.test.assertFalse

internal class SpanExtTest {

    private val generator = OtelJavaIdGenerator.random()

    private val validSpanContext = SpanContext.create(generator.generateTraceId(), generator.generateSpanId())

    @Test
    fun `test store span context valid`() {
        val span = Span.fromContext(SpanContext.storeInContext(Context.root(), validSpanContext))
        assertSpanContextsMatch(validSpanContext, span.spanContext)
    }

    @Test
    fun `test store span context invalid`() {
        val span = Span.fromContext(SpanContext.storeInContext(Context.root(), SpanContext.invalid))
        assertFalse(span.spanContext.isValid)
    }

    @Test
    fun `test from context invalid`() {
        val span = Span.fromContext(Context.root())
        assertSpanContextsMatch(SpanContext.invalid, span.spanContext)
    }

    @Test
    fun `test from context valid`() {
        val spanContext = OtelJavaSpanContext.create(
            generator.generateTraceId(),
            generator.generateSpanId(),
            OtelJavaTraceFlags.getDefault(),
            OtelJavaTraceState.getDefault()
        )
        val span = SpanAdapter(
            OtelJavaSpan.wrap(spanContext),
            SpanContext.invalid,
            SpanKind.INTERNAL,
            NoopSdkErrorHandler,
        )
        val root = Context.root()
        val ctx = Span.storeInContext(root, span)
        val observed = SpanContext.fromContext(root)
        assertSpanContextsMatch(SpanContext.invalid, observed)

        val retrievedSpan = Span.fromContext(ctx)
        assertSpanContextsMatch(spanContext.toOtelKotlinSpanContext(), retrievedSpan.spanContext)
    }

    @Test
    fun `test store span context round trip`() {
        val root = Context.root()
        val ctx = SpanContext.storeInContext(root, validSpanContext)
        assertSpanContextsMatch(validSpanContext, SpanContext.fromContext(ctx))
        assertSpanContextsMatch(SpanContext.invalid, SpanContext.fromContext(root))
    }

    @Test
    fun `test store invalid span context`() {
        val ctx = SpanContext.storeInContext(Context.root(), SpanContext.invalid)
        assertSpanContextsMatch(SpanContext.invalid, SpanContext.fromContext(ctx))
    }
}
