package io.opentelemetry.kotlin.tracing

import io.opentelemetry.kotlin.InstrumentationScopeInfoImpl
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.export.MutableShutdownState
import io.opentelemetry.kotlin.factory.IdGeneratorImpl
import io.opentelemetry.kotlin.resource.FakeResource
import io.opentelemetry.kotlin.tracing.export.FakeSpanProcessor
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal class SpanContextLifetimeTest {

    private val scope = InstrumentationScopeInfoImpl("key", null, null, emptyMap())
    private lateinit var tracer: Tracer
    private lateinit var processor: FakeSpanProcessor

    @BeforeTest
    fun setUp() {
        processor = FakeSpanProcessor()
        val idGenerator = IdGeneratorImpl()
        tracer = TracerImpl(
            clock = FakeClock(),
            processor = processor,
            scope = scope,
            resource = FakeResource(),
            spanLimitConfig = fakeSpanLimitsConfig,
            idGenerator = idGenerator,
            shutdownState = MutableShutdownState(),
            sdkErrorHandler = NoopSdkErrorHandler,
        )
    }

    @Test
    fun `span context remains the same throughout its lifetime`() {
        lateinit var onStartContext: SpanContext
        lateinit var onEndingContext: SpanContext
        processor.startAction = { span, _ -> onStartContext = span.spanContext }
        processor.endingAction = { span -> onEndingContext = span.spanContext }
        val span = tracer.startSpan("test")
        val originalContext = span.spanContext

        assertTrue(originalContext.isValid)
        assertSame(originalContext, onStartContext)
        span.end()

        assertSame(originalContext, onEndingContext)
        assertSame(originalContext, span.spanContext)
        assertSame(originalContext, processor.startCalls.single().spanContext)
        assertSame(originalContext, processor.endingCalls.single().spanContext)
        assertSame(originalContext, processor.endCalls.single().spanContext)
    }
}
